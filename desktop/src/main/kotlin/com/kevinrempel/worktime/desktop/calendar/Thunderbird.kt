package com.kevinrempel.worktime.desktop.calendar

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.kevinrempel.worktime.calendar.CalendarEvent
import com.kevinrempel.worktime.calendar.CalendarRole
import com.kevinrempel.worktime.calendar.RRule
import com.kevinrempel.worktime.calendar.Recurrence
import org.json.JSONArray
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/*
 * Thunderbird's calendars, read straight from its profile (no network, no password): the list of
 * calendars from prefs.js, the events from calendar-data/cache.sqlite (CalDAV/ICS calendars kept
 * offline) and local.sqlite (calendars "on this computer").
 *
 * The format, checked on a real profile (Thunderbird 128 ESR): cal_events.event_start/event_end in
 * microseconds; timed events UTC with event_start_tz (e.g. "Europe/Berlin"); all-day events
 * (flags & 8) at UTC midnight with tz "floating", end exclusive. A series (flags & 16) has its
 * RRULE/EXDATE/RDATE lines in cal_recurrence; a moved or changed occurrence is another cal_events
 * row with the same id and recurrence_id = the original start. Thunderbird keeps the database
 * locked and its latest changes in the -wal file, so both are copied and the copy is read.
 */

/** A calendar in Thunderbird. [id] = its registry id, the cal_id of its events. */
data class TbCalendar(val id: String, val name: String, val type: String, val disabled: Boolean, val email: String?)

object Thunderbird {
    private const val ALL_DAY = 8
    private const val RECURRING = 16

    /** Profile folders that have calendar data, the default one first. */
    fun profiles(home: File = File(System.getProperty("user.home"))): List<File> {
        val bases = listOf(".thunderbird", "snap/thunderbird/common/.thunderbird", ".var/app/org.mozilla.Thunderbird/.thunderbird")
            .map { File(home, it) }.filter { it.isDirectory }
        val out = mutableListOf<File>()
        for (base in bases) {
            val ini = File(base, "profiles.ini")
            val listed = if (ini.isFile) parseIni(ini.readText()) else emptyList()
            val defaults = listed.filter { it.second }.map { it.first }
            val all = (defaults + listed.map { it.first } + (base.listFiles()?.filter { it.isDirectory }?.map { it.name } ?: emptyList())).distinct()
            out += all.map { if (File(it).isAbsolute) File(it) else File(base, it) }
                .filter { File(it, "calendar-data").isDirectory }
        }
        return out.distinct().sortedByDescending { p -> File(p, "calendar-data/cache.sqlite").lastModified() }
            .let { sorted -> sorted.sortedByDescending { p -> bases.any { b -> isDefault(b, p) } } }
    }

    private fun isDefault(base: File, p: File): Boolean {
        val ini = File(base, "profiles.ini")
        if (!ini.isFile) return false
        return parseIni(ini.readText()).any { (path, def) -> def && (File(base, path) == p || File(path) == p) }
    }

    /** (Path, is default) of each [Profile…] and [Install…] section of profiles.ini. */
    internal fun parseIni(text: String): List<Pair<String, Boolean>> {
        val out = mutableListOf<Pair<String, Boolean>>()
        var section = ""
        var path: String? = null
        var def = false
        fun flush() {
            if (section.startsWith("Profile") && path != null) out += path!! to def
            path = null; def = false
        }
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.startsWith("[")) { flush(); section = line.trim('[', ']'); continue }
            val (k, v) = line.split('=', limit = 2).let { if (it.size < 2) return@let null to null else it[0] to it[1] }
            when {
                k == null -> {}
                section.startsWith("Install") && k == "Default" -> out += v!! to true
                k == "Path" -> path = v
                k == "Default" && v == "1" -> def = true
            }
        }
        flush()
        return out
    }

    /** The calendars of [profile], as Thunderbird lists them. */
    fun calendars(profile: File): List<TbCalendar> {
        val prefs = readPrefs(File(profile, "prefs.js"))
        val reg = Regex("""^calendar\.registry\.([^.]+)\.(.+)$""")
        val byId = LinkedHashMap<String, MutableMap<String, Any?>>()
        for ((k, v) in prefs) reg.find(k)?.let { m -> byId.getOrPut(m.groupValues[1]) { mutableMapOf() }[m.groupValues[2]] = v }
        return byId.map { (id, p) ->
            val identity = p["imip.identity.key"] as? String
            TbCalendar(
                id = id,
                name = (p["name"] as? String)?.trim().orEmpty().ifEmpty { id.take(8) },
                type = p["type"] as? String ?: "",
                disabled = p["disabled"] == true,
                email = identity?.let { prefs["mail.identity.$it.useremail"] as? String },
            )
        }.sortedBy { it.name.lowercase() }
    }

    /** user_pref("key", value); lines of prefs.js, values as String, Boolean or Number. */
    internal fun readPrefs(f: File): Map<String, Any?> {
        if (!f.isFile) return emptyMap()
        val line = Regex("""^user_pref\("((?:[^"\\]|\\.)*)",\s*(.*)\);\s*$""")
        val out = mutableMapOf<String, Any?>()
        for (l in f.readLines()) {
            val m = line.find(l.trim()) ?: continue
            out[m.groupValues[1]] = runCatching { JSONArray("[" + m.groupValues[2] + "]").get(0) }.getOrNull()
        }
        return out
    }

    /** What one read found: the occurrences, and series whose repeat rule isn't understood (titles). */
    data class Read(val events: List<CalendarEvent>, val unsupported: List<String>)

    /**
     * The occurrences from [from] to [to] of the calendars in [roles] (role OFF is never asked for).
     * Declined (by the calendar's own address) and cancelled ones are left out.
     */
    fun read(profile: File, calendars: List<TbCalendar>, roles: Map<String, CalendarRole>, from: LocalDate, to: LocalDate): Read {
        val wanted = calendars.filter { (roles[it.id] ?: CalendarRole.OFF) != CalendarRole.OFF }
        if (wanted.isEmpty()) return Read(emptyList(), emptyList())
        val events = mutableListOf<CalendarEvent>()
        val unsupported = mutableListOf<String>()
        for (name in listOf("cache.sqlite", "local.sqlite")) {
            val db = File(profile, "calendar-data/$name")
            if (!db.isFile) continue
            withCopy(db) { conn ->
                val r = readDb(conn, wanted, roles, from, to)
                events += r.events
                unsupported += r.unsupported
            }
        }
        return Read(events, unsupported.distinct())
    }

    /** Copies [db] and its -wal into a temporary folder, opens the copy, deletes it afterwards. */
    private fun <T> withCopy(db: File, block: (SQLiteConnection) -> T): T {
        val dir = Files.createTempDirectory("worktime-tb").toFile()
        try {
            db.copyTo(File(dir, db.name))
            File(db.path + "-wal").takeIf { it.isFile }?.copyTo(File(dir, db.name + "-wal"))
            val conn = BundledSQLiteDriver().open(File(dir, db.name).path)
            try { return block(conn) } finally { conn.close() }
        } finally {
            dir.deleteRecursively()
        }
    }

    private class Row(
        val calId: String, val id: String, val title: String, val flags: Int,
        val start: Long, val end: Long, val tz: String, val recurrenceId: Long?, val status: String?,
    )

    private fun <T> SQLiteConnection.query(sql: String, map: (androidx.sqlite.SQLiteStatement) -> T): List<T> =
        prepare(sql).use { st -> buildList { while (st.step()) add(map(st)) } }

    private fun readDb(conn: SQLiteConnection, cals: List<TbCalendar>, roles: Map<String, CalendarRole>, from: LocalDate, to: LocalDate): Read {
        val ids = cals.joinToString(",") { "'" + it.id.replace("'", "''") + "'" }
        val rows = conn.query(
            "SELECT cal_id, id, title, flags, event_start, event_end, event_start_tz, recurrence_id, ical_status FROM cal_events WHERE cal_id IN ($ids)",
        ) { st ->
            Row(
                st.getText(0), st.getText(1), if (st.isNull(2)) "" else st.getText(2), st.getLong(3).toInt(),
                st.getLong(4), if (st.isNull(5)) st.getLong(4) else st.getLong(5), if (st.isNull(6)) "UTC" else st.getText(6),
                if (st.isNull(7)) null else st.getLong(7), if (st.isNull(8)) null else st.getText(8),
            )
        }
        val recurrence = conn.query("SELECT cal_id, item_id, icalString FROM cal_recurrence WHERE cal_id IN ($ids)") { st ->
            (st.getText(0) to st.getText(1)) to st.getText(2)
        }.groupBy({ it.first }, { it.second })
        val attendees = conn.query("SELECT cal_id, item_id, recurrence_id, icalString FROM cal_attendees WHERE cal_id IN ($ids)") { st ->
            Triple(st.getText(0), st.getText(1), if (st.isNull(2)) null else st.getLong(2)) to st.getText(3)
        }.groupBy({ it.first }, { it.second })
        val categories = conn.query("SELECT cal_id, item_id, recurrence_id, value FROM cal_properties WHERE cal_id IN ($ids) AND key = 'CATEGORIES'") { st ->
            Triple(st.getText(0), st.getText(1), if (st.isNull(2)) null else st.getLong(2)) to st.getText(3)
        }.groupBy({ it.first }, { it.second })
        val calById = cals.associateBy { it.id }
        val exceptions = rows.filter { it.recurrenceId != null }.associateBy { Triple(it.calId, it.id, it.recurrenceId) }
        val out = mutableListOf<CalendarEvent>()
        val unsupported = mutableListOf<String>()

        fun declined(r: Row, rid: Long?): Boolean {
            val email = calById[r.calId]?.email?.lowercase() ?: return false
            val lines = attendees[Triple(r.calId, r.id, rid)] ?: attendees[Triple(r.calId, r.id, null)] ?: return false
            return lines.any { l -> l.lowercase().contains("mailto:$email") && l.contains("PARTSTAT=DECLINED") }
        }

        fun emit(r: Row, rawStart: Long, rid: Long?) {
            if (r.status.equals("CANCELLED", ignoreCase = true) || declined(r, rid)) return
            val allDay = r.flags and ALL_DAY != 0
            val duration = r.end - r.start
            val beginMs = toMillis(rawStart, r.tz, allDay)
            val endMs = toMillis(rawStart + duration, r.tz, allDay)
            val cats = (categories[Triple(r.calId, r.id, rid)] ?: categories[Triple(r.calId, r.id, null)]).orEmpty()
                .flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }
            out += CalendarEvent(
                key = r.calId.take(8) + ":" + r.id + ":" + (rid ?: rawStart),
                title = r.title, begin = beginMs, end = endMs, allDay = allDay,
                role = roles[r.calId] ?: CalendarRole.OFF, categories = cats,
            )
        }

        for (r in rows.filter { it.recurrenceId == null }) {
            val allDay = r.flags and ALL_DAY != 0
            if (r.flags and RECURRING == 0) {
                val e = toMillis(r.end, r.tz, allDay)
                val b = toMillis(r.start, r.tz, allDay)
                if (e > millisOf(from) && b < millisOf(to.plusDays(1))) emit(r, r.start, null)
                continue
            }
            val lines = recurrence[r.calId to r.id].orEmpty().flatMap { it.lines() }.map { it.trim() }.filter { it.isNotEmpty() }
            val zone = zoneOf(r.tz, allDay)
            val wall = LocalDateTime.ofInstant(Instant.ofEpochMilli(r.start / 1000), zone)
            val excluded = mutableSetOf<Instant>()
            val excludedDates = mutableSetOf<LocalDate>()
            val extra = mutableListOf<Instant>()
            val rules = mutableListOf<RRule>()
            var ok = true
            for (l in lines) {
                val head = l.substringBefore(':').uppercase()
                val name = head.substringBefore(';')
                when (name) {
                    "RRULE" -> RRule.parse(l)?.let { rules += it } ?: run { ok = false }
                    "EXDATE", "RDATE" -> {
                        // From the line as written: zone ids are case-sensitive ("Europe/Berlin").
                        val tzid = Regex("TZID=([^;:]+)", RegexOption.IGNORE_CASE).find(l.substringBefore(':'))?.groupValues?.get(1)
                            ?.let { zoneOf(it, false) } ?: zone
                        for (v in l.substringAfter(':').split(',')) {
                            val (d, t) = RRule.parseDateOrTime(v, tzid)
                            if (name == "EXDATE") { d?.let { excludedDates += it }; t?.let { excluded += it } }
                            else (t ?: d?.atStartOfDay(zone)?.toInstant())?.let { extra += it }
                        }
                    }
                    else -> {} // EXRULE and others: none in practice
                }
            }
            if (!ok || rules.isEmpty()) {
                unsupported += r.title.ifBlank { r.id }
                continue
            }
            val starts = (rules.flatMap { Recurrence.expand(it, wall, zone, from.minusDays(1), to.plusDays(1), excluded, excludedDates) } + extra)
                .distinct().sorted()
            for (s in starts) {
                val raw = s.toEpochMilli() * 1000
                val ex = exceptions[Triple(r.calId, r.id, raw)]
                if (ex != null) emit(ex, ex.start, raw) else emit(r, raw, null)
            }
        }
        return Read(out, unsupported)
    }

    private fun millisOf(d: LocalDate) = d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /**
     * Thunderbird's microseconds → epoch millis. All-day: kept as UTC midnight (what CalendarEvent
     * expects). Floating timed events are wall-clock time written as UTC: read as local time.
     */
    internal fun toMillis(raw: Long, tz: String, allDay: Boolean): Long {
        val ms = raw / 1000
        if (allDay || tz != "floating") return ms
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneOffset.UTC).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    /** The zone a series repeats in. All-day and floating ones repeat in "UTC" (wall-clock values). */
    internal fun zoneOf(tz: String, allDay: Boolean): ZoneId = when {
        allDay || tz == "floating" || tz == "UTC" -> ZoneOffset.UTC
        else -> runCatching { ZoneId.of(tz) }.getOrNull() ?: WINDOWS_ZONES[tz]?.let(ZoneId::of) ?: ZoneId.systemDefault()
    }

    /** Outlook/Exchange zone names that show up in invitations. */
    private val WINDOWS_ZONES = mapOf(
        "W. Europe Standard Time" to "Europe/Berlin",
        "Central Europe Standard Time" to "Europe/Budapest",
        "Romance Standard Time" to "Europe/Paris",
        "GMT Standard Time" to "Europe/London",
        "Central European Standard Time" to "Europe/Warsaw",
        "E. Europe Standard Time" to "Europe/Chisinau",
        "FLE Standard Time" to "Europe/Kiev",
        "Eastern Standard Time" to "America/New_York",
        "Pacific Standard Time" to "America/Los_Angeles",
        "UTC" to "UTC",
    )
}
