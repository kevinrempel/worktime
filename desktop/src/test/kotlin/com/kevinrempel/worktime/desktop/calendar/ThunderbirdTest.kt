package com.kevinrempel.worktime.desktop.calendar

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.kevinrempel.worktime.calendar.CalendarRole
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * A Thunderbird profile in a temporary folder with the tables of a real one (Thunderbird 128 ESR)
 * and rows shaped like a real Nextcloud calendar's.
 */
class ThunderbirdTest {
    private val home: File = Files.createTempDirectory("tb-home").toFile()
    private val berlin = ZoneId.of("Europe/Berlin")
    private val eve = "aaaaaaaa-1111-2222-3333-444455556666"
    private val other = "e3907333-1111-2222-3333-444455556666"

    @After fun cleanUp() { home.deleteRecursively() }

    private fun us(iso: String) = Instant.parse(iso).toEpochMilli() * 1000

    private fun profile(): File {
        val base = File(home, ".thunderbird").apply { mkdirs() }
        File(base, "profiles.ini").writeText(
            "[Install4F96D1932A9F858E]\nDefault=abc.default-esr\nLocked=1\n\n[Profile1]\nName=default\nIsRelative=1\nPath=old.default\n\n" +
                "[Profile0]\nName=default-esr\nIsRelative=1\nPath=abc.default-esr\n",
        )
        File(base, "old.default/calendar-data").mkdirs()
        val p = File(base, "abc.default-esr").apply { File(this, "calendar-data").mkdirs() }
        File(p, "prefs.js").writeText(
            """
            // Mozilla User Preferences
            user_pref("calendar.registry.$eve.cache.enabled", true);
            user_pref("calendar.registry.$eve.imip.identity.key", "id1");
            user_pref("calendar.registry.$eve.name", "Eve");
            user_pref("calendar.registry.$eve.type", "caldav");
            user_pref("calendar.registry.$other.name", "TheGang");
            user_pref("calendar.registry.$other.type", "caldav");
            user_pref("calendar.registry.$other.disabled", false);
            user_pref("mail.identity.id1.useremail", "Eve@Example.org");
            """.trimIndent(),
        )
        return p
    }

    /** Fills cache.sqlite and leaves it open in WAL mode, as Thunderbird does: the rows are only in the -wal. */
    private fun fill(p: File): androidx.sqlite.SQLiteConnection {
        val c = BundledSQLiteDriver().open(File(p, "calendar-data/cache.sqlite").path)
        c.execSQL("PRAGMA journal_mode=WAL")
        c.execSQL("PRAGMA wal_autocheckpoint=0")
        c.execSQL("CREATE TABLE cal_events (cal_id TEXT, id TEXT, time_created INTEGER, last_modified INTEGER, title TEXT, priority INTEGER, privacy TEXT, ical_status TEXT, flags INTEGER, event_start INTEGER, event_end INTEGER, event_stamp INTEGER, event_start_tz TEXT, event_end_tz TEXT, recurrence_id INTEGER, recurrence_id_tz TEXT, alarm_last_ack INTEGER, offline_journal INTEGER)")
        c.execSQL("CREATE TABLE cal_recurrence (item_id TEXT, cal_id TEXT, icalString TEXT)")
        c.execSQL("CREATE TABLE cal_attendees (item_id TEXT, recurrence_id INTEGER, recurrence_id_tz TEXT, cal_id TEXT, icalString TEXT)")
        c.execSQL("CREATE TABLE cal_properties (item_id TEXT, key TEXT, value BLOB, recurrence_id INTEGER, recurrence_id_tz TEXT, cal_id TEXT)")
        fun event(cal: String, id: String, title: String, flags: Int, start: Long, end: Long, tz: String, rid: Long? = null, status: String? = null) =
            c.execSQL(
                "INSERT INTO cal_events (cal_id, id, title, flags, event_start, event_end, event_start_tz, event_end_tz, recurrence_id, recurrence_id_tz, ical_status) VALUES " +
                    "('$cal', '$id', '$title', $flags, $start, $end, '$tz', '$tz', ${rid ?: "NULL"}, ${if (rid != null) "'$tz'" else "NULL"}, ${status?.let { "'$it'" } ?: "NULL"})",
            )
        // All-day vacation Mon 9 – Wed 11 March (UTC midnights, end exclusive, floating).
        event(eve, "v1", "Urlaub", 12, us("2026-03-09T00:00:00Z"), us("2026-03-12T00:00:00Z"), "floating")
        // Weekly Thursdays 14:00 Berlin until 25 June, without 2 April, 9 April moved to Friday 10 April 10:00.
        event(eve, "s1", "Jour fixe", 20, us("2026-03-19T13:00:00Z"), us("2026-03-19T14:00:00Z"), "Europe/Berlin")
        c.execSQL("INSERT INTO cal_recurrence VALUES ('s1', '$eve', 'RRULE:FREQ=WEEKLY;BYDAY=TH;UNTIL=20260625T115959Z')")
        c.execSQL("INSERT INTO cal_recurrence VALUES ('s1', '$eve', 'EXDATE;TZID=Europe/Berlin:20260402T140000')")
        event(eve, "s1", "Jour fixe (moved)", 4, us("2026-04-10T08:00:00Z"), us("2026-04-10T09:30:00Z"), "Europe/Berlin", rid = us("2026-04-09T12:00:00Z"))
        // Declined by me; cancelled; Outlook time zone name; another calendar.
        event(eve, "d1", "Declined talk", 6, us("2026-03-05T09:00:00Z"), us("2026-03-05T10:00:00Z"), "Europe/Berlin")
        c.execSQL("INSERT INTO cal_attendees VALUES ('d1', NULL, NULL, '$eve', 'ATTENDEE;PARTSTAT=DECLINED;CN=Eve:mailto:eve@example.org')")
        c.execSQL("INSERT INTO cal_attendees VALUES ('d1', NULL, NULL, '$eve', 'ATTENDEE;PARTSTAT=ACCEPTED;CN=Bea:mailto:bea@example.org')")
        event(eve, "c1", "Cancelled", 4, us("2026-03-06T09:00:00Z"), us("2026-03-06T10:00:00Z"), "Europe/Berlin", status = "CANCELLED")
        event(eve, "o1", "Teams call", 4, us("2026-03-04T09:00:00Z"), us("2026-03-04T09:30:00Z"), "W. Europe Standard Time")
        c.execSQL("INSERT INTO cal_properties VALUES ('o1', 'CATEGORIES', 'Projekt,Dienstreise', NULL, NULL, '$eve')")
        event(other, "x1", "Group seminar", 4, us("2026-03-04T12:00:00Z"), us("2026-03-04T13:00:00Z"), "Europe/Berlin")
        return c
    }

    @Test fun readsTheChosenCalendarLikeThunderbirdShowsIt() {
        val p = profile()
        val open = fill(p)
        try {
            assertTrue(File(p, "calendar-data/cache.sqlite-wal").length() > 0) // the rows are only in the -wal so far
            assertEquals(p, Thunderbird.profiles(home).first())
            val cals = Thunderbird.calendars(p)
            assertEquals(listOf("Eve", "TheGang"), cals.map { it.name })
            assertEquals("Eve@Example.org", cals.first().email)

            val r = Thunderbird.read(p, cals, mapOf(eve to CalendarRole.AUTO), LocalDate.of(2026, 3, 1), LocalDate.of(2026, 4, 30))
            val byTitle = r.events.groupBy { it.title }
            assertEquals(setOf("Urlaub", "Jour fixe", "Jour fixe (moved)", "Teams call"), byTitle.keys)

            val v = byTitle.getValue("Urlaub").single()
            assertTrue(v.allDay)
            assertEquals(Instant.parse("2026-03-09T00:00:00Z").toEpochMilli(), v.begin)

            val local = { ms: Long -> Instant.ofEpochMilli(ms).atZone(berlin).toLocalDateTime().toString() }
            assertEquals(
                listOf("2026-03-19T14:00", "2026-03-26T14:00", "2026-04-16T14:00", "2026-04-23T14:00", "2026-04-30T14:00"),
                byTitle.getValue("Jour fixe").map { local(it.begin) }.sorted(),
            )
            val moved = byTitle.getValue("Jour fixe (moved)").single()
            assertEquals("2026-04-10T10:00", local(moved.begin))
            assertEquals(90, ((moved.end - moved.begin) / 60_000).toInt())
            assertTrue(moved.key.endsWith(":" + us("2026-04-09T12:00:00Z"))) // keeps its key when moved

            val teams = byTitle.getValue("Teams call").single()
            assertEquals("2026-03-04T10:00", local(teams.begin))
            assertEquals(listOf("Projekt", "Dienstreise"), teams.categories)
            assertTrue(r.unsupported.isEmpty())
        } finally {
            open.close()
        }
    }

    @Test fun nothingWhenNoCalendarIsOn() {
        val p = profile()
        fill(p).close()
        assertTrue(Thunderbird.read(p, Thunderbird.calendars(p), emptyMap(), LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)).events.isEmpty())
    }
}
