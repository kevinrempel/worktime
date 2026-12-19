package com.kevinrempel.worktime.data

import com.kevinrempel.worktime.sync.SyncMerge
import com.kevinrempel.worktime.sync.SyncRecords
import com.kevinrempel.worktime.sync.SyncState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.LocalTime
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
    /** Runs when work is recorded here (sign-in from signed out, or an entry added by hand) for that day. */
    private val onWorkAdded: suspend (LocalDate) -> Unit = {},
) {
    private val mutex = Mutex()
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val snapshot: Flow<Snapshot> = combine(
        combine(dao.tags(), dao.sessions(), dao.breaks(), dao.daysOff(), ::Quad),
        combine(dao.tasks(), dao.contracts(), dao.activities(), dao.companyDays(), ::Quad),
        settings.state, dao.places(),
    ) { q, r, s, places ->
        Snapshot(q.a, q.b, q.c, q.d, s, places, tasks = r.a, contracts = r.b, activities = r.c, companyDays = r.d)
    }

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
                val id = dao.insertSession(WorkSession(id = Ids.next(), startTime = now, tagIn = uid, placeId = place.id))
                mark(SyncRecords.session(id))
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
                    val id = dao.insertSession(WorkSession(id = Ids.next(), startTime = now, tagIn = uid, placeId = back.id))
                    mark(SyncRecords.session(id))
                    ScanResult.Switched(current, back, now - end, back = true)
                }
            } else {
                val end = closeSession(open, now, uid)
                // A side trip remembers where to go back to; a side trip from a side trip keeps the first origin.
                val returnTo = if (place.sideTrip) (open.returnPlaceId ?: open.placeId) else null
                val id = dao.insertSession(WorkSession(id = Ids.next(), startTime = now, tagIn = uid, placeId = place.id, returnPlaceId = returnTo))
                mark(SyncRecords.session(id))
                ScanResult.Switched(current, place, now - end)
            }
        }
        if (result is ScanResult.TooSoon) return result
        changed()
        if (result is ScanResult.SignedIn) onWorkAdded(TimeCalc.dateOf(now()))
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
        mark(SyncRecords.session(s.id))
        return end
    }

    suspend fun startBreak() {
        mutex.withLock {
            val open = dao.openSession() ?: return
            if (dao.openBreak(open.id) != null) return
            dao.insertBreak(BreakEntry(id = Ids.next(), sessionId = open.id, startTime = now()))
            mark(SyncRecords.session(open.id))
        }
        changed()
    }

    suspend fun endBreak() {
        mutex.withLock {
            val open = dao.openSession() ?: return
            val b = dao.openBreak(open.id) ?: return
            dao.updateBreak(b.copy(endTime = now()))
            mark(SyncRecords.session(open.id))
        }
        changed()
    }

    // ---- Places ----

    /** Adds a new place (id 0, goes to the end of the list) or saves changes to an existing one. */
    suspend fun savePlace(p: Place): Long {
        val id = if (p.id == 0L) dao.insertPlace(p.copy(id = Ids.next(), sortOrder = dao.maxPlaceOrder() + 1))
        else { dao.updatePlaces(listOf(p)); p.id }
        mark(SyncRecords.place(id))
        changed()
        return id
    }

    /** New order of the active places, first to last. */
    suspend fun reorderPlaces(ordered: List<Place>) {
        dao.updatePlaces(ordered.mapIndexed { i, p -> p.copy(sortOrder = i) })
        mark(*ordered.map { SyncRecords.place(it.id) }.toTypedArray())
        changed()
    }

    /** Only places without entries or tags can be deleted; others can be archived. */
    suspend fun deletePlace(p: Place): DeletePlaceResult {
        if (dao.placeUses(p.id) > 0) return DeletePlaceResult.IN_USE
        dao.deletePlace(p)
        tombstone(SyncRecords.place(p.id))
        changed()
        return DeletePlaceResult.DELETED
    }

    suspend fun placeInUse(id: Long): Boolean = dao.placeUses(id) > 0

    // ---- Tags ----

    suspend fun tag(uid: String) = dao.tag(uid)
    suspend fun saveTag(uid: String, name: String, placeId: Long) {
        val existing = dao.tag(uid)
        dao.upsertTag(NfcTag(uid, name, existing?.createdAt ?: now(), placeId))
        mark(SyncRecords.tag(uid))
        changed()
    }
    suspend fun deleteTag(tag: NfcTag) {
        dao.deleteTag(tag)
        tombstone(SyncRecords.tag(tag.uid))
        changed()
    }

    // ---- Manual editing ----

    suspend fun addSession(date: LocalDate, start: LocalTime, end: LocalTime, placeId: Long) {
        val s = TimeCalc.millisOf(date, start)
        val id = dao.insertSession(WorkSession(id = Ids.next(), startTime = s, endTime = TimeCalc.millisOnOrAfter(date, end, s), placeId = placeId))
        mark(SyncRecords.session(id))
        changed()
        onWorkAdded(date)
    }

    suspend fun updateSession(s: WorkSession) {
        // An entry from the calendar that is edited by hand becomes the user's own.
        val own = if (s.source != null) s.copy(source = null) else s
        mutex.withLock { dao.updateSession(own); mark(SyncRecords.session(s.id)) }
        s.source?.let { ignoreCalendarItems(listOf(it)) }
        changed()
    }

    suspend fun deleteSession(s: WorkSession) {
        mutex.withLock { dao.deleteSession(s); tombstone(SyncRecords.session(s.id)) }
        s.source?.let { ignoreCalendarItems(listOf(it)) }
        changed()
    }

    suspend fun addBreak(sessionId: Long, start: Long, end: Long) {
        dao.insertBreak(BreakEntry(id = Ids.next(), sessionId = sessionId, startTime = start, endTime = end))
        mark(SyncRecords.session(sessionId))
        changed()
    }

    suspend fun updateBreak(b: BreakEntry) {
        dao.updateBreak(b)
        mark(SyncRecords.session(b.sessionId))
        changed()
    }

    suspend fun deleteBreak(b: BreakEntry) {
        dao.deleteBreak(b)
        mark(SyncRecords.session(b.sessionId))
        changed()
    }

    /** Stores the choice only when it differs from the automatic one (holiday, company day off or work day). */
    suspend fun setDayType(date: LocalDate, type: DayType) {
        val auto = snapshotNow().defaultType(date)
        dao.daysOff().first().firstOrNull { it.date == date.toString() }?.source?.let { ignoreCalendarItems(listOf(it)) }
        if (type == auto) { dao.deleteDayOff(date.toString()); tombstone(SyncRecords.dayOff(date.toString())) }
        else { dao.upsertDayOff(DayOff(date.toString(), type)); mark(SyncRecords.dayOff(date.toString())) }
        changed()
    }

    /**
     * "What I did" of a day: replaces its points with [points] in this order. Points without text
     * are dropped; times are kept between 0 and 24 h.
     */
    suspend fun setTasks(date: LocalDate, points: List<DayTask>) {
        val key = date.toString()
        val clean = points.filter { it.text.isNotBlank() }.mapIndexed { i, t ->
            DayTask(id = Ids.next(), date = key, position = i, text = t.text.trim(), minutes = t.minutes?.coerceIn(0, 24 * 60), activityId = t.activityId, source = t.source)
        }
        // Calendar points that were changed (source dropped) or removed are not imported again.
        val before = dao.tasks().first().filter { it.date == key }.mapNotNull { it.source }
        val gone = before - clean.mapNotNull { it.source }.toSet()
        if (gone.isNotEmpty()) ignoreCalendarItems(gone)
        mutex.withLock {
            transaction {
                dao.deleteTasksOn(key)
                if (clean.isNotEmpty()) dao.insertTasks(clean)
                if (clean.isEmpty()) tombstone(SyncRecords.tasks(key)) else mark(SyncRecords.tasks(key))
            }
        }
        changed()
    }

    // ---- Contracts ----

    /** Creates the first contract from the old weekday targets, once (after updating from 3.1 or a new install). */
    suspend fun ensureContract() {
        mutex.withLock {
            if (dao.contracts().first().isNotEmpty()) return
            val s = settings.state.value
            val firstEntry = dao.sessions().first().minOfOrNull { TimeCalc.dateOf(it.startTime) }
            val from = listOfNotNull(s.trackingStart, firstEntry).min()
            val id = dao.insertContract(Contract(id = Ids.next(), validFrom = from.toString(), targets = Contract.joinTargets(s.dailyTargetMinutes)))
            mark(SyncRecords.contract(id))
        }
        changed()
    }

    /** The contract [c] would share days with, if any (it must not be saved then). */
    suspend fun overlappingContract(c: Contract, ignore: Long? = null): Contract? =
        dao.contracts().first().firstOrNull { it.id != c.id && it.id != ignore && it.overlaps(c) }

    /** Adds (id 0) or updates a contract. */
    suspend fun saveContract(c: Contract) {
        val id = if (c.id == 0L) dao.insertContract(c.copy(id = Ids.next())) else { dao.updateContract(c); c.id }
        mark(SyncRecords.contract(id))
        changed()
    }

    suspend fun deleteContract(c: Contract) {
        dao.deleteContract(c)
        tombstone(SyncRecords.contract(c.id))
        changed()
    }

    // ---- Activities ----

    suspend fun saveActivity(a: Activity): Long {
        val id = if (a.id == 0L) dao.insertActivity(a.copy(id = Ids.next(), sortOrder = dao.maxActivityOrder() + 1))
        else { dao.updateActivities(listOf(a)); a.id }
        mark(SyncRecords.activity(id))
        changed()
        return id
    }

    // ---- Company days off (every year) ----

    suspend fun addCompanyDay(monthDay: String) {
        dao.insertCompanyDay(CompanyDay(monthDay))
        mark(SyncRecords.company(monthDay))
        changed()
    }

    suspend fun removeCompanyDay(monthDay: String) {
        dao.deleteCompanyDay(monthDay)
        tombstone(SyncRecords.company(monthDay))
        changed()
    }

    // ---- Backup ----

    /** Everything for a backup file, read in one consistent state. */
    suspend fun exportBackup(appVersion: String): BackupData = mutex.withLock { exportLocked(appVersion) }

    private suspend fun exportLocked(appVersion: String): BackupData =
        BackupData(
            createdAt = now(),
            appVersion = appVersion,
            settings = settings.state.value,
            places = dao.places().first(),
            tags = dao.tags().first(),
            sessions = dao.sessions().first(),
            breaks = dao.breaks().first(),
            daysOff = dao.daysOff().first(),
            tasks = dao.tasks().first(),
            contracts = dao.contracts().first(),
            activities = dao.activities().first(),
            companyDays = dao.companyDays().first(),
        )

    /** Replaces all data and settings with [d]. All or nothing: a failure leaves the old data. */
    suspend fun restoreBackup(d: BackupData) {
        mutex.withLock {
            transaction {
                dao.clearBreaks()
                dao.clearSessions()
                dao.clearTags()
                dao.clearPlaces()
                dao.clearDaysOff()
                dao.clearTasks()
                dao.clearContracts()
                dao.clearActivities()
                dao.clearCompanyDays()
                dao.insertPlaces(d.places)
                dao.insertTags(d.tags)
                dao.insertSessions(d.sessions)
                dao.insertBreaks(d.breaks)
                dao.insertDaysOff(d.daysOff)
                dao.insertActivities(d.activities)
                dao.insertContracts(d.contracts)
                if (d.tasks.isNotEmpty()) dao.insertTasks(d.tasks)
                dao.insertCompanyDays(d.companyDays)
            }
            settings.update { d.settings }
            // A restore is a new version of everything: it wins over older data on other devices.
            dao.clearMeta()
            dao.upsertMeta(SyncRecords.of(d).keys.map { SyncMeta(it, now(), false) })
        }
        changed()
    }

    // ---- Calendar ----

    private fun ignoreCalendarItems(sources: List<String>) =
        updateSettings { it.copy(calendarIgnored = (it.calendarIgnored + sources).distinct().takeLast(3000)) }

    /**
     * Brings the calendar's meetings, business trips and vacation into WorkTime for the plan's days.
     * Only touches what came from the calendar before; returns the number of changes.
     */
    suspend fun applyCalendar(plan: com.kevinrempel.worktime.calendar.ImportPlan): Int {
        var changes = 0
        fun inRange(d: LocalDate) = !d.isBefore(plan.from) && !d.isAfter(plan.to)
        fun fromCalendar(source: String?) = source?.startsWith("cal:") == true
        mutex.withLock {
            transaction {
                if (plan.sessions.isNotEmpty() && dao.place(Place.TRAVEL) == null) {
                    dao.insertPlace(Place.TRAVEL_PLACE); mark(SyncRecords.place(Place.TRAVEL)); changes++
                }
                // Business trips: entries.
                val sessions = dao.sessions().first()
                val existing = sessions.filter { fromCalendar(it.source) && inRange(TimeCalc.dateOf(it.startTime)) }
                val wanted = plan.sessions.associateBy { it.source }
                for (e in existing) {
                    val w = wanted[e.source]
                    if (w == null) {
                        dao.deleteSession(e); tombstone(SyncRecords.session(e.id)); changes++
                    } else if (e.startTime != w.start || e.endTime != w.end) {
                        dao.updateSession(e.copy(startTime = w.start, endTime = w.end)); mark(SyncRecords.session(e.id)); changes++
                    }
                }
                val ids = sessions.map { it.id }.toSet()
                val have = existing.mapNotNull { it.source }.toSet()
                for (w in plan.sessions) {
                    val id = com.kevinrempel.worktime.calendar.CalendarImport.stableId(w.source)
                    if (w.source in have || id in ids) continue
                    dao.insertSession(WorkSession(id = id, startTime = w.start, endTime = w.end, placeId = Place.TRAVEL, source = w.source))
                    mark(SyncRecords.session(id)); changes++
                }
                // Meetings and trips: "What I did" points, next to the user's own ones.
                val wantedTasks = plan.tasks.groupBy { it.date }
                val tasksByDay = dao.tasks().first().groupBy { LocalDate.parse(it.date) }
                val days = (wantedTasks.keys + tasksByDay.filter { (d, l) -> inRange(d) && l.any { fromCalendar(it.source) } }.keys).toSortedSet()
                for (d in days) {
                    val current = tasksByDay[d].orEmpty().sortedBy { it.position }
                    val want = wantedTasks[d].orEmpty().associateBy { it.source }
                    val kept = current.mapNotNull { t ->
                        if (!fromCalendar(t.source)) t
                        else want[t.source]?.let { w -> t.copy(text = w.text, minutes = w.minutes, activityId = w.activityId) }
                    }
                    val keptSources = kept.mapNotNull { it.source }.toSet()
                    val added = want.values.filter { it.source !in keptSources }.map {
                        DayTask(date = d.toString(), position = 0, text = it.text, minutes = it.minutes, activityId = it.activityId, source = it.source)
                    }
                    val next = (kept + added).mapIndexed { i, t -> t.copy(id = Ids.next(), date = d.toString(), position = i) }
                    fun content(l: List<DayTask>) = l.map { listOf(it.text, it.minutes, it.activityId, it.source) }
                    if (content(next) != content(current)) {
                        dao.deleteTasksOn(d.toString())
                        if (next.isNotEmpty()) { dao.insertTasks(next); mark(SyncRecords.tasks(d.toString())) }
                        else tombstone(SyncRecords.tasks(d.toString()))
                        changes++
                    }
                }
                // Vacation days.
                val daysOff = dao.daysOff().first()
                for (o in daysOff) {
                    val d = LocalDate.parse(o.date)
                    if (fromCalendar(o.source) && inRange(d) && plan.vacation[d] == null) {
                        dao.deleteDayOff(o.date); tombstone(SyncRecords.dayOff(o.date)); changes++
                    }
                }
                val byDate = daysOff.associateBy { it.date }
                for ((d, source) in plan.vacation) {
                    val cur = byDate[d.toString()]
                    if (cur == null || (fromCalendar(cur.source) && (cur.source != source || cur.type != DayType.VACATION))) {
                        dao.upsertDayOff(DayOff(d.toString(), DayType.VACATION, source)); mark(SyncRecords.dayOff(d.toString())); changes++
                    }
                }
            }
        }
        if (changes > 0) changed()
        return changes
    }

    // ---- Sick leave ----

    /** Marks the working days [from]..[until] as sick (not weekends, holidays or company days off). */
    suspend fun markSick(from: LocalDate, until: LocalDate) {
        val snap = snapshotNow()
        var d = from
        while (!d.isAfter(until)) {
            if (snap.targetMinutesOn(d) > 0 && snap.holiday(d) == null && snap.defaultType(d) != DayType.COMPANY) setDayType(d, DayType.SICK)
            d = d.plusDays(1)
        }
    }

    /** Back at work on [day]: days from then up to [until] that are still marked sick become normal again. */
    suspend fun endSickLeave(day: LocalDate, until: LocalDate) {
        val snap = snapshotNow()
        var d = day
        while (!d.isAfter(until)) {
            if (snap.dayType(d) == DayType.SICK) setDayType(d, snap.defaultType(d))
            d = d.plusDays(1)
        }
    }

    // ---- Settings (through here, so they sync) ----

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val before = settings.state.value
        settings.update(transform)
        if (SyncRecords.sharedSettings(before) != SyncRecords.sharedSettings(settings.state.value)) {
            syncScope.launch { mark(SyncRecords.SETTINGS); changed() }
        }
    }

    // ---- Sync ----

    private suspend fun mark(vararg keys: String) {
        val t = now()
        dao.upsertMeta(keys.map { SyncMeta(it, t, false) })
    }

    private suspend fun tombstone(key: String) = dao.upsertMeta(listOf(SyncMeta(key, now(), true)))

    /**
     * Once, on a device that already had data before sync existed: everything counts as changed
     * now, so it wins over the empty starting state of a new device. A new install doesn't do
     * this (no entries yet), so it takes everything from the devices it syncs with.
     */
    suspend fun ensureSyncMeta() {
        mutex.withLock {
            if (dao.allMeta().isNotEmpty() || dao.sessions().first().isEmpty()) return
            val t = now()
            dao.upsertMeta(SyncRecords.of(exportLocked("")).keys.map { SyncMeta(it, t, false) })
        }
    }

    private suspend fun localStateLocked(): SyncState {
        val metas = dao.allMeta()
        return SyncState(
            data = exportLocked(""),
            meta = metas.filter { !it.deleted }.associate { it.key to it.updatedAt },
            deleted = metas.filter { it.deleted }.associate { it.key to it.updatedAt },
        )
    }

    suspend fun syncState(): SyncState = mutex.withLock { localStateLocked() }

    /**
     * Merges the other devices' states into this one and stores the result.
     * Returns the merged state and whether this device's data changed.
     */
    suspend fun mergeSync(others: List<SyncState>): Pair<SyncState, Boolean> {
        val (merged, changedData) = mutex.withLock {
            val local = localStateLocked()
            val merged = others.fold(local) { acc, o -> SyncMerge.merge(acc, o) }
            val changedData = SyncRecords.of(merged.data) != SyncRecords.of(local.data)
            if (changedData || merged.meta != local.meta || merged.deleted != local.deleted) {
                val d = merged.data
                transaction {
                    if (changedData) {
                        dao.clearBreaks()
                        dao.clearSessions()
                        dao.clearTags()
                        dao.clearPlaces()
                        dao.clearDaysOff()
                        dao.clearTasks()
                        dao.clearContracts()
                        dao.clearActivities()
                        dao.clearCompanyDays()
                        dao.insertPlaces(d.places)
                        dao.insertTags(d.tags)
                        dao.insertSessions(d.sessions)
                        dao.insertBreaks(d.breaks)
                        dao.insertDaysOff(d.daysOff)
                        dao.insertActivities(d.activities)
                        dao.insertContracts(d.contracts)
                        if (d.tasks.isNotEmpty()) dao.insertTasks(d.tasks.map { it.copy(id = Ids.next()) })
                        dao.insertCompanyDays(d.companyDays)
                    }
                    dao.clearMeta()
                    dao.upsertMeta(
                        merged.meta.map { (k, t) -> SyncMeta(k, t, false) } + merged.deleted.map { (k, t) -> SyncMeta(k, t, true) },
                    )
                }
                if (changedData) settings.update { SyncRecords.withSharedSettings(it, d.settings) }
            }
            merged to changedData
        }
        if (changedData) changed()
        return merged to changedData
    }

    companion object {
        const val MIN_GAP_MS = 5_000L
    }
}
