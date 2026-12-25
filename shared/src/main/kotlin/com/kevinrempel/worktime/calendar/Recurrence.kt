package com.kevinrempel.worktime.calendar

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.TemporalAdjusters

/**
 * Repeat rules of calendar series (iCalendar RRULE, RFC 5545): the part calendars really use.
 * FREQ DAILY/WEEKLY/MONTHLY/YEARLY with INTERVAL, COUNT, UNTIL, BYDAY (also "2TU", "-1FR"),
 * BYMONTHDAY, BYMONTH and WKST=MO. Anything else (BYSETPOS, BYHOUR, BYWEEKNO, …) is refused:
 * [parse] returns null and the series is skipped, never imported wrongly.
 */
data class RRule(
    val freq: Freq,
    val interval: Int = 1,
    val count: Int? = null,
    /** Last allowed start: an instant for timed events, a date (at UTC midnight) for date-only UNTIL. */
    val until: Instant? = null,
    val untilDate: LocalDate? = null,
    /** Weekdays, with an optional ordinal for MONTHLY/YEARLY (0 = every such weekday). */
    val byDay: List<Pair<Int, DayOfWeek>> = emptyList(),
    val byMonthDay: List<Int> = emptyList(),
    val byMonth: List<Int> = emptyList(),
) {
    enum class Freq { DAILY, WEEKLY, MONTHLY, YEARLY }

    companion object {
        private val days = mapOf(
            "MO" to DayOfWeek.MONDAY, "TU" to DayOfWeek.TUESDAY, "WE" to DayOfWeek.WEDNESDAY, "TH" to DayOfWeek.THURSDAY,
            "FR" to DayOfWeek.FRIDAY, "SA" to DayOfWeek.SATURDAY, "SU" to DayOfWeek.SUNDAY,
        )

        /** "FREQ=WEEKLY;BYDAY=TH;UNTIL=20260625T115959Z" (with or without "RRULE:"). null = not supported. */
        fun parse(text: String): RRule? = runCatching {
            val body = text.trim().removePrefix("RRULE:")
            var freq: Freq? = null
            var interval = 1
            var count: Int? = null
            var until: Instant? = null
            var untilDate: LocalDate? = null
            var byDay = emptyList<Pair<Int, DayOfWeek>>()
            var byMonthDay = emptyList<Int>()
            var byMonth = emptyList<Int>()
            for (part in body.split(';').filter { it.isNotBlank() }) {
                val (k, v) = part.split('=', limit = 2).let { it[0].uppercase() to it.getOrElse(1) { "" } }
                when (k) {
                    "FREQ" -> freq = Freq.valueOf(v.uppercase())
                    "INTERVAL" -> interval = v.toInt().also { require(it >= 1) }
                    "COUNT" -> count = v.toInt()
                    "UNTIL" -> parseDateOrTime(v).let { (d, t) -> untilDate = d; until = t }
                    "BYDAY" -> byDay = v.split(',').map { d ->
                        val code = d.takeLast(2).uppercase()
                        val n = d.dropLast(2).ifEmpty { "0" }.toInt()
                        n to (days[code] ?: error("weekday $d"))
                    }
                    "BYMONTHDAY" -> byMonthDay = v.split(',').map { it.toInt() }
                    "BYMONTH" -> byMonth = v.split(',').map { it.toInt() }
                    "WKST" -> require(v.uppercase() == "MO")
                    else -> error("unsupported $k")
                }
            }
            RRule(freq!!, interval, count, until, untilDate, byDay, byMonthDay, byMonth)
        }.getOrNull()

        /** "20260625" → date; "20260625T115959Z" → instant; "20260625T115959" (local) → instant in [zone]. */
        fun parseDateOrTime(v: String, zone: ZoneId = ZoneOffset.UTC): Pair<LocalDate?, Instant?> {
            val s = v.trim()
            if (s.length == 8) return LocalDate.of(s.substring(0, 4).toInt(), s.substring(4, 6).toInt(), s.substring(6, 8).toInt()) to null
            val dt = LocalDateTime.of(
                s.substring(0, 4).toInt(), s.substring(4, 6).toInt(), s.substring(6, 8).toInt(),
                s.substring(9, 11).toInt(), s.substring(11, 13).toInt(), s.substring(13, 15).toInt(),
            )
            return null to if (s.endsWith("Z")) dt.toInstant(ZoneOffset.UTC) else dt.atZone(zone).toInstant()
        }
    }
}

object Recurrence {
    /** Safety limit for one series. */
    private const val MAX_STEPS = 20_000

    /**
     * Starts of the occurrences of a series that begins at [start] (wall-clock time in [zone]; for
     * all-day events midnight and UTC), from [from] to [to] (inclusive, as dates in [zone]).
     * [excluded] = left-out occurrences (EXDATE), as instants, or dates for date-only EXDATEs.
     */
    fun expand(
        rule: RRule,
        start: LocalDateTime,
        zone: ZoneId,
        from: LocalDate,
        to: LocalDate,
        excluded: Set<Instant> = emptySet(),
        excludedDates: Set<LocalDate> = emptySet(),
    ): List<Instant> {
        val out = mutableListOf<Instant>()
        val time = start.toLocalTime()
        val startDate = start.toLocalDate()
        var emitted = 0
        var period = 0L
        var steps = 0
        while (steps++ < MAX_STEPS) {
            val candidates = candidatesFor(rule, startDate, period).sorted()
            period++
            if (candidates.isEmpty()) {
                if (periodStart(rule, startDate, period - 1).isAfter(to)) break else continue
            }
            var done = false
            for (d in candidates) {
                if (d.isBefore(startDate)) continue
                val instant = LocalDateTime.of(d, time).atZone(zone).toInstant()
                if (rule.until != null && instant.isAfter(rule.until)) { done = true; break }
                if (rule.untilDate != null && d.isAfter(rule.untilDate)) { done = true; break }
                if (rule.count != null && emitted >= rule.count) { done = true; break }
                emitted++
                if (d.isAfter(to)) { done = true; break }
                if (!d.isBefore(from) && instant !in excluded && d !in excludedDates) out += instant
            }
            if (done) break
        }
        return out
    }

    private fun periodStart(rule: RRule, start: LocalDate, k: Long): LocalDate = when (rule.freq) {
        RRule.Freq.DAILY -> start.plusDays(k * rule.interval)
        RRule.Freq.WEEKLY -> start.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(k * rule.interval)
        RRule.Freq.MONTHLY -> start.withDayOfMonth(1).plusMonths(k * rule.interval)
        RRule.Freq.YEARLY -> start.withDayOfYear(1).plusYears(k * rule.interval)
    }

    /** The dates the rule produces in its [k]-th period (day, week, month or year). */
    private fun candidatesFor(rule: RRule, start: LocalDate, k: Long): List<LocalDate> {
        val p = periodStart(rule, start, k)
        return when (rule.freq) {
            RRule.Freq.DAILY -> listOf(p).filter { d ->
                (rule.byDay.isEmpty() || rule.byDay.any { it.second == d.dayOfWeek }) &&
                    (rule.byMonth.isEmpty() || d.monthValue in rule.byMonth) &&
                    (rule.byMonthDay.isEmpty() || matchesMonthDay(d, rule.byMonthDay))
            }
            RRule.Freq.WEEKLY -> {
                val days = rule.byDay.map { it.second }.ifEmpty { listOf(start.dayOfWeek) }
                days.map { p.plusDays((it.value - 1).toLong()) }.filter { rule.byMonth.isEmpty() || it.monthValue in rule.byMonth }
            }
            RRule.Freq.MONTHLY -> if (rule.byMonth.isNotEmpty() && p.monthValue !in rule.byMonth) emptyList() else inMonth(rule, p, start)
            RRule.Freq.YEARLY -> {
                val months = rule.byMonth.ifEmpty { listOf(start.monthValue) }
                months.flatMap { m ->
                    val first = p.withMonth(m)
                    if (rule.byDay.isEmpty() && rule.byMonthDay.isEmpty()) listOfNotNull(dayOrNull(first, start.dayOfMonth))
                    else inMonth(rule, first, start)
                }
            }
        }
    }

    /** Dates within the month starting at [first]: BYMONTHDAY, BYDAY (nth or all), else the start's day. */
    private fun inMonth(rule: RRule, first: LocalDate, start: LocalDate): List<LocalDate> {
        val len = first.lengthOfMonth()
        val all = (0 until len).map { first.plusDays(it.toLong()) }
        var days = when {
            rule.byMonthDay.isNotEmpty() -> all.filter { matchesMonthDay(it, rule.byMonthDay) }
            rule.byDay.isNotEmpty() -> emptyList()
            else -> listOfNotNull(dayOrNull(first, start.dayOfMonth))
        }
        if (rule.byDay.isNotEmpty()) {
            val fromDays = rule.byDay.flatMap { (n, dow) ->
                val matching = all.filter { it.dayOfWeek == dow }
                when {
                    n == 0 -> matching
                    n > 0 -> listOfNotNull(matching.getOrNull(n - 1))
                    else -> listOfNotNull(matching.getOrNull(matching.size + n))
                }
            }
            days = if (rule.byMonthDay.isNotEmpty()) days.filter { it in fromDays } else fromDays
        }
        return days.distinct()
    }

    private fun matchesMonthDay(d: LocalDate, byMonthDay: List<Int>): Boolean {
        val len = d.lengthOfMonth()
        return byMonthDay.any { n -> if (n > 0) d.dayOfMonth == n else d.dayOfMonth == len + n + 1 }
    }

    /** That day of the month, or null if the month is too short (31 Feb doesn't happen). */
    private fun dayOrNull(first: LocalDate, day: Int): LocalDate? = if (day <= first.lengthOfMonth()) first.withDayOfMonth(day) else null
}
