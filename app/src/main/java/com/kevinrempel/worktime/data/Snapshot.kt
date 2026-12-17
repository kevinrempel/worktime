package com.kevinrempel.worktime.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min

object TimeCalc {
    val zone: ZoneId get() = ZoneId.systemDefault()

    fun dateOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
    fun timeOf(millis: Long): LocalTime = Instant.ofEpochMilli(millis).atZone(zone).toLocalTime()
    fun millisOf(date: LocalDate, time: LocalTime): Long =
        date.atTime(time).atZone(zone).toInstant().toEpochMilli()

    /**
     * Turns a clock time into a timestamp that lies after [after] (if given), starting on [date].
     * Used for end times: an end of 01:30 after a start of 22:00 means the next day.
     */
    fun millisOnOrAfter(date: LocalDate, time: LocalTime, after: Long?): Long {
        var t = millisOf(date, time)
        if (after != null) while (t <= after) t = millisOf(dateOf(t).plusDays(1), time)
        return t
    }

    private fun overlap(a1: Long, a2: Long, b1: Long, b2: Long): Long = max(0L, min(a2, b2) - max(a1, b1))

    /** Break time inside the session. Parts of a break outside the session are ignored. */
    fun breakMillis(s: WorkSession, breaks: List<BreakEntry>, now: Long): Long {
        val end = s.endTime ?: now
        return breaks.sumOf { overlap(it.startTime, it.endTime ?: now, s.startTime, end) }
    }

    fun workedMillis(s: WorkSession, breaks: List<BreakEntry>, now: Long): Long =
        max(0L, (s.endTime ?: now) - s.startTime - breakMillis(s, breaks, now))
}

/** Everything the UI needs, read in one go. A session belongs to the day it started on. */
class Snapshot(
    val tags: List<NfcTag>,
    val sessions: List<WorkSession>,
    val breaks: List<BreakEntry>,
    daysOff: List<DayOff>,
    val settings: AppSettings,
) {
    private val tagsByUid = tags.associateBy { it.uid }
    private val breaksBySession = breaks.groupBy { it.sessionId }
    private val overrides = daysOff.associate { LocalDate.parse(it.date) to it.type }
    val sessionsByDay: Map<LocalDate, List<WorkSession>> =
        sessions.groupBy { TimeCalc.dateOf(it.startTime) }.mapValues { (_, v) -> v.sortedBy { it.startTime } }

    val openSession: WorkSession? = sessions.lastOrNull { it.endTime == null }
    val openBreak: BreakEntry? = openSession?.let { s -> breaksBySession[s.id]?.firstOrNull { it.endTime == null } }

    fun breaksOf(s: WorkSession): List<BreakEntry> = breaksBySession[s.id].orEmpty()
    fun worked(s: WorkSession, now: Long) = TimeCalc.workedMillis(s, breaksOf(s), now)
    fun breakTime(s: WorkSession, now: Long) = TimeCalc.breakMillis(s, breaksOf(s), now)

    fun sessionsOn(date: LocalDate): List<WorkSession> = sessionsByDay[date].orEmpty()
    fun workedOn(date: LocalDate, now: Long): Long = sessionsOn(date).sumOf { worked(it, now) }
    fun breakOn(date: LocalDate, now: Long): Long = sessionsOn(date).sumOf { breakTime(it, now) }
    fun placesOn(date: LocalDate): List<Place> = sessionsOn(date).map { it.place }.distinct()

    /** Worked time per place over [dates]. */
    fun byPlace(dates: Iterable<LocalDate>, now: Long): Map<Place, Long> {
        val r = Place.entries.associateWith { 0L }.toMutableMap()
        for (d in dates) for (s in sessionsOn(d)) r[s.place] = r.getValue(s.place) + worked(s, now)
        return r
    }

    fun holidayName(date: LocalDate): String? =
        if (settings.holidaysEnabled) Holidays.lowerSaxony(date.year)[date] else null

    fun defaultType(date: LocalDate): DayType = if (holidayName(date) != null) DayType.HOLIDAY else DayType.WORK
    fun dayType(date: LocalDate): DayType = overrides[date] ?: defaultType(date)
    fun typeLabel(date: LocalDate): String =
        if (dayType(date) == DayType.HOLIDAY) holidayName(date) ?: "Holiday" else dayType(date).label

    fun targetOn(date: LocalDate): Long =
        if (dayType(date) != DayType.WORK) 0L else settings.targetMinutesFor(date) * 60_000L

    /** Overtime from [AppSettings.trackingStart] up to and including [last], plus the starting balance. */
    fun balanceUntil(last: LocalDate, now: Long): Long {
        var sum = settings.startingBalanceMinutes * 60_000L
        var d = settings.trackingStart
        while (!d.isAfter(last)) {
            sum += workedOn(d, now) - targetOn(d)
            d = d.plusDays(1)
        }
        return sum
    }

    fun nextHoliday(after: LocalDate): Pair<LocalDate, String>? {
        if (!settings.holidaysEnabled) return null
        return (Holidays.lowerSaxony(after.year).entries + Holidays.lowerSaxony(after.year + 1).entries)
            .filter { it.key.isAfter(after) }
            .minByOrNull { it.key }
            ?.toPair()
    }

    fun tag(uid: String?): NfcTag? = uid?.let { tagsByUid[it] }
    fun tagName(uid: String?): String = when (uid) {
        null -> "manual"
        else -> tagsByUid[uid]?.name ?: "removed tag"
    }
}
