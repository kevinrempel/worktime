package com.kevinrempel.worktime.desktop.calendar

import com.kevinrempel.worktime.calendar.RRule
import com.kevinrempel.worktime.calendar.Recurrence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class RecurrenceTest {
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun dates(rule: String, start: String, from: String, to: String, zone: ZoneId = berlin) =
        Recurrence.expand(RRule.parse(rule)!!, LocalDateTime.parse(start), zone, LocalDate.parse(from), LocalDate.parse(to))
            .map { it.atZone(zone).toLocalDateTime().toString() }

    @Test fun weeklyUntilAcrossSummerTime() {
        // As in the real calendar: Thursdays 14:00 Berlin until 25 Jun 2026 11:59:59Z; the wall clock stays at 14:00.
        val d = dates("RRULE:FREQ=WEEKLY;BYDAY=TH;UNTIL=20260625T115959Z", "2026-03-19T14:00", "2026-01-01", "2026-12-31")
        assertEquals("2026-03-19T14:00", d.first())
        assertEquals("2026-03-26T14:00", d[1])
        assertEquals("2026-04-02T14:00", d[2]) // after the change to summer time
        assertEquals("2026-06-18T14:00", d.last()) // 25 Jun 14:00 CEST = 12:00Z is after UNTIL
        assertEquals(14, d.size)
    }

    @Test fun everyOtherWeekOnTwoDays() {
        val d = dates("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,WE", "2026-01-05T09:00", "2026-01-01", "2026-01-31")
        assertEquals(listOf("2026-01-05T09:00", "2026-01-07T09:00", "2026-01-19T09:00", "2026-01-21T09:00"), d)
    }

    @Test fun monthlyRules() {
        assertEquals(
            listOf("2026-01-31T10:00", "2026-03-31T10:00", "2026-05-31T10:00"), // months without a 31st are skipped
            dates("FREQ=MONTHLY", "2026-01-31T10:00", "2026-01-01", "2026-06-30"),
        )
        assertEquals(
            listOf("2026-01-13T10:00", "2026-02-10T10:00", "2026-03-10T10:00"),
            dates("FREQ=MONTHLY;BYDAY=2TU;COUNT=3", "2026-01-13T10:00", "2026-01-01", "2026-12-31"),
        )
        assertEquals(
            listOf("2026-01-30T10:00", "2026-02-27T10:00"),
            dates("FREQ=MONTHLY;BYDAY=-1FR", "2026-01-30T10:00", "2026-01-01", "2026-03-15"),
        )
        assertEquals(listOf("2026-02-28T08:00"), dates("FREQ=MONTHLY;BYMONTHDAY=-1", "2026-01-31T08:00", "2026-02-01", "2026-02-28"))
    }

    @Test fun yearlyDailyCountAndWindow() {
        assertEquals(listOf("2027-12-24T00:00", "2028-12-24T00:00"), dates("FREQ=YEARLY", "2026-12-24T00:00", "2027-01-01", "2028-12-31", ZoneOffset.UTC))
        // COUNT counts from the start, also before the window.
        assertEquals(listOf("2026-01-04T08:00", "2026-01-05T08:00"), dates("FREQ=DAILY;COUNT=5", "2026-01-01T08:00", "2026-01-04", "2026-01-31"))
        assertEquals(
            listOf("2026-01-01T08:00", "2026-01-02T08:00", "2026-01-05T08:00"),
            dates("FREQ=DAILY;BYDAY=MO,TU,WE,TH,FR", "2026-01-01T08:00", "2026-01-01", "2026-01-05"),
        )
    }

    @Test fun leftOutDates() {
        val rule = RRule.parse("FREQ=WEEKLY;BYDAY=TH")!!
        val start = LocalDateTime.parse("2026-03-19T14:00")
        val (_, ex) = RRule.parseDateOrTime("20260402T140000", berlin)
        val d = Recurrence.expand(rule, start, berlin, LocalDate.parse("2026-03-19"), LocalDate.parse("2026-04-09"), setOf(ex!!), setOf(LocalDate.parse("2026-03-26")))
        assertEquals(listOf("2026-03-19T14:00", "2026-04-09T14:00"), d.map { it.atZone(berlin).toLocalDateTime().toString() })
    }

    @Test fun unknownRulesAreRefused() {
        assertNull(RRule.parse("FREQ=MONTHLY;BYDAY=MO,TU;BYSETPOS=-1"))
        assertNull(RRule.parse("FREQ=HOURLY"))
        assertNull(RRule.parse("FREQ=WEEKLY;WKST=SU;INTERVAL=2"))
    }
}
