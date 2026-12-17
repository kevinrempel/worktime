package com.kevinrempel.worktime

import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Holidays
import com.kevinrempel.worktime.data.NfcTag
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.ScanResult
import com.kevinrempel.worktime.data.TimeCalc
import com.kevinrempel.worktime.data.WorkRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class RepositoryTest {
    private val day = LocalDate.of(2026, 11, 10) // a Tuesday
    private var clock = 0L
    private fun at(h: Int, m: Int = 0) { clock = TimeCalc.millisOf(day, LocalTime.of(h, m)) }
    private val min = 60_000L
    private lateinit var dao: FakeDao
    private lateinit var settings: FakeSettings
    private lateinit var repo: WorkRepository

    @Before fun setUp() {
        dao = FakeDao()
        settings = FakeSettings(AppSettings(listOf(360, 360, 360, 360, 360, 0, 0), day, 0, true))
        repo = WorkRepository(dao, settings, clock = { clock })
        runBlocking {
            dao.upsertTag(NfcTag("HOME", "Home office", 0, Place.HOME))
            dao.upsertTag(NfcTag("OFFICE", "Office", 0, Place.OFFICE))
            dao.upsertTag(NfcTag("LAB", "Lab", 0, Place.LAB))
        }
    }

    private fun sessions() = dao.sessionsF.value.sortedBy { it.startTime }
    private fun t(ms: Long) = TimeCalc.timeOf(ms).toString()

    @Test fun sameTagSignsOut() = runBlocking {
        at(8); assertEquals(ScanResult.SignedIn(Place.HOME), repo.handleScan("HOME"))
        at(14); val r = repo.handleScan("HOME")
        assertTrue(r is ScanResult.SignedOut)
        assertEquals(360 * min, (r as ScanResult.SignedOut).workedToday)
        assertNull(dao.openSession())
    }

    @Test fun otherTagSwitchesWithoutBreak() = runBlocking {
        at(8); repo.handleScan("HOME")
        at(10); val r = repo.handleScan("OFFICE") as ScanResult.Switched
        assertEquals(Place.HOME, r.from); assertEquals(Place.OFFICE, r.to); assertEquals(0L, r.travel)
        val s = sessions()
        assertEquals(2, s.size)
        assertEquals("10:00", t(s[0].endTime!!)); assertEquals(Place.OFFICE, s[1].place); assertNull(s[1].endTime)
    }

    @Test fun officeToLabAndBackSwitches() = runBlocking {
        at(8); repo.handleScan("OFFICE")
        at(10); val r = repo.handleScan("LAB") as ScanResult.Switched
        assertEquals(Place.OFFICE, r.from); assertEquals(Place.LAB, r.to)
        at(12); assertEquals(Place.OFFICE, (repo.handleScan("OFFICE") as ScanResult.Switched).to)
        at(14); assertTrue(repo.handleScan("OFFICE") is ScanResult.SignedOut)
        assertEquals(listOf(Place.OFFICE, Place.LAB, Place.OFFICE), sessions().map { it.place })
    }

    /** Your morning: home office, break to travel, scan at the office, then lunch (option A). */
    @Test fun breakBeforeSwitchBecomesTravel() = runBlocking {
        at(7, 55); repo.handleScan("HOME")
        at(11, 30); repo.startBreak()
        at(12, 10); val r = repo.handleScan("OFFICE") as ScanResult.Switched
        assertEquals(40 * min, r.travel)
        at(12, 10); repo.startBreak()
        at(12, 45); repo.endBreak()
        at(15, 0)
        val s = sessions()
        assertEquals("11:30", t(s[0].endTime!!))           // home office ends when the break started
        assertTrue(dao.breaksF.value.none { it.sessionId == s[0].id }) // travel is not a break
        val snap = repo.snapshotNow()
        assertEquals(35 * min, snap.breakOn(day, clock))    // only the lunch break
        // 07:55-11:30 = 3:35 at home, 12:10-15:00 minus 0:35 lunch = 2:15 at the office
        assertEquals(215 * min, snap.byPlace(listOf(day), clock).getValue(Place.HOME))
        assertEquals(135 * min, snap.byPlace(listOf(day), clock).getValue(Place.OFFICE))
    }

    @Test fun signOutDuringBreakEndsAtBreakStart() = runBlocking {
        at(8); repo.handleScan("OFFICE")
        at(16); repo.startBreak()
        at(16, 40); val r = repo.handleScan("OFFICE") as ScanResult.SignedOut
        assertEquals("16:00", t(r.at))
        assertEquals(480 * min, r.workedToday)
    }

    @Test fun quickDoubleScanIsIgnored() = runBlocking {
        at(8); repo.handleScan("OFFICE")
        clock += 3_000
        assertEquals(ScanResult.TooSoon, repo.handleScan("OFFICE"))
        assertTrue(dao.openSession() != null)
    }

    @Test fun buttonSignInSwitchesToo() = runBlocking {
        at(8); repo.signInAt(Place.OFFICE)
        at(9); assertTrue(repo.signInAt(Place.HOME) is ScanResult.Switched)
        at(10); assertTrue(repo.signOut() is ScanResult.SignedOut)
    }

    @Test fun unknownTag() = runBlocking {
        assertEquals(ScanResult.Unknown("X"), repo.handleScan("X"))
    }

    @Test fun holidaysAndWorkOverride() = runBlocking {
        val xmas = LocalDate.of(2026, 12, 25)
        val snap = repo.snapshotNow()
        assertEquals(DayType.HOLIDAY, snap.dayType(xmas))
        assertEquals(0L, snap.targetOn(xmas))
        repo.setDayType(xmas, DayType.WORK)            // worked on Christmas
        assertEquals(DayType.WORK, repo.snapshotNow().dayType(xmas))
        assertEquals(360 * min, repo.snapshotNow().targetOn(xmas))
        repo.setDayType(xmas, DayType.HOLIDAY)         // back to automatic: no row stored
        assertTrue(dao.daysOffF.value.isEmpty())
    }

    @Test fun lowerSaxonyDates() {
        val h = Holidays.lowerSaxony(2026)
        assertEquals(10, h.size)
        assertEquals("Good Friday", h[LocalDate.of(2026, 4, 3)])
        assertEquals("Easter Monday", h[LocalDate.of(2026, 4, 6)])
        assertEquals("Ascension Day", h[LocalDate.of(2026, 5, 14)])
        assertEquals("Whit Monday", h[LocalDate.of(2026, 5, 25)])
        assertEquals("Reformation Day", h[LocalDate.of(2026, 10, 31)])
        assertEquals(LocalDate.of(2027, 3, 28), Holidays.easter(2027))
        assertEquals(LocalDate.of(2025, 4, 20), Holidays.easter(2025))
    }
}
