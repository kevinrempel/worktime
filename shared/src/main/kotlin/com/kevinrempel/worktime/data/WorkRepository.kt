package com.kevinrempel.worktime.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.LocalTime
import java.time.MonthDay
import kotlin.math.max

sealed interface ScanResult {
    data class SignedIn(val place: Place) : ScanResult
    data class SignedOut(val place: Place, val at: Long, val workedToday: Long = 0) : ScanResult
    /**
     * Moved from one place to another. [travel] is the time between the break start and the scan.
     * [back] = the end of a side trip, back to where you came from.
     */
    data class Switched(val from: Place, val to: Place, val travel: Long, val fromWorked: Long = 0, val back: Boolean = false) : ScanResult
    data class Unknown(val uid: String) : ScanResult
    /** Scanned again within a few seconds of the last change; ignored to avoid double toggles. */
    data object TooSoon : ScanResult
    data object NotSignedIn : ScanResult
}

/** Result of trying to delete a place. */
enum class DeletePlaceResult { DELETED, IN_USE }

/**
 * Rules for tags (and the sign-in buttons):
 *  - signed out: sign in at the tag's place
 *  - tag of the place you are at: sign out; at a side-trip place you came to from elsewhere:
 *    go back to that place instead
 *  - tag of another place: switch there (to a side-trip place: remember where you came from)
 * If you are on a break when signing out or switching, the entry ends when the break started
 * and that break is dropped. So the way to the next place counts as travel, not as work or break.
 */
class WorkRepository(
    private val dao: WorkDao,
    val settings: SettingsSource,
    /** Runs after every change (widget refresh, break alarm). Gets the start of the open break, if any. */
    private val onChanged: suspend (openBreakStart: Long?) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
    /** Runs [block] in one database transaction (Room's withTransaction in the app). */
    private val transaction: suspend (block: suspend () -> Unit) -> Unit = { it() },
    /** Work was recorded on [day] during a reported sick leave, which is now over: offer "back at work". */
    private val onBackAtWork: suspend (day: LocalDate) -> Unit = {},
) {
    private val mutex = Mutex()

    val snapshot: Flow<Snapshot> = combine(
        combine(dao.tags(), dao.sessions(), dao.breaks(), dao.daysOff(), ::Quad),
        combine(dao.places(), dao.tasks(), dao.activities(), dao.hourChanges(), ::Quad),
        dao.companyDays(),
        settings.state,
    ) { q, r, c, s -> Snapshot(q.a, q.b, q.c, q.d, s, places = r.a, tasks = r.b, activities = r.c, hourChanges = r.d, companyDays = c) }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    suspend fun snapshotNow(): Snapshot = snapshot.first()

    private suspend fun changed() = onChanged(dao.anyOpenBreak()?.startTime)

    private fun now() = clock()

    private suspend fun placeOrMissing(id: Long) = dao.place(id) ?: Place.missing(id)

    // ---- Sign in / out / switch ----

    suspend fun handleScan(uid: String): ScanResult {
        val tag = dao.tag(uid) ?: return ScanResult.Unknown(uid)
        return applyPlace(placeOrMissing(tag.placeId), uid, enforceGap = true)
    }

    /** Sign-in and switch buttons in the app and widget. Same rules as a tag of that place. */
    suspend fun signInAt(placeId: Long): ScanResult = applyPlace(placeOrMissing(placeId), null, enforceGap = false)

    private suspend fun applyPlace(place: Place, uid: String?, enforceGap: Boolean): ScanResult {
        val result: ScanResult = mutex.withLock {
            val now = now()
            val open = dao.openSession()
            if (open == null) {
                val last = dao.lastClosedSession()?.endTime
                if (enforceGap && last != null && now - last in 0 until MIN_GAP_MS) return@withLock ScanResult.TooSoon
                dao.insertSession(WorkSession(id = Ids.next(), startTime = now, tagIn = uid, placeId = place.id))
                return@withLock ScanResult.SignedIn(place)
            }
            if (enforceGap && now - open.startTime < MIN_GAP_MS) return@withLock ScanResult.TooSoon
            val current = placeOrMissing(open.placeId)
            if (open.placeId == place.id) {
                val back = open.returnPlaceId?.let { dao.place(it) }
                val end = closeSession(open, now, uid)
                if (back == null) {
                    ScanResult.SignedOut(place, end)
                } else {
                    // End of a side trip: back to where you came from.
                    dao.insertSession(WorkSession(id = Ids.next(), startTime = now, tagIn = uid, placeId = back.id))
                    ScanResult.Switched(current, back, now - end, back = true)
                }
            } else {
                val end = closeSession(open, now, uid)
                // A side trip remembers where to go back to; a side trip from a side trip keeps the first origin.
                val returnTo = if (place.sideTrip) (open.returnPlaceId ?: open.placeId) else null
                dao.insertSession(WorkSession(id = Ids.next(), startTime = now, tagIn = uid, placeId = place.id, returnPlaceId = returnTo))
                ScanResult.Switched(current, place, now - end)
            }
        }
        if (result is ScanResult.TooSoon) return result
        changed()
        if (result is ScanResult.SignedIn) workRecorded(TimeCalc.dateOf(now()))
        return fillTotals(result)
    }

    suspend fun signOut(): ScanResult {
        val result = mutex.withLock {
            val open = dao.openSession() ?: return@withLock ScanResult.NotSignedIn
            ScanResult.SignedOut(placeOrMissing(open.placeId), closeSession(open, now(), null))
        }
        if (result is ScanResult.NotSignedIn) return result
        changed()
        return fillTotals(result)
    }

    private suspend fun fillTotals(r: ScanResult): ScanResult {
        val snap = snapshotNow()
        val now = now()
        val today = TimeCalc.dateOf(now)
        return when (r) {
            is ScanResult.SignedOut -> r.copy(workedToday = snap.workedOn(today, now))
            is ScanResult.Switched -> r.copy(
                fromWorked = snap.sessionsOn(today).lastOrNull { it.placeId == r.from.id && it.endTime != null }
                    ?.let { snap.worked(it, now) } ?: 0,
            )
            else -> r
        }
    }

    /** Closes [s]. On a break, the entry ends at the break start and the break is removed. Returns the end. */
    private suspend fun closeSession(s: WorkSession, now: Long, tagUid: String?): Long {
        val b = dao.openBreak(s.id)
        val end = if (b != null) {
            dao.deleteBreak(b)
            max(s.startTime, b.startTime)
        } else now
        dao.updateSession(s.copy(endTime = end, tagOut = tagUid))
        return end
    }

    suspend fun startBreak() {
        mutex.withLock {
            val open = dao.openSession() ?: return
            if (dao.openBreak(open.id) != null) return
            dao.insertBreak(BreakEntry(id = Ids.next(), sessionId = open.id, startTime = now()))
        }
        changed()
    }

    suspend fun endBreak() {
        mutex.withLock {
            val open = dao.openSession() ?: return
            val b = dao.openBreak(open.id) ?: return
            dao.updateBreak(b.copy(endTime = now()))
        }
        changed()
    }

    // ---- Places ----

    /** Adds a new place (id 0, goes to the end of the list) or saves changes to an existing one. */
    suspend fun savePlace(p: Place): Long {
        val id = if (p.id == 0L) dao.insertPlace(p.copy(id = Ids.next(), sortOrder = dao.maxPlaceOrder() + 1))
        else { dao.updatePlaces(listOf(p)); p.id }
        changed()
        return id
    }

    /** New order of the active places, first to last. */
    suspend fun reorderPlaces(ordered: List<Place>) {
        dao.updatePlaces(ordered.mapIndexed { i, p -> p.copy(sortOrder = i) })
        changed()
    }

    /** Only places without entries or tags can be deleted; others can be archived. */
    suspend fun deletePlace(p: Place): DeletePlaceResult {
        if (dao.placeUses(p.id) > 0) return DeletePlaceResult.IN_USE
        dao.deletePlace(p)
        changed()
        return DeletePlaceResult.DELETED
    }

    suspend fun placeInUse(id: Long): Boolean = dao.placeUses(id) > 0

    // ---- Tags ----

    suspend fun tag(uid: String) = dao.tag(uid)
    suspend fun saveTag(uid: String, name: String, placeId: Long) {
        val existing = dao.tag(uid)
        dao.upsertTag(NfcTag(uid, name, existing?.createdAt ?: now(), placeId))
        changed()
    }
    suspend fun deleteTag(tag: NfcTag) {
        dao.deleteTag(tag)
        changed()
    }

    // ---- Manual editing ----

    suspend fun addSession(date: LocalDate, start: LocalTime, end: LocalTime, placeId: Long) {
        val s = TimeCalc.millisOf(date, start)
        dao.insertSession(WorkSession(id = Ids.next(), startTime = s, endTime = TimeCalc.millisOnOrAfter(date, end, s), placeId = placeId))
        changed()
        workRecorded(date)
    }

    suspend fun updateSession(s: WorkSession) {
        mutex.withLock { dao.updateSession(s) }
        changed()
    }

    suspend fun deleteSession(s: WorkSession) {
        mutex.withLock { dao.deleteSession(s) }
        changed()
    }

    suspend fun addBreak(sessionId: Long, start: Long, end: Long) {
        dao.insertBreak(BreakEntry(id = Ids.next(), sessionId = sessionId, startTime = start, endTime = end))
        changed()
    }

    suspend fun updateBreak(b: BreakEntry) {
        dao.updateBreak(b)
        changed()
    }

    suspend fun deleteBreak(b: BreakEntry) {
        dao.deleteBreak(b)
        changed()
    }

    /** Stores the choice only when it differs from the automatic one (holiday, company day or work day). */
    suspend fun setDayType(date: LocalDate, type: DayType) {
        storeDayType(date, type, snapshotNow())
        changed()
    }

    /** Books several days at once (the "Book days off" sheet). */
    suspend fun bookDays(dates: List<LocalDate>, type: DayType) {
        val snap = snapshotNow()
        dates.forEach { storeDayType(it, type, snap) }
        changed()
    }

    private suspend fun storeDayType(date: LocalDate, type: DayType, snap: Snapshot) {
        if (type == snap.defaultType(date)) dao.deleteDayOff(date.toString())
        else dao.upsertDayOff(DayOff(date.toString(), type))
    }

    // ---- Sick leave ----

    /**
     * Reported sick from [from] to [until] (the mail is the caller's business): the working days in
     * between that have no day type of their own become sick days, and the leave is remembered.
     */
    suspend fun reportSick(from: LocalDate, until: LocalDate) {
        mutex.withLock {
            val snap = snapshotNow()
            transaction {
                var d = from
                while (!d.isAfter(until)) {
                    if (snap.targetMinutesFor(d) > 0 && snap.defaultType(d) == DayType.WORK && snap.dayType(d) == DayType.WORK) {
                        dao.upsertDayOff(DayOff(d.toString(), DayType.SICK))
                    }
                    d = d.plusDays(1)
                }
            }
            settings.update { it.copy(sickLeave = SickLeave(from.toString(), until.toString(), now())) }
        }
        changed()
    }

    /** Back at work on [day]: the sick days from [day] on are working days again, and the leave is over. */
    suspend fun endSickLeave(day: LocalDate): Boolean {
        mutex.withLock {
            val leave = settings.state.value.sickLeave ?: return false
            val until = LocalDate.parse(leave.until)
            transaction {
                for (off in dao.allDaysOff()) {
                    val d = LocalDate.parse(off.date)
                    if (off.type == DayType.SICK && !d.isBefore(day) && !d.isAfter(until)) dao.deleteDayOff(off.date)
                }
            }
            settings.update { it.copy(sickLeave = null) }
        }
        changed()
        return true
    }

    /** Work on [day] ends a sick leave that started on or before it. */
    private suspend fun workRecorded(day: LocalDate) {
        val leave = settings.state.value.sickLeave ?: return
        if (day.isBefore(LocalDate.parse(leave.from))) return
        if (endSickLeave(day)) onBackAtWork(day)
    }

    // ---- Company days off ----

    suspend fun addCompanyDay(d: MonthDay) {
        dao.upsertCompanyDay(CompanyDay.of(d))
        changed()
    }

    suspend fun deleteCompanyDay(d: MonthDay) {
        dao.deleteCompanyDay(CompanyDay.of(d).monthDay)
        changed()
    }

    /**
     * "What I did" of a day: replaces its points with [points] in this order. Points without text
     * are dropped; times are kept between 0 and 24 h.
     */
    suspend fun setTasks(date: LocalDate, points: List<DayTask>) {
        val key = date.toString()
        val clean = points.filter { it.text.isNotBlank() }.mapIndexed { i, t ->
            DayTask(date = key, position = i, text = t.text.trim(), minutes = t.minutes?.coerceIn(0, 24 * 60), activityId = t.activityId)
        }
        mutex.withLock {
            transaction {
                dao.deleteTasksOn(key)
                if (clean.isNotEmpty()) dao.insertTasks(clean)
            }
        }
        changed()
    }

    // ---- Working hours that change from a date on ----

    /** Adds or replaces the change starting on [c]'s date (one change per date). */
    suspend fun saveHoursChange(c: HoursChange) {
        mutex.withLock {
            val sameDay = dao.hourChanges().first().filter { it.validFrom == c.validFrom && it.id != c.id }
            transaction {
                sameDay.forEach { dao.deleteHoursChange(it) }
                dao.upsertHoursChange(c)
            }
        }
        changed()
    }

    suspend fun deleteHoursChange(c: HoursChange) {
        dao.deleteHoursChange(c)
        changed()
    }

    // ---- Activities ----

    suspend fun saveActivity(a: Activity): Long {
        val id = if (a.id == 0L) dao.insertActivity(a.copy(id = Ids.next(), sortOrder = dao.maxActivityOrder() + 1))
        else { dao.updateActivities(listOf(a)); a.id }
        changed()
        return id
    }

    /** Deletes an activity no point uses; one that is in use can only be archived. */
    suspend fun deleteActivity(a: Activity): Boolean {
        if (dao.activityUses(a.id) > 0) return false
        dao.deleteActivity(a)
        changed()
        return true
    }

    suspend fun activityInUse(id: Long): Boolean = dao.activityUses(id) > 0

    // ---- Backup and sync ----

    /** Everything for a backup file, read in one consistent state. */
    suspend fun exportBackup(appVersion: String): BackupData = mutex.withLock {
        var d: BackupData? = null
        transaction { d = readAll(appVersion) }
        d!!
    }

    private suspend fun readAll(appVersion: String) = BackupData(
        createdAt = now(),
        appVersion = appVersion,
        settings = settings.state.value,
        places = dao.allPlaces(),
        tags = dao.allTags(),
        sessions = dao.allSessions(),
        breaks = dao.allBreaks(),
        daysOff = dao.allDaysOff(),
        tasks = dao.allTasks(),
        activities = dao.allActivities(),
        hourChanges = dao.allHourChanges(),
        companyDays = dao.allCompanyDays(),
    )

    /** Replaces all data and settings with [d]. All or nothing: a failure leaves the old data. */
    suspend fun restoreBackup(d: BackupData) {
        mutex.withLock {
            transaction { writeAll(d) }
            settings.update { d.settings }
        }
        changed()
    }

    /**
     * Sync: [merge] gets all current data and returns the data to have instead, or null to keep it.
     * Reading and writing happen in one transaction, so a change made meanwhile can't get lost.
     * Returns true if the data was replaced.
     */
    suspend fun replaceAllWith(merge: suspend (BackupData) -> BackupData?): Boolean {
        var replaced: BackupData? = null
        mutex.withLock {
            transaction {
                val new = merge(readAll(""))
                if (new != null) {
                    writeAll(new)
                    replaced = new
                }
            }
            replaced?.let { d -> settings.update { d.settings } }
        }
        if (replaced != null) changed()
        return replaced != null
    }

    private suspend fun writeAll(d: BackupData) {
        dao.clearBreaks()
        dao.clearSessions()
        dao.clearTags()
        dao.clearPlaces()
        dao.clearDaysOff()
        dao.clearTasks()
        dao.clearActivities()
        dao.clearHourChanges()
        dao.clearCompanyDays()
        dao.insertPlaces(d.places)
        dao.insertTags(d.tags)
        dao.insertSessions(d.sessions)
        dao.insertBreaks(d.breaks)
        dao.insertDaysOff(d.daysOff)
        dao.insertActivities(d.activities)
        dao.insertHourChanges(d.hourChanges)
        dao.insertCompanyDays(d.companyDays)
        if (d.tasks.isNotEmpty()) dao.insertTasks(d.tasks)
    }

    companion object {
        const val MIN_GAP_MS = 5_000L
    }
}
