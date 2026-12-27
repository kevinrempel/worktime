package com.kevinrempel.worktime

import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.BreakEntry
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.DayOff
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.data.TimeCalc
import com.kevinrempel.worktime.data.WorkSession
import com.kevinrempel.worktime.export.CsvExport
import com.kevinrempel.worktime.export.ExportKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

class TimeCalcTest {
    private val mon = LocalDate.of(2026, 11, 2) // a Monday
    private fun at(d: LocalDate, h: Int, m: Int = 0) = TimeCalc.millisOf(d, LocalTime.of(h, m))
    private val min = 60_000L
    private val settings = AppSettings(listOf(360, 360, 360, 360, 360, 0, 0), mon, 0, true)

    @Test fun breakIsSubtracted() {
        val s = WorkSession(id = 1, startTime = at(mon, 8), endTime = at(mon, 15))
        val b = BreakEntry(sessionId = 1, startTime = at(mon, 12), endTime = at(mon, 12, 30))
        assertEquals(390 * min, TimeCalc.workedMillis(s, listOf(b), 0))
    }

    @Test fun breakOutsideSessionOnlyCountsOverlap() {
        val s = WorkSession(id = 1, startTime = at(mon, 8), endTime = at(mon, 12))
        val b = BreakEntry(sessionId = 1, startTime = at(mon, 11, 45), endTime = at(mon, 12, 30))
        assertEquals((240 - 15) * min, TimeCalc.workedMillis(s, listOf(b), 0))
    }

    @Test fun nightShiftEndRollsToNextDay() {
        val start = at(mon, 22)
        val end = TimeCalc.millisOnOrAfter(mon, LocalTime.of(1, 30), start)
        assertEquals(210 * min, end - start)
    }

    @Test fun balanceCountsTargetsAndDaysOff() {
        // Mon 7 h worked (+1), Tue nothing (-6), Wed vacation (0), Thu 6 h (0), Fri sick (0), weekend 0.
        val sessions = listOf(
            WorkSession(1, at(mon, 8), at(mon, 15)),
            WorkSession(2, at(mon.plusDays(3), 9), at(mon.plusDays(3), 15)),
        )
        val off = listOf(DayOff(mon.plusDays(2).toString(), DayType.VACATION), DayOff(mon.plusDays(4).toString(), DayType.SICK))
        val snap = Snapshot(emptyList(), sessions, emptyList(), off, settings.copy(startingBalanceMinutes = 30))
        assertEquals((30 + 60 - 360) * min, snap.balanceUntil(mon.plusDays(6), 0))
        assertEquals(0L, snap.targetOn(mon.plusDays(2)))
    }

    @Test fun openSessionAndBreakAreDetected() {
        val s = WorkSession(1, at(mon, 8), null)
        val b = BreakEntry(sessionId = 1, startTime = at(mon, 10), endTime = null)
        val snap = Snapshot(emptyList(), listOf(s), listOf(b), emptyList(), settings)
        assertEquals(s, snap.openSession)
        assertEquals(b, snap.openBreak)
        // At 11:00: 3 h since sign-in, 1 h of it on break.
        assertEquals(120 * min, snap.workedOn(mon, at(mon, 11)))
    }

    @Test fun parseDurationFormats() {
        assertEquals(360, parseDuration("6"))
        assertEquals(390, parseDuration("6:30"))
        assertEquals(390, parseDuration("6,5"))
        assertEquals(-75, parseDuration("-1:15"))
        assertEquals(-75, parseDuration(fmtSigned(-75 * min)))
        assertNull(parseDuration("6:75"))
        assertNull(parseDuration("abc"))
    }

    @Test fun csvGermanFormat() {
        val sessions = listOf(WorkSession(1, at(mon, 8), at(mon, 14, 30)))
        val tasks = listOf(DayTask(1, mon.toString(), 0, "Lab; cooldown"), DayTask(2, mon.toString(), 1, "Wineland review", minutes = 90))
        val snap = Snapshot(emptyList(), sessions, emptyList(), emptyList(), settings, tasks = tasks)
        val csv = CsvExport.build(snap, YearMonth.of(2026, 11), ExportKind.DAILY, 0).lines()
        assertTrue(csv[0], csv[0].contains(";Office [h];Home office [h];Lab [h];Target [h];Difference [h];What I did"))
        val monRow = csv.first { it.startsWith("2026-11-02") }
        assertTrue(monRow, monRow.contains(";Office;08:00;14:30;0;6:30;6,50;6,50;0,00;0,00;6,00;0,50;\"Lab; cooldown | Wineland review (1:30)\""))
    }

    @Test fun jumpOffersOnlyPeriodsWithEntries() {
        val sessions = listOf(WorkSession(1, at(mon, 8), at(mon, 14))) // 2 Nov 2026, week 45
        val off = listOf(com.kevinrempel.worktime.data.DayOff("2027-01-01", com.kevinrempel.worktime.data.DayType.VACATION)) // week 53 of 2026
        val tasks = listOf(DayTask(1, "2025-06-10", 0, "Lab"))
        val snap = Snapshot(emptyList(), sessions, emptyList(), off, settings, tasks = tasks)
        val today = java.time.LocalDate.of(2026, 12, 27) // week 52
        assertEquals(mapOf(2025 to listOf(6), 2026 to listOf(11, 12), 2027 to listOf(1)), snap.monthsWithEntries(today))
        assertEquals(mapOf(2025 to listOf(24), 2026 to listOf(45, 52, 53)), snap.weeksWithEntries(today))
        val empty = Snapshot(emptyList(), emptyList(), emptyList(), emptyList(), settings)
        assertEquals(mapOf(2026 to listOf(12)), empty.monthsWithEntries(today))
    }
}
