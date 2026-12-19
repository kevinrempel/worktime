package com.kevinrempel.worktime.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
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
    tasks: List<DayTask> = emptyList(),
    /** Empty = no contract set up yet: the weekday targets from [AppSettings] apply to every day. */
    val contracts: List<Contract> = emptyList(),
    activities: List<Activity> = Activity.DEFAULTS,
    companyDays: List<CompanyDay> = emptyList(),
) {
    /** All places in their order, archived ones last. */
    val places: List<Place> = places.sortedWith(compareBy({ it.archived }, { it.sortOrder }, { it.id }))
    /** The places shown on Today, in the widget and in pickers. */
    val activePlaces: List<Place> = this.places.filter { !it.archived }
    private val placesById = places.associateBy { it.id }
    private val tagsByUid = tags.associateBy { it.uid }
    private val breaksBySession = breaks.groupBy { it.sessionId }
    private val overrides = daysOff.associate { LocalDate.parse(it.date) to it.type }
    private val tasksByDay: Map<LocalDate, List<DayTask>> =
        tasks.groupBy { LocalDate.parse(it.date) }.mapValues { (_, v) -> v.sortedBy { it.position } }
    /** Recurring company days off, as "MM-dd". */
    val companyDays: List<String> = companyDays.map { it.monthDay }.sorted()
    private val companyDaySet = this.companyDays.toSet()
    /** All activities in their order, archived ones last. */
    val activities: List<Activity> = activities.sortedWith(compareBy({ it.archived }, { it.sortOrder }, { it.id }))
    val activeActivities: List<Activity> = this.activities.filter { !it.archived }
    private val activitiesById = activities.associateBy { it.id }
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

    // ---- What I did ----

    fun tasksOn(date: LocalDate): List<DayTask> = tasksByDay[date].orEmpty()
    /** The "What I did" points of a day as text, with the time if one is set ("Review (1:30)"). */
    fun notePoints(date: LocalDate): List<String> = tasksOn(date).map { t ->
        t.minutes?.let { "${t.text} (${fmtMinutes(it)})" } ?: t.text
    }
    /** Time given to the points of a day. */
    fun assignedOn(date: LocalDate): Long = tasksOn(date).sumOf { (it.minutes ?: 0) * 60_000L }

    fun activity(id: Long): Activity = activitiesById[id] ?: Activity.missing(id)

    // ---- Contracts and day types ----

    /** The contract that applies on [date] (the later one if two overlap), or null. */
    fun contractOn(date: LocalDate): Contract? = contracts.filter { it.covers(date) }.maxByOrNull { it.from }

    /** The weekday's target from the contract, whatever kind of day it is. */
    fun targetMinutesOn(date: LocalDate): Int =
        if (contracts.isEmpty()) settings.targetMinutesFor(date) else contractOn(date)?.targetMinutesFor(date) ?: 0

    fun holiday(date: LocalDate): Holiday? =
        if (settings.holidaysEnabled) Holidays.lowerSaxony(date.year)[date] else null

    fun isCompanyDay(date: LocalDate): Boolean = monthDay(date) in companyDaySet

    /** Public holiday, then a recurring company day off on a working day, else a work day. */
    fun defaultType(date: LocalDate): DayType = when {
        holiday(date) != null -> DayType.HOLIDAY
        isCompanyDay(date) && targetMinutesOn(date) > 0 -> DayType.COMPANY
        else -> DayType.WORK
    }
    fun dayType(date: LocalDate): DayType = overrides[date] ?: defaultType(date)

    fun targetOn(date: LocalDate): Long =
        if (dayType(date) != DayType.WORK) 0L else targetMinutesOn(date) * 60_000L

    // ---- Vacation ----

    /** A vacation day that uses up one day of the allowance: marked as vacation on a normal working day. */
    fun usesVacation(date: LocalDate): Boolean =
        dayType(date) == DayType.VACATION && targetMinutesOn(date) > 0 && holiday(date) == null && !isCompanyDay(date)

    /** Vacation days for [year] from the contracts, in proportion to how much of the year each one covers. */
    fun vacationAllowance(year: Int): Double {
        val first = LocalDate.of(year, 1, 1)
        val last = LocalDate.of(year, 12, 31)
        val days = first.lengthOfYear().toDouble()
        val raw = contracts.sumOf { c ->
            val a = maxOf(c.from, first)
            val b = minOf(c.until ?: last, last)
            if (b.isBefore(a)) 0.0 else c.vacationDays * (java.time.temporal.ChronoUnit.DAYS.between(a, b) + 1) / days
        }
        return Math.round(raw * 2) / 2.0 // to half days
    }

    fun vacationYear(year: Int, today: LocalDate): VacationYear {
        val startYear = settings.trackingStart.year
        var carried = settings.vacationCarryOverDays
        if (year < startYear) carried = 0.0
        else for (y in startYear until year) carried = vacationTotals(y, today, carried).remaining
        return vacationTotals(year, today, carried)
    }

    private fun vacationTotals(year: Int, today: LocalDate, carried: Double): VacationYear {
        var taken = 0
        var planned = 0
        var d = LocalDate.of(year, 1, 1)
        while (d.year == year) {
            if (overrides[d] == DayType.VACATION && usesVacation(d)) { if (d.isAfter(today)) planned++ else taken++ }
            d = d.plusDays(1)
        }
        return VacationYear(year, vacationAllowance(year), carried, taken, planned)
    }

    // ---- Year overview and statistics ----

    fun monthSummary(month: YearMonth, today: LocalDate, now: Long): MonthSummary {
        var workdays = 0; var vacation = 0; var sick = 0; var daysOff = 0
        var target = 0L; var targetSoFar = 0L; var worked = 0L
        for (i in 1..month.lengthOfMonth()) {
            val d = month.atDay(i)
            val contractDay = targetMinutesOn(d) > 0
            when (dayType(d)) {
                DayType.WORK -> if (contractDay) workdays++
                DayType.VACATION -> if (usesVacation(d)) vacation++
                DayType.SICK -> if (contractDay) sick++
                DayType.HOLIDAY, DayType.COMPANY -> if (contractDay) daysOff++
            }
            val t = targetOn(d)
            target += t
            if (!d.isAfter(today)) targetSoFar += t
            worked += workedOn(d, now)
        }
        return MonthSummary(month, workdays, vacation, sick, daysOff, target, targetSoFar, worked)
    }

    /** Time per activity from the "What I did" points over [dates], every active activity included. */
    fun byActivity(dates: Iterable<LocalDate>): Map<Activity, Long> {
        val sums = HashMap<Long, Long>()
        for (d in dates) for (t in tasksOn(d)) t.minutes?.let { sums[t.activityId] = (sums[t.activityId] ?: 0L) + it * 60_000L }
        val r = LinkedHashMap<Activity, Long>()
        for (a in activities) { val v = sums.remove(a.id) ?: 0L; if (!a.archived || v > 0) r[a] = v }
        for ((id, v) in sums) r[activity(id)] = v
        return r
    }

    /** Time per task over [dates]: points with the same text (ignoring case) add up. Longest first. */
    fun byTask(dates: Iterable<LocalDate>): List<TaskTotal> {
        val sums = LinkedHashMap<String, TaskTotal>()
        for (d in dates) for (t in tasksOn(d)) {
            val m = t.minutes ?: continue
            val key = t.text.trim().lowercase()
            val old = sums[key]
            sums[key] = if (old == null) TaskTotal(t.text.trim(), m * 60_000L, 1, t.activityId)
            else old.copy(millis = old.millis + m * 60_000L, days = old.days + 1)
        }
        return sums.values.sortedByDescending { it.millis }
    }

    /** Worked time over [dates] not given to any point. */
    fun unassigned(dates: Iterable<LocalDate>, now: Long): Long = dates.sumOf { maxOf(0L, workedOn(it, now) - assignedOn(it)) }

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

    companion object {
        fun monthDay(d: LocalDate): String = "%02d-%02d".format(java.util.Locale.ROOT, d.monthValue, d.dayOfMonth)
        fun fmtMinutes(m: Int): String = "%d:%02d".format(java.util.Locale.ROOT, m / 60, m % 60)
    }
}

/** Vacation of one year: [allowance] from the contracts plus [carriedOver] from the year before. */
data class VacationYear(val year: Int, val allowance: Double, val carriedOver: Double, val taken: Int, val planned: Int) {
    val remaining: Double get() = allowance + carriedOver - taken - planned
}

/** One month of the year overview. Day counts only include days the contract has hours for. */
data class MonthSummary(
    val month: YearMonth,
    val workdays: Int,
    val vacation: Int,
    val sick: Int,
    val daysOff: Int,
    val target: Long,
    val targetSoFar: Long,
    val worked: Long,
) {
    val difference: Long get() = worked - targetSoFar
}

data class TaskTotal(val text: String, val millis: Long, val days: Int, val activityId: Long)
