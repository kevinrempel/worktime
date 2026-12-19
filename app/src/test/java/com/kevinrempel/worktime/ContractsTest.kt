package com.kevinrempel.worktime

import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.Contract
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.TimeCalc
import com.kevinrempel.worktime.data.WorkRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

class ContractsTest {
    private val min = 60_000L
    private val h = 60 * min
    private lateinit var dao: FakeDao
    private lateinit var settings: FakeSettings
    private lateinit var repo: WorkRepository
    private var clock = 0L

    private val fullTime = Contract.joinTargets(listOf(480, 480, 480, 480, 480, 0, 0)) // 40 h, 5 days
    private val partTime = Contract.joinTargets(listOf(470, 470, 470, 0, 470, 0, 0)) // 31:20 h, 4 days

    @Before fun setUp() {
        dao = FakeDao()
        settings = FakeSettings(AppSettings(listOf(360, 360, 360, 360, 360, 0, 0), LocalDate.of(2026, 1, 1), 0, true, holidaysEnabled = true))
        repo = WorkRepository(dao, settings, clock = { clock })
    }

    private fun d(m: Int, day: Int, y: Int = 2026) = LocalDate.of(y, m, day)

    @Test fun firstContractComesFromTheOldTargetsOnce() = runBlocking {
        repo.addSession(d(1, 1, 2025).plusDays(5), LocalTime.of(8, 0), LocalTime.of(9, 0), Place.OFFICE) // an older entry
        repo.ensureContract()
        repo.ensureContract()
        val c = dao.contractsF.value.single()
        assertEquals("2025-01-06", c.validFrom) // starts with the first entry
        assertNull(c.validUntil)
        assertEquals(listOf(360, 360, 360, 360, 360, 0, 0), c.dailyTargetMinutes)
    }

    @Test fun eachDayUsesItsOwnContract() = runBlocking {
        repo.saveContract(Contract(validFrom = "2026-01-01", validUntil = "2026-08-31", targets = fullTime, vacationDays = 30.0))
        repo.saveContract(Contract(validFrom = "2026-09-01", targets = partTime, vacationDays = 24.0))
        val s = repo.snapshotNow()
        assertEquals(8 * h, s.targetOn(d(8, 27)))            // Thursday, full time
        assertEquals(0L, s.targetOn(d(9, 3)))                // Thursday, part time: free
        assertEquals(470 * min, s.targetOn(d(9, 4)))         // Friday, part time
        assertEquals(0L, s.targetOn(d(12, 31, 2025)))        // before any contract
        assertEquals(DayType.WORK, s.dayType(d(9, 3)))
    }

    @Test fun overlappingContractsAreFound() = runBlocking {
        repo.saveContract(Contract(validFrom = "2026-01-01", targets = fullTime))
        val running = dao.contractsF.value.single()
        val next = Contract(validFrom = "2026-09-01", targets = partTime)
        assertEquals(running, repo.overlappingContract(next))
        assertNull(repo.overlappingContract(next, ignore = running.id))
        repo.saveContract(running.copy(validUntil = "2026-08-31"))
        assertNull(repo.overlappingContract(next))
    }

    @Test fun companyDaysAreFreeEveryYearWithoutUsingVacation() = runBlocking {
        repo.saveContract(Contract(validFrom = "2026-01-01", targets = fullTime, vacationDays = 30.0))
        repo.addCompanyDay("12-24")
        repo.addCompanyDay("12-31")
        val s = repo.snapshotNow()
        assertEquals(DayType.COMPANY, s.dayType(d(12, 24)))       // Thursday
        assertEquals(0L, s.targetOn(d(12, 24)))
        assertEquals(DayType.COMPANY, s.dayType(d(12, 24, 2027)))  // Friday next year
        assertEquals(DayType.WORK, s.dayType(d(12, 24, 2028)))     // a Sunday: just weekend
        assertEquals(DayType.HOLIDAY, s.dayType(d(12, 25)))        // holidays win
        // Marking it as vacation by hand doesn't use a vacation day either.
        repo.setDayType(d(12, 24), DayType.VACATION)
        assertFalse(repo.snapshotNow().usesVacation(d(12, 24)))
        // Choosing Company again goes back to the automatic setting (nothing stored).
        repo.setDayType(d(12, 24), DayType.COMPANY)
        assertTrue(dao.daysOffF.value.isEmpty())
    }

    @Test fun vacationAllowanceIsSharedOutAndLeftoverCarriesOver() = runBlocking {
        settings.update { it.copy(vacationCarryOverDays = 2.0) }
        repo.saveContract(Contract(validFrom = "2026-01-01", validUntil = "2026-06-30", targets = fullTime, vacationDays = 30.0))
        repo.saveContract(Contract(validFrom = "2026-07-01", targets = partTime, vacationDays = 24.0))
        val today = d(8, 1)
        // Mon 3 Aug to Fri 7 Aug: Thursday is free in the part-time contract, so 4 days count.
        for (day in 3..7) repo.setDayType(d(8, day), DayType.VACATION)
        // Two days taken earlier in the full-time contract.
        repo.setDayType(d(3, 2), DayType.VACATION)
        repo.setDayType(d(3, 3), DayType.VACATION)
        repo.setDayType(d(3, 7), DayType.VACATION) // a Saturday: doesn't count
        val s = repo.snapshotNow()
        val v = s.vacationYear(2026, today)
        // 30 × 181/365 + 24 × 184/365 = 14.88 + 12.10 = 26.98 → 27
        assertEquals(27.0, v.allowance, 0.0)
        assertEquals(2.0, v.carriedOver, 0.0)
        assertEquals(2, v.taken)
        assertEquals(4, v.planned)
        assertEquals(23.0, v.remaining, 0.0)
        // 2027: full part-time year plus what was left.
        val next = s.vacationYear(2027, today)
        assertEquals(24.0, next.allowance, 0.0)
        assertEquals(23.0, next.carriedOver, 0.0)
    }

    @Test fun monthSummaryCountsDays() = runBlocking {
        repo.saveContract(Contract(validFrom = "2026-01-01", targets = fullTime))
        repo.setDayType(d(4, 7), DayType.VACATION)
        repo.setDayType(d(4, 8), DayType.SICK)
        repo.addSession(d(4, 1), LocalTime.of(8, 0), LocalTime.of(17, 0), Place.OFFICE)
        val m = repo.snapshotNow().monthSummary(YearMonth.of(2026, 4), d(4, 30), 0)
        // April 2026: 22 weekdays, Good Friday 3rd and Easter Monday 6th are holidays.
        assertEquals(2, m.daysOff)
        assertEquals(1, m.vacation)
        assertEquals(1, m.sick)
        assertEquals(18, m.workdays)
        assertEquals(18 * 8 * h, m.target)
        assertEquals(9 * h, m.worked)
        assertEquals(9 * h - 18 * 8 * h, m.difference)
    }

    @Test fun statisticsByActivityAndTask() = runBlocking {
        repo.saveContract(Contract(validFrom = "2026-01-01", targets = fullTime))
        val mon = d(11, 9)
        val tue = d(11, 10)
        repo.addSession(mon, LocalTime.of(8, 0), LocalTime.of(16, 0), Place.OFFICE)
        repo.addSession(tue, LocalTime.of(8, 0), LocalTime.of(12, 0), Place.HOME)
        fun t(text: String, m: Int?, a: Long) = DayTask(date = "", position = 0, text = text, minutes = m, activityId = a)
        repo.setTasks(mon, listOf(t("Sprint review", 60, Activity.MEETING), t("Train to Hamburg", 180, Activity.TRAVEL), t("Coding", 240, Activity.WORK)))
        repo.setTasks(tue, listOf(t("coding", 120, Activity.WORK), t("Email", null, Activity.WORK)))
        val s = repo.snapshotNow()
        val days = listOf(mon, tue)
        val byA = s.byActivity(days).mapKeys { it.key.id }
        assertEquals(6 * h, byA[Activity.WORK])
        assertEquals(1 * h, byA[Activity.MEETING])
        assertEquals(3 * h, byA[Activity.TRAVEL])
        val tasks = s.byTask(days)
        assertEquals("Coding", tasks.first().text)     // same text in any case adds up
        assertEquals(6 * h, tasks.first().millis)
        assertEquals(2, tasks.first().days)
        assertEquals(2 * h, s.unassigned(days, 0))      // Tuesday: 4 h worked, 2 h given to points
        // Business travel counts as working time like any other.
        assertEquals(8 * h, s.workedOn(mon, 0))
    }
}
