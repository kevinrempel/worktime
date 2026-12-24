package com.kevinrempel.worktime.calendar

import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.BackupData
import com.kevinrempel.worktime.data.DayOff
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Ids
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.data.TimeCalc
import com.kevinrempel.worktime.data.WorkSession
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.UUID

/*
 * Calendar import: events of the calendars you chose become vacation days, business trips
 * (entries + a What I did point) and meetings (What I did points). Where the events come from
 * is the caller's business (desktop: Thunderbird). Imports keep in step with the calendar, but
 * anything you changed or deleted by hand is never touched again ([ImportState.ignored]).
 */

/** What a calendar is used for. Every calendar starts as [OFF]: nothing is read from it. */
enum class CalendarRole { OFF, AUTO, MEETING, TRAVEL, VACATION }

enum class EventKind { MEETING, TRAVEL, VACATION }

/**
 * One occurrence of a calendar event. [key] is stable for the occurrence (calendar, event, start).
 * Timed events: [begin]/[end] in epoch millis. All-day events: UTC midnights, [end] exclusive.
 */
data class CalendarEvent(
    val key: String,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val role: CalendarRole,
    val categories: List<String> = emptyList(),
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

/** One thing an import made, with what it looked like then: if that changed, you changed it. */
data class Tracked(val kind: EventKind, val date: String, val fingerprint: String)

/**
 * What earlier imports made ([tracked]) and what you took over ([ignored]: changed or deleted by
 * hand). Keys: the source for an entry or a vacation day, source + "#task" for a What I did point,
 * so deleting a trip's point keeps its entry. [travelPlaceId] = the place business trips go to.
 */
data class ImportState(
    val tracked: Map<String, Tracked> = emptyMap(),
    val ignored: Set<String> = emptySet(),
    val travelPlaceId: Long? = null,
) {
    fun encode(): String = JSONObject()
        .put("tracked", JSONArray(tracked.map { (k, t) -> JSONObject().put("source", k).put("kind", t.kind.name).put("date", t.date).put("fp", t.fingerprint) }))
        .put("ignored", JSONArray(ignored.sorted()))
        .put("travelPlaceId", travelPlaceId ?: JSONObject.NULL)
        .toString(1)

    companion object {
        fun decode(text: String?): ImportState {
            if (text.isNullOrBlank()) return ImportState()
            return runCatching {
                val o = JSONObject(text)
                val t = o.getJSONArray("tracked")
                val ig = o.getJSONArray("ignored")
                ImportState(
                    tracked = (0 until t.length()).associate { i ->
                        val x = t.getJSONObject(i)
                        x.getString("source") to Tracked(EventKind.valueOf(x.getString("kind")), x.getString("date"), x.getString("fp"))
                    },
                    ignored = (0 until ig.length()).map { ig.getString(it) }.toSet(),
                    travelPlaceId = if (o.isNull("travelPlaceId")) null else o.getLong("travelPlaceId"),
                )
            }.getOrDefault(ImportState())
        }
    }
}

object CalendarImport {
    private val vacationWords = listOf("urlaub", "vacation", "ferien", "day off", "holiday", "abwesend")
    private val travelWords = listOf("dienstreise", "geschäftsreise", "geschaeftsreise", "business trip", "business travel", "travel")

    /** All-day business trips start at 08:00 and last the day's target. */
    val ALL_DAY_START: LocalTime = LocalTime.of(8, 0)

    /** What [e] is, from its calendar's role and, for AUTO, words in its title and categories. */
    fun kind(e: CalendarEvent): EventKind? {
        val t = (listOf(e.title) + e.categories).joinToString(" ").lowercase()
        return when (e.role) {
            CalendarRole.OFF -> null
            CalendarRole.MEETING -> if (e.allDay) null else EventKind.MEETING
            CalendarRole.TRAVEL -> EventKind.TRAVEL
            CalendarRole.VACATION -> EventKind.VACATION
            CalendarRole.AUTO -> when {
                vacationWords.any { it in t } -> EventKind.VACATION
                travelWords.any { it in t } -> EventKind.TRAVEL
                e.allDay -> null // birthdays, reminders: not work
                else -> EventKind.MEETING
            }
        }
    }

    /** Id of an imported entry: the same for the same event and day, on every run. */
    fun stableId(source: String): Long =
        (1L shl 40) + (UUID.nameUUIDFromBytes(source.toByteArray()).mostSignificantBits and Long.MAX_VALUE) % (Long.MAX_VALUE - (1L shl 40))

    private fun days(e: CalendarEvent): List<LocalDate> {
        val first: LocalDate
        val last: LocalDate
        if (e.allDay) {
            first = Instant.ofEpochMilli(e.begin).atZone(ZoneOffset.UTC).toLocalDate()
            last = Instant.ofEpochMilli(e.end).atZone(ZoneOffset.UTC).toLocalDate().minusDays(1)
        } else {
            first = TimeCalc.dateOf(e.begin)
            last = TimeCalc.dateOf(maxOf(e.begin, e.end - 1))
        }
        val out = mutableListOf<LocalDate>()
        var d = first
        while (!d.isAfter(last) && out.size < 400) { out += d; d = d.plusDays(1) }
        return out
    }

    /** Turns [events] into what should be in WorkTime for [from]..[to] (what you took over is [apply]'s business). */
    fun plan(events: List<CalendarEvent>, s: Snapshot, from: LocalDate, to: LocalDate): ImportPlan {
        val vacation = LinkedHashMap<LocalDate, String>()
        val sessions = mutableListOf<PlannedSession>()
        val tasks = mutableListOf<PlannedTask>()
        for (e in events) {
            val kind = kind(e) ?: continue
            for (d in days(e)) {
                if (d.isBefore(from) || d.isAfter(to)) continue
                val source = "cal:${e.key}:$d"
                val dayStart = TimeCalc.millisOf(d, LocalTime.MIDNIGHT)
                val dayEnd = TimeCalc.millisOf(d.plusDays(1), LocalTime.MIDNIGHT)
                when (kind) {
                    EventKind.VACATION ->
                        // Only working days: weekends, holidays and company days don't use vacation.
                        if (s.targetMinutesFor(d) > 0 && s.defaultType(d) == DayType.WORK) vacation[d] = source
                    EventKind.MEETING -> {
                        val minutes = ((minOf(e.end, dayEnd) - maxOf(e.begin, dayStart)) / 60_000).toInt()
                        if (minutes > 0) tasks += PlannedTask(source, d, e.title.trim().ifBlank { "Meeting" }, minutes, Activity.MEETING)
                    }
                    EventKind.TRAVEL -> {
                        val start: Long
                        val end: Long
                        if (e.allDay) {
                            val target = s.targetMinutesFor(d)
                            if (target <= 0 || s.defaultType(d) != DayType.WORK) continue // no hours to count on a free day
                            start = TimeCalc.millisOf(d, ALL_DAY_START)
                            end = start + target * 60_000L
                        } else {
                            start = maxOf(e.begin, dayStart)
                            end = minOf(e.end, dayEnd)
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

    /** What [apply] did. [data] = the new data, or null when nothing changed. */
    data class Applied(val data: BackupData?, val state: ImportState, val added: Int, val updated: Int, val removed: Int)

    private fun fp(s: WorkSession) = "${s.startTime}-${s.endTime}-${s.placeId}"
    private fun fp(t: DayTask) = "${t.text}|${t.minutes}|${t.activityId}"
    private fun fp(t: PlannedTask) = "${t.text}|${t.minutes}|${t.activityId}"

    /**
     * Brings [current] in line with [plan]. Things an earlier import made and you changed or
     * deleted since become yours ([ImportState.ignored]); the rest follows the calendar.
     * A trip is not entered where you already have entries at that time (its point still is).
     * [travelPlaceName] names the place for business trips if it has to be made.
     */
    fun apply(current: BackupData, plan: ImportPlan, state: ImportState, travelPlaceName: String): Applied {
        fun inRange(date: String) = LocalDate.parse(date).let { !it.isBefore(plan.from) && !it.isAfter(plan.to) }
        val ignored = state.ignored.toMutableSet()
        val tracked = state.tracked.toMutableMap()
        var sessions = current.sessions.toMutableList()
        var breaks = current.breaks
        val daysOff = current.daysOff.associateBy { it.date }.toMutableMap()
        val tasksByDay = current.tasks.groupBy { it.date }.mapValues { (_, l) -> l.sortedBy { it.position }.toMutableList() }.toMutableMap()
        var places = current.places
        var added = 0
        var updated = 0
        var removed = 0

        // 1. What you changed or deleted since the last import is yours from now on.
        for ((source, t) in tracked.toMap()) {
            if (!inRange(t.date)) continue
            val stillOurs = when (t.kind) {
                EventKind.TRAVEL, EventKind.MEETING -> when {
                    t.fingerprint.startsWith("S:") -> sessions.firstOrNull { it.id == stableId(source) }?.let { "S:" + fp(it) == t.fingerprint } == true
                    else -> tasksByDay[t.date].orEmpty().any { "T:" + fp(it) == t.fingerprint }
                }
                EventKind.VACATION -> daysOff[t.date]?.type == DayType.VACATION
            }
            if (!stillOurs) {
                tracked.remove(source)
                ignored += source
            }
        }
        val wantedSessions = plan.sessions.filter { it.source !in ignored }.associateBy { it.source }
        val wantedTasks = plan.tasks.associateBy { it.source + "#task" }.filterKeys { it !in ignored }
        val wantedVacation = plan.vacation.filterValues { it !in ignored }

        // 2. Business trips: entries at the travel place.
        var travelPlaceId = state.travelPlaceId
        for ((source, t) in tracked.toMap()) {
            if (!t.fingerprint.startsWith("S:") || !inRange(t.date) || source in wantedSessions) continue
            val id = stableId(source)
            sessions.removeAll { it.id == id }
            breaks = breaks.filter { it.sessionId != id }
            tracked.remove(source)
            removed++
        }
        for ((source, w) in wantedSessions) {
            val id = stableId(source)
            val existing = sessions.firstOrNull { it.id == id }
            if (existing != null && source in tracked) {
                if (existing.startTime != w.start || existing.endTime != w.end) {
                    val moved = existing.copy(startTime = w.start, endTime = w.end)
                    sessions[sessions.indexOf(existing)] = moved
                    tracked[source] = Tracked(EventKind.TRAVEL, w.date.toString(), "S:" + fp(moved))
                    updated++
                }
                continue
            }
            if (existing != null) continue
            val overlaps = sessions.any { s -> s.startTime < w.end && (s.endTime ?: Long.MAX_VALUE) > w.start }
            if (overlaps) continue
            if (travelPlaceId == null || places.none { it.id == travelPlaceId }) {
                val p = Place(Ids.next(), travelPlaceName, "train", "sky", (places.maxOfOrNull { it.sortOrder } ?: -1) + 1)
                places = places + p
                travelPlaceId = p.id
            }
            val s = WorkSession(id = id, startTime = w.start, endTime = w.end, placeId = travelPlaceId)
            sessions += s
            tracked[source] = Tracked(EventKind.TRAVEL, w.date.toString(), "S:" + fp(s))
            added++
        }

        // 3. Vacation days, only on days without a day type of their own.
        for ((source, t) in tracked.toMap()) {
            if (t.kind != EventKind.VACATION || !inRange(t.date) || source in wantedVacation.values) continue
            daysOff.remove(t.date)
            tracked.remove(source)
            removed++
        }
        for ((date, source) in wantedVacation) {
            if (source in tracked) continue
            val key = date.toString()
            if (daysOff.containsKey(key)) continue // you set this day yourself
            daysOff[key] = DayOff(key, DayType.VACATION)
            tracked[source] = Tracked(EventKind.VACATION, key, "V")
            added++
        }

        // 4. What I did points: ours follow the calendar, yours stay where they are.
        for ((key, t) in tracked.toMap()) {
            if (!t.fingerprint.startsWith("T:") || !inRange(t.date)) continue
            val w = wantedTasks[key]
            val list = tasksByDay[t.date] ?: continue
            val i = list.indexOfFirst { "T:" + fp(it) == t.fingerprint }
            if (i < 0) continue
            if (w == null) {
                list.removeAt(i); tracked.remove(key); removed++
            } else if ("T:" + fp(w) != t.fingerprint) {
                list[i] = list[i].copy(text = w.text, minutes = w.minutes, activityId = w.activityId)
                tracked[key] = Tracked(t.kind, t.date, "T:" + fp(w))
                updated++
            }
        }
        for ((key, w) in wantedTasks) {
            if (key in tracked) continue
            val date = w.date.toString()
            val list = tasksByDay.getOrPut(date) { mutableListOf() }
            list += DayTask(date = date, position = list.size, text = w.text, minutes = w.minutes, activityId = w.activityId)
            val kind = if (w.activityId == Activity.TRAVEL) EventKind.TRAVEL else EventKind.MEETING
            tracked[key] = Tracked(kind, date, "T:" + fp(w))
            added++
        }

        // Ignored sources of days before the range can't come back: forget them.
        ignored.removeAll { key ->
            key.removeSuffix("#task").substringAfterLast(':').let { d -> runCatching { LocalDate.parse(d).isBefore(plan.from) }.getOrDefault(false) }
        }
        val newState = ImportState(tracked, ignored, travelPlaceId)
        if (added + updated + removed == 0) return Applied(null, newState, 0, 0, 0)
        val tasks = tasksByDay.values.flatMap { l -> l.mapIndexed { i, t -> t.copy(position = i) } }
        val data = current.copy(
            places = places,
            sessions = sessions,
            breaks = breaks,
            daysOff = daysOff.values.toList(),
            tasks = tasks,
        )
        return Applied(data, newState, added, updated, removed)
    }
}
