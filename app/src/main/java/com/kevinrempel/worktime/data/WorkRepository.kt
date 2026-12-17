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
    /** Moved from one place to the other. [travel] is the time between the break start and the scan. */
    data class Switched(val from: Place, val to: Place, val travel: Long, val fromWorked: Long = 0) : ScanResult
    data class Unknown(val uid: String) : ScanResult
    /** Scanned again within a few seconds of the last change; ignored to avoid double toggles. */
    data object TooSoon : ScanResult
    data object NotSignedIn : ScanResult
}

/**
 * Rules for tags (and the sign-in buttons):
 *  - signed out: sign in at the tag's place
 *  - tag of the place you are at: sign out
 *  - tag of another place: switch there
 * If you are on a break when signing out or switching, the entry ends when the break started
 * and that break is dropped. So the way to the next place counts as travel, not as work or break.
 */
class WorkRepository(
    private val dao: WorkDao,
    val settings: SettingsSource,
    /** Runs after every change (widget refresh, break alarm). Gets the start of the open break, if any. */
    private val onChanged: suspend (openBreakStart: Long?) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()

    val snapshot: Flow<Snapshot> = combine(
        dao.tags(), dao.sessions(), dao.breaks(), dao.daysOff(), settings.state,
    ) { tags, sessions, breaks, daysOff, s -> Snapshot(tags, sessions, breaks, daysOff, s) }

    suspend fun snapshotNow(): Snapshot = snapshot.first()

    private suspend fun changed() = onChanged(dao.anyOpenBreak()?.startTime)

    private fun now() = clock()

    // ---- Sign in / out / switch ----

    suspend fun handleScan(uid: String): ScanResult {
        val tag = dao.tag(uid) ?: return ScanResult.Unknown(uid)
        return applyPlace(tag.place, uid, enforceGap = true)
    }

    /** Sign-in buttons in the app and widget. Same rules as a tag of that place. */
    suspend fun signInAt(place: Place): ScanResult = applyPlace(place, null, enforceGap = false)

    private suspend fun applyPlace(place: Place, uid: String?, enforceGap: Boolean): ScanResult {
        val result: ScanResult = mutex.withLock {
            val now = now()
            val open = dao.openSession()
            if (open == null) {
                val last = dao.lastClosedSession()?.endTime
                if (enforceGap && last != null && now - last in 0 until MIN_GAP_MS) return@withLock ScanResult.TooSoon
                dao.insertSession(WorkSession(startTime = now, tagIn = uid, place = place))
                return@withLock ScanResult.SignedIn(place)
            }
            if (enforceGap && now - open.startTime < MIN_GAP_MS) return@withLock ScanResult.TooSoon
            val end = closeSession(open, now, uid)
            if (open.place == place) {
                ScanResult.SignedOut(place, end)
            } else {
                dao.insertSession(WorkSession(startTime = now, tagIn = uid, place = place))
                ScanResult.Switched(open.place, place, now - end)
            }
        }
        if (result is ScanResult.TooSoon) return result
        changed()
        return fillTotals(result)
    }

    suspend fun signOut(): ScanResult {
        val result = mutex.withLock {
            val open = dao.openSession() ?: return@withLock ScanResult.NotSignedIn
            ScanResult.SignedOut(open.place, closeSession(open, now(), null))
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
                fromWorked = snap.sessionsOn(today).lastOrNull { it.place == r.from && it.endTime != null }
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

    // ---- Tags ----

    suspend fun tag(uid: String) = dao.tag(uid)
    suspend fun saveTag(uid: String, name: String, place: Place) {
        val existing = dao.tag(uid)
        dao.upsertTag(NfcTag(uid, name, existing?.createdAt ?: now(), place))
    }
    suspend fun deleteTag(tag: NfcTag) = dao.deleteTag(tag)

    // ---- Manual editing ----

    suspend fun addSession(date: LocalDate, start: LocalTime, end: LocalTime, place: Place) {
        val s = TimeCalc.millisOf(date, start)
        dao.insertSession(WorkSession(startTime = s, endTime = TimeCalc.millisOnOrAfter(date, end, s), place = place))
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

    /** Stores the choice only when it differs from the automatic one (holiday or work day). */
    suspend fun setDayType(date: LocalDate, type: DayType) {
        val s = settings.state.value
        val auto = if (s.holidaysEnabled && Holidays.lowerSaxony(date.year).containsKey(date)) DayType.HOLIDAY else DayType.WORK
        if (type == auto) dao.deleteDayOff(date.toString())
        else dao.upsertDayOff(DayOff(date.toString(), type))
        changed()
    }

    companion object {
        const val MIN_GAP_MS = 5_000L
    }
}
