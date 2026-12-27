package com.kevinrempel.worktime

import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.DayOff
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.GermanState
import com.kevinrempel.worktime.data.HoursChange
import com.kevinrempel.worktime.data.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.MonthDay

class VacationTest {
    private val base = AppSettings(
        dailyTargetMinutes = listOf(480, 480, 480, 480, 480, 0, 0),
        trackingStart = LocalDate.of(2025, 1, 1),
        startingBalanceMinutes = 0,
        csvGermanFormat = true,
        holidayState = null,
        vacationDaysPerYear = 30,
    )
    private val carry = base.copy(vacationCarryOver = true, vacationCarryExpiry = null)

    /** [n] workdays (Mon–Fri) from [from] on. */
    private fun workdays(from: LocalDate, n: Int): List<LocalDate> =
        generateSequence(from) { it.plusDays(1) }
            .filter { it.dayOfWeek != DayOfWeek.SATURDAY && it.dayOfWeek != DayOfWeek.SUNDAY }.take(n).toList()

    private fun snap(settings: AppSettings, vararg days: List<LocalDate>) =
        Snapshot(emptyList(), emptyList(), emptyList(), days.flatMap { it }.map { DayOff(it.toString(), DayType.VACATION) }, settings)

    private val jan25 = LocalDate.of(2025, 1, 6)
    private val jan26 = LocalDate.of(2026, 1, 5)
    private val jan27 = LocalDate.of(2027, 1, 4)

    @Test fun withoutCarryEveryYearStartsFresh() {
        val s = snap(base.copy(vacationCarriedIn = 5), workdays(jan25, 10), workdays(jan26, 4))
        val v = s.vacationYear(2026)
        assertEquals(0, v.carriedIn)
        assertEquals(4, v.booked)
        assertEquals(26, v.left)
    }

    @Test fun leftDaysChainOverYears() {
        val s = snap(carry.copy(vacationCarriedIn = 3), workdays(jan25, 10), workdays(jan26, 40))
        assertEquals(3, s.vacationYear(2025).carriedIn)
        assertEquals(23, s.vacationYear(2025).left)
        assertEquals(23, s.vacationYear(2026).carriedIn)
        assertEquals(13, s.vacationYear(2026).left)
        assertEquals(13, s.vacationYear(2027).carriedIn)
        assertEquals(43, s.vacationYear(2027).left)
    }

    @Test fun overdrawnDaysAreTakenOffNextYearAndNeverLapse() {
        val s = snap(carry.copy(vacationCarryExpiry = MonthDay.of(3, 31)), workdays(jan25, 35))
        val v = s.vacationYear(2026)
        assertEquals(-5, v.carriedIn)
        assertEquals(0, v.lapsing)
        assertNull(v.expiry)
        assertEquals(25, v.left)
    }

    @Test fun carriedDaysNotTakenByTheExpiryLapse() {
        // 20 of 30 days in 2025 → 10 carried into 2026. In 2026: 4 days in March, 6 in October.
        val s = snap(
            carry.copy(vacationCarryExpiry = AppSettings.DEFAULT_CARRY_EXPIRY),
            workdays(jan25, 20), workdays(LocalDate.of(2026, 3, 2), 4), workdays(LocalDate.of(2026, 10, 5), 6),
        )
        val v = s.vacationYear(2026)
        assertEquals(10, v.carriedIn)
        assertEquals(LocalDate.of(2026, 9, 30), v.expiry)
        assertEquals(6, v.lapsing)
        assertEquals(24, v.left)
        // Until 30 September the 6 carried days can still be booked; from 1 October they're gone.
        assertEquals(6, v.stillUsable(LocalDate.of(2026, 9, 30)))
        assertEquals(30, v.available(LocalDate.of(2026, 5, 1)))
        assertEquals(24, v.available(LocalDate.of(2026, 10, 1)))
        assertEquals(24, s.vacationYear(2027).carriedIn)
    }

    @Test fun carriedDaysDontCoverVacationAfterTheExpiry() {
        // 10 carried days, but all 35 days of 2026 are after 30 September: only the 30 of 2026 cover them.
        val s = snap(carry.copy(vacationCarryExpiry = AppSettings.DEFAULT_CARRY_EXPIRY), workdays(jan25, 20))
        val v = s.vacationYear(2026, workdays(LocalDate.of(2026, 10, 1), 35))
        assertEquals(5, v.over)
        assertEquals(10, v.available(LocalDate.of(2026, 5, 1))) // the carried days, until September
        assertEquals(0, v.available(LocalDate.of(2026, 10, 1)))
    }

    @Test fun daysBookedBeforeTheExpiryUseCarriedDaysFirst() {
        val s = snap(carry.copy(vacationCarryExpiry = AppSettings.DEFAULT_CARRY_EXPIRY), workdays(jan25, 25), workdays(jan26, 12))
        val v = s.vacationYear(2026)
        assertEquals(5, v.carriedIn)
        assertEquals(0, v.lapsing)
        assertEquals(23, v.left)
    }

    @Test fun bookingOverNewYearCountsForBothYearsAndTheCarry() {
        val s = snap(carry.copy(trackingStart = LocalDate.of(2026, 1, 1)), workdays(jan26, 28))
        assertEquals(2, s.vacationYear(2027).carriedIn)
        val booking = workdays(LocalDate.of(2026, 12, 28), 6) // 28–31 Dec 2026, 1 + 4 Jan 2027
        assertEquals(listOf(4, 2), listOf(2026, 2027).map { y -> booking.count { it.year == y } })
        assertEquals(-2, s.vacationYear(2026, booking).left)
        val next = s.vacationYear(2027, booking)
        assertEquals(-2, next.carriedIn)
        assertEquals(26, next.left)
    }

    @Test fun yearOfTheJobStartCountsFullMonthsRoundedUp() {
        fun days(start: String, year: Int = 2025) = snap(base.copy(jobStart = LocalDate.parse(start))).vacationAllowance(year)
        assertEquals(18, days("2025-06-01")) // 7 months = 17.5
        assertEquals(18, days("2025-06-02")) // Monday; the 1st was a Sunday
        assertEquals(15, days("2025-06-03")) // June isn't a full month
        // 2 January is the first working day where New Year's Day is a holiday.
        assertEquals(30, snap(base.copy(jobStart = LocalDate.of(2025, 1, 2), holidayState = GermanState.NI)).vacationAllowance(2025))
        assertEquals(30, days("2025-01-01"))
        assertEquals(3, days("2025-12-01")) // 2.5
        assertEquals(0, days("2025-12-15"))
        assertEquals(0, days("2025-06-01", 2024))
        assertEquals(30, days("2025-06-01", 2026))
        // Only what's left of the shorter year is carried over.
        val s = snap(carry.copy(trackingStart = LocalDate.of(2025, 6, 1), jobStart = LocalDate.of(2025, 6, 1)), workdays(LocalDate.of(2025, 8, 4), 10))
        assertEquals(8, s.vacationYear(2026).carriedIn)
    }

    @Test fun jobStartWithAChangeOfDaysInTheSameYear() {
        // 1 July to 30 September 30 days a year, then 24: 6 months of an average of 27.
        assertEquals(14, snapWith(base.copy(jobStart = LocalDate.of(2027, 7, 1)), change("2027-10-01", 24)).vacationAllowance(2027))
    }

    @Test fun nothingIsCarriedBeforeTrackingStarts() {
        val s = snap(carry.copy(trackingStart = LocalDate.of(2026, 3, 1), vacationCarriedIn = 5))
        assertEquals(0, s.vacationYear(2025).carriedIn)
        assertEquals(5, s.vacationYear(2026).carriedIn)
        assertEquals(35, s.vacationYear(2027).carriedIn)
    }

    @Test fun expirySettingIsStoredAsText() {
        assertEquals("--09-30", AppSettings.formatExpiry(AppSettings.DEFAULT_CARRY_EXPIRY))
        assertEquals("NONE", AppSettings.formatExpiry(null))
        assertEquals(MonthDay.of(3, 31), AppSettings.parseExpiry("--03-31"))
        assertNull(AppSettings.parseExpiry("NONE"))
        assertEquals(AppSettings.DEFAULT_CARRY_EXPIRY, AppSettings.parseExpiry(null))
        assertEquals(AppSettings.DEFAULT_CARRY_EXPIRY, AppSettings.parseExpiry("garbage"))
    }

    // ---- Vacation days per change of hours ----

    private val fiveDays = "480,480,480,480,480,0,0"
    private fun change(from: String, days: Int?) = HoursChange(validFrom = from, targets = fiveDays, vacationDays = days)
    private fun snapWith(settings: AppSettings, vararg changes: HoursChange, vacation: List<LocalDate> = emptyList()) =
        Snapshot(emptyList(), emptyList(), emptyList(), vacation.map { DayOff(it.toString(), DayType.VACATION) }, settings, hourChanges = changes.toList())

    @Test fun midYearChangeIsSharedByCalendarDays() {
        // 30 × 181/365 + 24 × 184/365 = 26.98 → 27
        val s = snapWith(base, change("2027-07-01", 24))
        assertEquals(30, s.vacationAllowance(2026))
        assertEquals(27, s.vacationAllowance(2027))
        assertEquals(24, s.vacationAllowance(2028))
        assertEquals(30, s.vacationDaysOn(LocalDate.of(2027, 6, 30)))
        assertEquals(24, s.vacationDaysOn(LocalDate.of(2027, 7, 1)))
    }

    @Test fun lessThanHalfADayIsDropped() {
        // 30 × 90/365 + 25 × 275/365 = 26.23 → 26
        assertEquals(26, snapWith(base, change("2027-04-01", 25)).vacationAllowance(2027))
    }

    @Test fun changeWithoutVacationDaysKeepsThePreviousOnes() {
        val s = snapWith(base.copy(vacationDaysPerYear = 28), change("2027-03-01", null), change("2027-09-01", null))
        assertEquals(28, s.vacationDaysOn(LocalDate.of(2027, 10, 1)))
        assertEquals(28, s.vacationAllowance(2027))
        // A later change that sets days, then one that doesn't: the set value carries on.
        val t = snapWith(base, change("2026-07-01", 24), change("2027-03-01", null))
        assertEquals(24, t.vacationDaysOn(LocalDate.of(2027, 5, 1)))
        assertEquals(24, t.vacationAllowance(2027))
    }

    @Test fun changeOnFirstOfJanuaryCountsForTheWholeYear() {
        assertEquals(24, snapWith(base, change("2027-01-01", 24)).vacationAllowance(2027))
    }

    @Test fun carryOverUsesTheSharedOutAllowance() {
        val st = carry.copy(trackingStart = LocalDate.of(2027, 1, 1))
        val s = snapWith(st, change("2027-07-01", 24), vacation = workdays(LocalDate.of(2027, 1, 4), 20))
        val v = s.vacationYear(2027)
        assertEquals(27, v.allowance)
        assertEquals(7, v.left)
        assertEquals(7, s.vacationYear(2028).carriedIn)
        assertEquals(31, s.vacationYear(2028).left)
    }
}
