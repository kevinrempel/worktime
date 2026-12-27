package com.kevinrempel.worktime.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.MonthDay
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.IsoFields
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

/** The next day off: a public holiday, or a run of booked days off ([first] to [last], vacation or overtime off). */
sealed interface NextDayOff {
    val first: LocalDate
    data class PublicHoliday(override val first: LocalDate, val holiday: Holiday) : NextDayOff
    /** [type] is the type of the first day. */
    data class Booked(override val first: LocalDate, val last: LocalDate, val type: DayType = DayType.VACATION) : NextDayOff
}

/** One month in the year overview. [overtime] counts days from the tracking start up to today. */
data class MonthStats(val month: YearMonth, val worked: Long, val overtime: Long, val hasData: Boolean)

/**
 * Vacation of one [year]. [booked] = vacation days on workdays, taken and planned. [carriedIn] = days
 * left from the year before (negative = overdrawn). Carried days not used by [expiry] lapse:
 * [lapsing] of them aren't covered by days booked up to then.
 */
data class VacationYear(
    val year: Int,
    val allowance: Int,
    val carriedIn: Int,
    val booked: Int,
    val lapsing: Int = 0,
    val expiry: LocalDate? = null,
) {
    /** Days left once the [lapsing] carried days are gone; this is also what moves on to the next year. */
    val left: Int get() = allowance + carriedIn - lapsing - booked
    /** Carried days that can still be booked on top of [left]: up to and on [expiry], afterwards 0. */
    fun stillUsable(today: LocalDate): Int = if (expiry != null && !today.isAfter(expiry)) lapsing else 0
    /** Days booked beyond what covers them. Carried days don't cover vacation after [expiry]. */
    val over: Int get() = (-left).coerceAtLeast(0)
    /** Days that can still be booked on [today]. */
    fun available(today: LocalDate): Int = left.coerceAtLeast(0) + stillUsable(today)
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
    activities: List<Activity> = Activity.DEFAULTS,
    hourChanges: List<HoursChange> = emptyList(),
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
    /** All activities in their order, archived ones last. */
    val activities: List<Activity> = activities.sortedWith(compareBy({ it.archived }, { it.sortOrder }, { it.id }))
    /** The activities offered for new points. */
    val activeActivities: List<Activity> = this.activities.filter { !it.archived }
    private val activitiesById = activities.associateBy { it.id }
    /** Changes of working hours, oldest first. */
    val hourChanges: List<HoursChange> = hourChanges.sortedBy { it.validFrom }
    /** Recurring company days off, in calendar order (also while [AppSettings.companyDaysOff] is off). */
    val companyDays: List<MonthDay> = companyDays.map { it.day }.sorted()
    private val companyDaySet = this.companyDays.toSet()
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

    /** The "What I did" points of a day, in order. */
    fun tasksOn(date: LocalDate): List<DayTask> = tasksByDay[date].orEmpty()
    /** The points as text, each with its time if given: "Lab report (1:30)". For copies and CSV. */
    fun notePoints(date: LocalDate): List<String> = tasksOn(date).map { t ->
        if (t.minutes == null) t.text else "${t.text} (${t.minutes / 60}:${"%02d".format(t.minutes % 60)})"
    }
    fun activity(id: Long): Activity = activitiesById[id] ?: Activity.missing(id)

    /** Time given to points per activity over [dates], every activity with time, in order. */
    fun byActivity(dates: Iterable<LocalDate>): Map<Activity, Long> {
        val sums = HashMap<Long, Long>()
        for (d in dates) for (t in tasksOn(d)) if (t.minutes != null) sums[t.activityId] = (sums[t.activityId] ?: 0L) + t.minutes * 60_000L
        val r = LinkedHashMap<Activity, Long>()
        for (a in activities) sums.remove(a.id)?.let { if (it > 0) r[a] = it }
        for ((id, v) in sums) if (v > 0) r[activity(id)] = v
        return r
    }

    // ---- Periods with entries (for the jump dialogs) ----

    /** Days with a session, a day type chosen by hand or a "What I did" point. */
    private val entryDays: Set<LocalDate> by lazy { sessionsByDay.keys + overrides.keys + tasksByDay.keys }

    /** Months (1-12) with entries per year, both ascending. [today]'s month is always there. */
    fun monthsWithEntries(today: LocalDate): Map<Int, List<Int>> =
        periods(today, { it.year }, { it.monthValue })

    /** ISO weeks with entries per week-based year, both ascending. [today]'s week is always there. */
    fun weeksWithEntries(today: LocalDate): Map<Int, List<Int>> =
        periods(today, { it.get(IsoFields.WEEK_BASED_YEAR) }, { it.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) })

    private fun periods(today: LocalDate, year: (LocalDate) -> Int, part: (LocalDate) -> Int): Map<Int, List<Int>> =
        (entryDays + today).groupBy(year, part).mapValues { (_, v) -> v.distinct().sorted() }.toSortedMap()

    // ---- Working hours ----

    /** The weekday hours that apply on [date]: the last change on or before it, else the settings. */
    fun dailyTargetsOn(date: LocalDate): List<Int> =
        hourChanges.lastOrNull { !it.from.isAfter(date) }?.dailyTargetMinutes ?: settings.dailyTargetMinutes

    /** Vacation days per year that apply on [date]: the last change that sets them, else the setting. */
    fun vacationDaysOn(date: LocalDate): Int =
        hourChanges.lastOrNull { !it.from.isAfter(date) && it.vacationDays != null }?.vacationDays ?: settings.vacationDaysPerYear

    /**
     * Vacation days of [year]. If they change during the year, each part counts in proportion to its
     * calendar days, and the sum is rounded to full days (half a day or more rounds up).
     * The year of [AppSettings.jobStart] gets 1/12 per full month of work, always rounded up; years before it get 0.
     * A start on the first working day of a month (e.g. Monday the 2nd) counts as a full month.
     */
    fun vacationAllowance(year: Int): Int {
        val newYear = LocalDate.of(year, 1, 1)
        val jobStart = settings.jobStart
        if (jobStart != null && jobStart.year > year) return 0
        val first = if (jobStart != null && jobStart.isAfter(newYear)) jobStart else newYear
        val end = newYear.plusYears(1)
        val len = java.time.temporal.ChronoUnit.DAYS.between(first, end)
        // Start of each part: 1 January (or the first day of the job), then every change of vacation days within the year.
        val starts = (listOf(first) + hourChanges.map { it.from }.filter { it.year == year && it.isAfter(first) }).distinct().sorted()
        var dayDays = 0L // sum of calendar days × vacation days
        starts.forEachIndexed { i, from ->
            val until = starts.getOrNull(i + 1) ?: end
            dayDays += java.time.temporal.ChronoUnit.DAYS.between(from, until) * vacationDaysOn(from)
        }
        if (first != newYear) {
            val fullMonth = (1 until first.dayOfMonth).map { first.withDayOfMonth(it) }
                .all { it.dayOfWeek.value > 5 || holiday(it) != null }
            val months = 12 - first.monthValue + if (fullMonth) 1 else 0
            return ((dayDays * months + 12 * len - 1) / (12 * len)).toInt()
        }
        return ((2 * dayDays + len) / (2 * len)).toInt()
    }

    /** The normal target of [date]'s weekday under the hours that apply then (ignores days off). */
    fun targetMinutesFor(date: LocalDate): Int = dailyTargetsOn(date)[date.dayOfWeek.value - 1]

    fun holiday(date: LocalDate): Holiday? = Holidays.of(settings.holidayState, date.year)[date]

    /** A recurring company day off that counts on [date]: switched on, on a workday, not a public holiday. */
    fun isCompanyDay(date: LocalDate): Boolean =
        settings.companyDaysOff && MonthDay.from(date) in companyDaySet && holiday(date) == null && isWorkday(date)

    /** The automatic type of [date]: public holiday, then recurring company day, else work. */
    fun defaultType(date: LocalDate): DayType = when {
        holiday(date) != null -> DayType.HOLIDAY
        isCompanyDay(date) -> DayType.COMPANY
        else -> DayType.WORK
    }
    fun dayType(date: LocalDate): DayType = overrides[date] ?: defaultType(date)

    /** Work and overtime-off days keep the weekday's target; other days off have none. */
    fun targetOn(date: LocalDate): Long =
        if (!dayType(date).hasTarget) 0L else targetMinutesFor(date) * 60_000L

    /** Weekday with a target in the settings (not counting days off). */
    fun isWorkday(date: LocalDate): Boolean = targetMinutesFor(date) > 0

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
        val st = settings.holidayState ?: return null
        return (Holidays.of(st, after.year).entries + Holidays.of(st, after.year + 1).entries)
            .filter { it.key.isAfter(after) && dayType(it.key) == DayType.HOLIDAY }
            .minByOrNull { it.key }
            ?.toPair()
    }

    /**
     * The next public holiday or booked day off (vacation, overtime off) after [today], whichever comes first.
     * Booked days run on over weekends and holidays in between ("21 Dec – 2 Jan").
     */
    fun nextDayOff(today: LocalDate): NextDayOff? {
        val start = overrides.filter { (d, t) -> t.isBookedOff && d.isAfter(today) }.keys.minOrNull()
        val hol = nextHoliday(today)
        val company = nextCompanyDay(today)
        if (company != null && (start == null || company.isBefore(start)) && (hol == null || company.isBefore(hol.first))) {
            return NextDayOff.Booked(company, company, DayType.COMPANY)
        }
        if (start == null || (hol != null && hol.first.isBefore(start))) {
            return hol?.let { NextDayOff.PublicHoliday(it.first, it.second) }
        }
        var last: LocalDate = start
        while (true) {
            // Skip days that are off anyway (weekend, holiday, sick); continue if a booked day follows.
            var d = last.plusDays(1)
            var gap = 0
            while (!dayType(d).isBookedOff && (!dayType(d).hasTarget || !isWorkday(d)) && gap < 5) { d = d.plusDays(1); gap++ }
            if (dayType(d).isBookedOff) last = d else break
        }
        return NextDayOff.Booked(start, last, dayType(start))
    }

    /** The next company day off after [after] within a year (recurring or chosen by hand). */
    fun nextCompanyDay(after: LocalDate): LocalDate? =
        (1L..366L).asSequence().map { after.plusDays(it) }.firstOrNull { dayType(it) == DayType.COMPANY }

    // ---- Days off and the year overview ----

    /** The days in [from]..[to] a booking would change: workdays that aren't public holidays or company days off. */
    fun bookableDays(from: LocalDate, to: LocalDate): List<LocalDate> =
        generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }
            .filter { isWorkday(it) && dayType(it) != DayType.HOLIDAY && dayType(it) != DayType.COMPANY }.toList()

    /**
     * How booking [days] as [type] changes the overtime balance. Past days: the change in target.
     * Today and later: an overtime-off day costs its target (you won't work it); other days cost nothing.
     */
    fun bookingDelta(days: List<LocalDate>, type: DayType, today: LocalDate): Long = days.sumOf { d ->
        val std = targetMinutesFor(d) * 60_000L
        fun expected(t: DayType): Long = when {
            d.isBefore(today) -> -(if (t.hasTarget) std else 0L)
            t == DayType.OVERTIME_OFF -> -std
            else -> 0L
        }
        expected(type) - expected(dayType(d))
    }

    /** Days of [type] in [year] that fall on workdays. */
    fun daysOfType(year: Int, type: DayType): List<LocalDate> =
        overrides.filter { (d, t) -> t == type && d.year == year && isWorkday(d) }.keys.sorted()

    /**
     * Vacation of [year]: the allowance, days carried in from the year before (with
     * [AppSettings.vacationCarryOver]) and the vacation days booked. [extra] are days about to be
     * booked as vacation; they count as if they were booked already (also for the carry into later years).
     */
    fun vacationYear(year: Int, extra: Collection<LocalDate> = emptyList()): VacationYear {
        val start = settings.trackingStart.year
        var carried = 0
        if (settings.vacationCarryOver && year >= start) {
            carried = settings.vacationCarriedIn
            for (y in start until year) carried = vacationTotals(y, carried, extra).left
        }
        return vacationTotals(year, carried, extra)
    }

    private fun vacationTotals(year: Int, carried: Int, extra: Collection<LocalDate>): VacationYear {
        val days = daysOfType(year, DayType.VACATION).toSet() + extra.filter { it.year == year }
        // Vacation up to the expiry date uses the carried days first; what's left of them then lapses.
        val expiry = settings.vacationCarryExpiry?.takeIf { carried > 0 }?.atYear(year)
        val lapsing = if (expiry == null) 0 else (carried - days.count { !it.isAfter(expiry) }).coerceAtLeast(0)
        return VacationYear(year, vacationAllowance(year), carried, days.size, lapsing, expiry)
    }

    /** Company days off in [year] on workdays: the recurring ones plus those chosen by hand. */
    fun companyDaysIn(year: Int): Int =
        generateSequence(LocalDate.of(year, 1, 1)) { it.plusDays(1) }.takeWhile { it.year == year }
            .count { isWorkday(it) && dayType(it) == DayType.COMPANY }

    /** Public holidays in [year] that fall on workdays and weren't marked as work. */
    fun holidaysOnWorkdays(year: Int): Int =
        Holidays.of(settings.holidayState, year).keys.count { isWorkday(it) && dayType(it) == DayType.HOLIDAY }

    /** Worked time and overtime per month of [year]. */
    fun yearStats(year: Int, today: LocalDate, now: Long): List<MonthStats> = (1..12).map { m ->
        val ym = YearMonth.of(year, m)
        var worked = 0L
        var ot = 0L
        var data = false
        for (i in 1..ym.lengthOfMonth()) {
            val d = ym.atDay(i)
            val w = workedOn(d, now)
            worked += w
            if (!d.isAfter(today) && !d.isBefore(settings.trackingStart)) { ot += w - targetOn(d); data = true }
            else if (w > 0) data = true
        }
        MonthStats(ym, worked, ot, data)
    }

    fun tag(uid: String?): NfcTag? = uid?.let { tagsByUid[it] }
}
