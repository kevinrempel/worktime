package com.kevinrempel.worktime

import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.CompanyDay
import com.kevinrempel.worktime.data.DayOff
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.GermanState
import com.kevinrempel.worktime.data.NextDayOff
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.data.WorkRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.MonthDay

class CompanyDaysTest {
    private val settings = AppSettings(
        dailyTargetMinutes = listOf(480, 480, 480, 480, 480, 0, 0),
        trackingStart = LocalDate.of(2026, 1, 1),
        startingBalanceMinutes = 0,
        csvGermanFormat = true,
        holidayState = GermanState.NI,
        companyDaysOff = true,
    )
    private val xmasEve = CompanyDay("12-24")
    private val newYearsEve = CompanyDay("12-31")
    private val eve26 = LocalDate.of(2026, 12, 24) // a Thursday

    private fun snap(st: AppSettings = settings, days: List<CompanyDay> = listOf(xmasEve, newYearsEve), off: List<DayOff> = emptyList()) =
        Snapshot(emptyList(), emptyList(), emptyList(), off, st, companyDays = days)

    @Test fun recurringDayOnAWorkdayIsOffWithoutUsingVacation() {
        assertEquals(DayOfWeek.THURSDAY, eve26.dayOfWeek)
        val s = snap()
        assertEquals(DayType.COMPANY, s.dayType(eve26))
        assertEquals(0L, s.targetOn(eve26))
        assertEquals(s.balanceUntil(eve26.minusDays(1), 0), s.balanceUntil(eve26, 0))
        assertEquals(0, s.vacationYear(2026).booked)
        assertEquals(2, s.companyDaysIn(2026))
    }

    @Test fun weekendsAndTheSwitchOff() {
        assertEquals(DayOfWeek.SUNDAY, LocalDate.of(2028, 12, 24).dayOfWeek)
        assertEquals(DayType.WORK, snap().dayType(LocalDate.of(2028, 12, 24)))
        assertEquals(0, snap().companyDaysIn(2028)) // 24 and 31 Dec 2028 are Sundays
        val off = snap(settings.copy(companyDaysOff = false))
        assertEquals(DayType.WORK, off.dayType(eve26))
        assertEquals(480L * 60_000, off.targetOn(eve26))
    }

    @Test fun publicHolidayWins() {
        val s = snap(days = listOf(CompanyDay("12-25")))
        assertEquals(DayType.HOLIDAY, s.dayType(LocalDate.of(2026, 12, 25)))
        assertEquals(0, s.companyDaysIn(2026))
    }

    @Test fun singleDaysChosenByHand() {
        val bridge = LocalDate.of(2026, 5, 15) // Friday after Ascension
        val s = snap(off = listOf(DayOff(bridge.toString(), DayType.COMPANY)))
        assertEquals(DayType.COMPANY, s.dayType(bridge))
        assertEquals(0L, s.targetOn(bridge))
        assertEquals(3, s.companyDaysIn(2026))
        assertEquals(0, s.vacationYear(2026).booked)
        // The day stays a company day even with the switch off: it was chosen by hand.
        assertEquals(DayType.COMPANY, snap(settings.copy(companyDaysOff = false), off = listOf(DayOff(bridge.toString(), DayType.COMPANY))).dayType(bridge))
    }

    @Test fun bookingSkipsCompanyDays() {
        val days = snap().bookableDays(LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 31))
        // 24 and 31 company, 25 and 26 holidays, 26/27 weekend.
        assertEquals(listOf(21, 22, 23, 28, 29, 30), days.map { it.dayOfMonth })
    }

    @Test fun nextDayOffFindsCompanyDays() {
        val dec1 = LocalDate.of(2026, 12, 1)
        assertEquals(NextDayOff.Booked(eve26, eve26, DayType.COMPANY), snap().nextDayOff(dec1))
        val vac = LocalDate.of(2026, 12, 10)
        val booked = snap(off = listOf(DayOff(vac.toString(), DayType.VACATION))).nextDayOff(dec1)
        assertEquals(NextDayOff.Booked(vac, vac, DayType.VACATION), booked)
    }

    @Test fun choosingWorkOverridesAndAutomaticTypeStoresNothing() = runBlocking {
        val dao = FakeDao()
        val repo = WorkRepository(dao, FakeSettings(settings))
        repo.addCompanyDay(MonthDay.of(12, 24))
        assertEquals(listOf(xmasEve), dao.companyF.value)
        assertEquals(DayType.COMPANY, repo.snapshotNow().dayType(eve26))
        repo.setDayType(eve26, DayType.WORK) // the boss wants you in
        assertEquals(DayType.WORK, repo.snapshotNow().dayType(eve26))
        assertEquals(listOf(DayOff(eve26.toString(), DayType.WORK)), dao.daysOffF.value)
        repo.setDayType(eve26, DayType.COMPANY) // back to automatic: no row stored
        assertTrue(dao.daysOffF.value.isEmpty())
        repo.deleteCompanyDay(MonthDay.of(12, 24))
        assertTrue(dao.companyF.value.isEmpty())
    }

    @Test fun monthDayText() {
        assertEquals("02-29", CompanyDay.of(MonthDay.of(2, 29)).monthDay)
        assertEquals(MonthDay.of(12, 4), CompanyDay("12-04").day)
    }
}
