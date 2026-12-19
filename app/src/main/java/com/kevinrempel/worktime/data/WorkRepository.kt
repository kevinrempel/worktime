package com.kevinrempel.worktime.data

import kotlinx.coroutines.flow.Flow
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
) {
    private val mutex = Mutex()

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
                dao.insertSession(WorkSession(startTime = now, tagIn = uid, placeId = place.id))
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
                    dao.insertSession(WorkSession(startTime = now, tagIn = uid, placeId = back.id))
                    ScanResult.Switched(current, back, now - end, back = true)
                }
            } else {
                val end = closeSession(open, now, uid)
                // A side trip remembers where to go back to; a side trip from a side trip keeps the first origin.
                val returnTo = if (place.sideTrip) (open.returnPlaceId ?: open.placeId) else null
                dao.insertSession(WorkSession(startTime = now, tagIn = uid, placeId = place.id, returnPlaceId = returnTo))
                ScanResult.Switched(current, place, now - end)
            }
        }
        if (result is ScanResult.TooSoon) return result
        changed()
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
            dao.insertBreak(BreakEntry(sessionId = open.id, startTime = now()))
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
        val id = if (p.id == 0L) dao.insertPlace(p.copy(sortOrder = dao.maxPlaceOrder() + 1))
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
        dao.insertSession(WorkSession(startTime = s, endTime = TimeCalc.millisOnOrAfter(date, end, s), placeId = placeId))
        changed()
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
        dao.insertBreak(BreakEntry(sessionId = sessionId, startTime = start, endTime = end))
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

    /** Stores the choice only when it differs from the automatic one (holiday, company day off or work day). */
    suspend fun setDayType(date: LocalDate, type: DayType) {
        val auto = snapshotNow().defaultType(date)
        if (type == auto) dao.deleteDayOff(date.toString())
        else dao.upsertDayOff(DayOff(date.toString(), type))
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

    // ---- Contracts ----

    /** Creates the first contract from the old weekday targets, once (after updating from 3.1 or a new install). */
    suspend fun ensureContract() {
        mutex.withLock {
            if (dao.contracts().first().isNotEmpty()) return
            val s = settings.state.value
            val firstEntry = dao.sessions().first().minOfOrNull { TimeCalc.dateOf(it.startTime) }
            val from = listOfNotNull(s.trackingStart, firstEntry).min()
            dao.insertContract(Contract(validFrom = from.toString(), targets = Contract.joinTargets(s.dailyTargetMinutes)))
        }
        changed()
    }

    /** The contract [c] would share days with, if any (it must not be saved then). */
    suspend fun overlappingContract(c: Contract, ignore: Long? = null): Contract? =
        dao.contracts().first().firstOrNull { it.id != c.id && it.id != ignore && it.overlaps(c) }

    /** Adds (id 0) or updates a contract. */
    suspend fun saveContract(c: Contract) {
        if (c.id == 0L) dao.insertContract(c) else dao.updateContract(c)
        changed()
    }

    suspend fun deleteContract(c: Contract) {
        dao.deleteContract(c)
        changed()
    }

    // ---- Activities ----

    suspend fun saveActivity(a: Activity): Long {
        val id = if (a.id == 0L) dao.insertActivity(a.copy(sortOrder = dao.maxActivityOrder() + 1))
        else { dao.updateActivities(listOf(a)); a.id }
        changed()
        return id
    }

    // ---- Company days off (every year) ----

    suspend fun addCompanyDay(monthDay: String) {
        dao.insertCompanyDay(CompanyDay(monthDay))
        changed()
    }

    suspend fun removeCompanyDay(monthDay: String) {
        dao.deleteCompanyDay(monthDay)
        changed()
    }

    // ---- Backup ----

    /** Everything for a backup file, read in one consistent state. */
    suspend fun exportBackup(appVersion: String): BackupData = mutex.withLock {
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
    }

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
        }
        changed()
    }

    companion object {
        const val MIN_GAP_MS = 5_000L
    }
}
