package com.kevinrempel.worktime.desktop.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import com.kevinrempel.worktime.desktop.tr
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Vacation carry-over, vacation days on the current hours period and company days off, set in the
 * Days off view; the Year view must show the numbers. Test data: 30 days a year, 25 taken last year
 * (5 carried), 10 this year. The phone's VacationScreensTest does the same.
 */
class VacationPaneTest {
    @get:Rule val compose = createComposeRule()

    @Before fun seed() = TestDesktop.reset()

    private val d = TestDesktop

    private fun yearShows(allowance: Int, left: Int) {
        compose.open(Pane.YEAR)
        compose.waitText(tr("year_vacation_line", d.booked, left))
        compose.waitText(" " + tr("year_of_n", allowance)) // the tile writes " of 30"
    }

    private fun vacationDays() = runBlocking { d.repo.exportBackup("").hourChanges.single().vacationDays }

    @Test
    fun carryOver_vacationDaysPerHoursChange_companyDay() {
        compose.show(Pane.YEAR)
        yearShows(allowance = 30, left = 20)

        compose.open(Pane.DAYS_OFF)
        compose.clickKey("set_carry_over")
        compose.waitFor { d.settings.vacationCarryOver }
        yearShows(allowance = 35, left = 25)

        // 30 -> 20 days on the hours period that applies today (from 1 January); each step waits for the last.
        compose.open(Pane.DAYS_OFF)
        for (n in 29 downTo 20) {
            compose.onAllNodesWithContentDescription("−")[0].performClick()
            compose.waitFor { vacationDays() == n }
        }
        yearShows(allowance = 25, left = 15)

        compose.open(Pane.DAYS_OFF)
        compose.clickKey("set_company_days")
        compose.waitFor { d.settings.companyDaysOff }
        compose.clickKey("set_company_add")
        compose.clickKey("done", inDialog = true) // the dialog starts on 24 December
        compose.waitFor { runBlocking { d.repo.exportBackup("").companyDays }.isNotEmpty() }
        assertEquals(listOf("12-24"), runBlocking { d.repo.exportBackup("").companyDays.map { it.monthDay } })
        compose.open(Pane.YEAR)
        compose.waitText(tr("year_company_days"))
    }
}
