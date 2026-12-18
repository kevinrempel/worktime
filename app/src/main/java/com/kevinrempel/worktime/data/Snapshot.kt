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

/** The next day off: a public holiday, or a run of vacation days ([first] to [last]). */
sealed interface NextDayOff {
    val first: LocalDate
    data class PublicHoliday(override val first: LocalDate, val holiday: Holiday) : NextDayOff
    data class Vacation(override val first: LocalDate, val last: LocalDate) : NextDayOff
}

/** Everything the UI needs, read in one go. A session belongs to the day it started on. */
class Snapshot(
    val tags: List<NfcTag>,
    val sessions: List<WorkSession>,
    val breaks: List<BreakEntry>,
    daysOff: List<DayOff>,
    val settings: AppSettings,
    places: List<Place> = Place.DEFAULTS,
    notes: List<DayNote> = emptyList(),
) {
    /** All places in their order, archived ones last. */
    val places: List<Place> = places.sortedWith(compareBy({ it.archived }, { it.sortOrder }, { it.id }))
    /** The places shown on Today, in the widget and in pickers. */
    val activePlaces: List<Place> = this.places.filter { !it.archived }
    private val placesById = places.associateBy { it.id }
    private val tagsByUid = tags.associateBy { it.uid }
    private val breaksBySession = breaks.groupBy { it.sessionId }
    private val overrides = daysOff.associate { LocalDate.parse(it.date) to it.type }
    private val notesByDay = notes.associate { LocalDate.parse(it.date) to it.text }
    val sessionsByDay: Map<LocalDate, List<WorkSession>> =
        sessions.groupBy { TimeCalc.dateOf(it.startTime) }.mapValues { (_, v) -> v.sortedBy { it.startTime } }

    val openSession: WorkSession? = sessions.lastOrNull { it.endTime == null }
    val openBreak: BreakEntry? = openSession?.let { s -> breaksBySession[s.id]?.firstOrNull { it.endTime == null } }

    fun place(id: Long): Place = placesById[id] ?: Place.missing(id)
    fun placeOf(s: WorkSession): Place = place(s.placeId)
    /** The place you go back to from the open side trip, if you are on one. */
    val returnPlace: Place? = openSession?.returnPlaceId?.let { placesById[it] }

    fun breaksOf(s: WorkSession): List<BreakEntry> = breaksBySession[s.id].orEmpty()
    fun worked(s: WorkSession, now: Long) = TimeCalc.workedMillis(s, breaksOf(s), now)
    fun breakTime(s: WorkSession, now: Long) = TimeCalc.breakMillis(s, breaksOf(s), now)

    fun sessionsOn(date: LocalDate): List<WorkSession> = sessionsByDay[date].orEmpty()
    fun workedOn(date: LocalDate, now: Long): Long = sessionsOn(date).sumOf { worked(it, now) }
    fun breakOn(date: LocalDate, now: Long): Long = sessionsOn(date).sumOf { breakTime(it, now) }
    fun placesOn(date: LocalDate): List<Place> = sessionsOn(date).map { it.placeId }.distinct().map(::place)

    /** Worked time per place over [dates], every place in order (zeros included). */
    fun byPlace(dates: Iterable<LocalDate>, now: Long): Map<Place, Long> {
        val sums = HashMap<Long, Long>()
        for (d in dates) for (s in sessionsOn(d)) sums[s.placeId] = (sums[s.placeId] ?: 0L) + worked(s, now)
        val r = LinkedHashMap<Place, Long>()
        for (p in places) r[p] = sums.remove(p.id) ?: 0L
        for ((id, v) in sums) r[place(id)] = v
        return r
    }

    /** The places worth listing for [dates]: active ones plus archived ones that have time there. */
    fun placesFor(byPlace: Map<Place, Long>): List<Place> = byPlace.filter { (p, v) -> !p.archived || v > 0 }.keys.toList()

    fun note(date: LocalDate): String = notesByDay[date].orEmpty()
    /** The "What I did" points of a day, without empty lines. */
    fun notePoints(date: LocalDate): List<String> = note(date).lines().map { it.trim() }.filter { it.isNotEmpty() }

    fun holiday(date: LocalDate): Holiday? =
        if (settings.holidaysEnabled) Holidays.lowerSaxony(date.year)[date] else null

    fun defaultType(date: LocalDate): DayType = if (holiday(date) != null) DayType.HOLIDAY else DayType.WORK
    fun dayType(date: LocalDate): DayType = overrides[date] ?: defaultType(date)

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

    fun nextHoliday(after: LocalDate): Pair<LocalDate, Holiday>? {
        if (!settings.holidaysEnabled) return null
        return (Holidays.lowerSaxony(after.year).entries + Holidays.lowerSaxony(after.year + 1).entries)
            .filter { it.key.isAfter(after) && dayType(it.key) == DayType.HOLIDAY }
            .minByOrNull { it.key }
            ?.toPair()
    }

    /**
     * The next public holiday or vacation after [today], whichever comes first.
     * A vacation runs on over weekends and holidays in between ("21 Dec – 2 Jan").
     */
    fun nextDayOff(today: LocalDate): NextDayOff? {
        val vacStart = overrides.filter { (d, t) -> t == DayType.VACATION && d.isAfter(today) }.keys.minOrNull()
        val hol = nextHoliday(today)
        if (vacStart == null || (hol != null && hol.first.isBefore(vacStart))) {
            return hol?.let { NextDayOff.PublicHoliday(it.first, it.second) }
        }
        var last: LocalDate = vacStart
        while (true) {
            // Skip days without a target (weekend, holiday); continue if a vacation day follows.
            var d = last.plusDays(1)
            var gap = 0
            while (dayType(d) != DayType.VACATION && targetOn(d) == 0L && gap < 5) { d = d.plusDays(1); gap++ }
            if (dayType(d) == DayType.VACATION) last = d else break
        }
        return NextDayOff.Vacation(vacStart, last)
    }

    fun tag(uid: String?): NfcTag? = uid?.let { tagsByUid[it] }
}
