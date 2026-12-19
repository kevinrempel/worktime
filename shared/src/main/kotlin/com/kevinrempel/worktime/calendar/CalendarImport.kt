package com.kevinrempel.worktime.calendar

import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.data.TimeCalc
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.UUID

/** What a calendar is used for. Every calendar starts as [OFF]: nothing is read from it. */
enum class CalendarRole { OFF, AUTO, MEETING, TRAVEL, VACATION }

enum class EventKind { MEETING, TRAVEL, VACATION }

/**
 * One occurrence of a calendar event. [key] is stable for the occurrence (calendar, event, start);
 * for all-day events [begin]/[end] are UTC midnights, [end] exclusive.
 */
data class CalendarEvent(
    val key: String,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val role: CalendarRole,
)

data class PlannedSession(val source: String, val date: LocalDate, val start: Long, val end: Long)
data class PlannedTask(val source: String, val date: LocalDate, val text: String, val minutes: Int, val activityId: Long)

/** What the calendar says for the days [from]..[to]. */
data class ImportPlan(
    val from: LocalDate,
    val to: LocalDate,
    val vacation: Map<LocalDate, String>,
    val sessions: List<PlannedSession>,
    val tasks: List<PlannedTask>,
)

object CalendarImport {
    private val vacationWords = listOf("urlaub", "vacation", "ferien", "day off")
    private val travelWords = listOf("dienstreise", "geschäftsreise", "geschaeftsreise", "business trip", "business travel", "travel")

    /** Hours of an all-day business trip start at 08:00 and last the contract's hours. */
    val ALL_DAY_START: LocalTime = LocalTime.of(8, 0)

    fun kind(e: CalendarEvent): EventKind? {
        val t = e.title.lowercase()
        return when (e.role) {
            CalendarRole.OFF -> null
            CalendarRole.MEETING -> if (e.allDay) null else EventKind.MEETING
            CalendarRole.TRAVEL -> EventKind.TRAVEL
            CalendarRole.VACATION -> EventKind.VACATION
            CalendarRole.AUTO -> when {
                vacationWords.any { it in t } -> EventKind.VACATION
                travelWords.any { it in t } -> EventKind.TRAVEL
                e.allDay -> null // e.g. birthdays or reminders: not work
                else -> EventKind.MEETING
            }
        }
    }

    /** Id for an imported entry: the same on every device for the same event and day. */
    fun stableId(source: String): Long =
        (1L shl 40) + (UUID.nameUUIDFromBytes(source.toByteArray()).mostSignificantBits and Long.MAX_VALUE) % (Long.MAX_VALUE - (1L shl 40))

    private fun days(e: CalendarEvent): List<LocalDate> {
        val first: LocalDate
        val last: LocalDate
        if (e.allDay) {
            first = java.time.Instant.ofEpochMilli(e.begin).atZone(ZoneOffset.UTC).toLocalDate()
            last = java.time.Instant.ofEpochMilli(e.end).atZone(ZoneOffset.UTC).toLocalDate().minusDays(1)
        } else {
            first = TimeCalc.dateOf(e.begin)
            last = TimeCalc.dateOf(maxOf(e.begin, e.end - 1))
        }
        val out = mutableListOf<LocalDate>()
        var d = first
        while (!d.isAfter(last) && out.size < 400) { out += d; d = d.plusDays(1) }
        return out
    }

    /**
     * Turns the events into what should be in WorkTime for [from]..[to]. Items the user changed or
     * removed by hand ([ignored] sources) are left out.
     */
    fun plan(events: List<CalendarEvent>, s: Snapshot, from: LocalDate, to: LocalDate, ignored: Set<String>): ImportPlan {
        val vacation = LinkedHashMap<LocalDate, String>()
        val sessions = mutableListOf<PlannedSession>()
        val tasks = mutableListOf<PlannedTask>()
        for (e in events) {
            val kind = kind(e) ?: continue
            for (d in days(e)) {
                if (d.isBefore(from) || d.isAfter(to)) continue
                val source = "cal:${e.key}:$d"
                if (source in ignored) continue
                when (kind) {
                    EventKind.VACATION -> {
                        // Only working days: weekends, holidays and company days don't use vacation.
                        if (s.targetMinutesOn(d) > 0 && s.holiday(d) == null && s.defaultType(d) == DayType.WORK) vacation[d] = source
                    }
                    EventKind.MEETING -> {
                        val start = maxOf(e.begin, TimeCalc.millisOf(d, LocalTime.MIDNIGHT))
                        val end = minOf(e.end, TimeCalc.millisOf(d.plusDays(1), LocalTime.MIDNIGHT))
                        val minutes = ((end - start) / 60_000).toInt()
                        if (minutes > 0) tasks += PlannedTask(source, d, e.title.trim().ifBlank { "Meeting" }, minutes, Activity.MEETING)
                    }
                    EventKind.TRAVEL -> {
                        val start: Long
                        val end: Long
                        if (e.allDay) {
                            val target = s.targetMinutesOn(d)
                            if (target <= 0) continue // an all-day trip on a free day has no hours to count
                            start = TimeCalc.millisOf(d, ALL_DAY_START)
                            end = start + target * 60_000L
                        } else {
                            start = maxOf(e.begin, TimeCalc.millisOf(d, LocalTime.MIDNIGHT))
                            end = minOf(e.end, TimeCalc.millisOf(d.plusDays(1), LocalTime.MIDNIGHT))
                        }
                        if (end <= start) continue
                        sessions += PlannedSession(source, d, start, end)
                        tasks += PlannedTask(source, d, e.title.trim().ifBlank { "Business trip" }, ((end - start) / 60_000).toInt(), Activity.TRAVEL)
                    }
                }
            }
        }
        return ImportPlan(from, to, vacation, sessions, tasks)
    }
}
