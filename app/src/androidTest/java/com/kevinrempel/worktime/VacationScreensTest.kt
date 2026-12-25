package com.kevinrempel.worktime

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Vacation carry-over, vacation days per hours change and company days off, set through the
 * screens; the Year tab must show the numbers. With the test data: 30 days a year, 25 taken last
 * year (5 carried), 10 this year.
 */
@RunWith(AndroidJUnit4::class)
class VacationScreensTest {
    @get:Rule val compose = createEmptyComposeRule()
    @get:Rule val permission = notificationPermission()

    @Before
    fun seed() = TestData.reset()

    private fun yearShows(allowance: Int, left: Int) {
        compose.tab(R.string.tab_year)
        compose.waitText(str(R.string.year_vacation_line, TestData.booked, left))
        compose.waitText(" " + str(R.string.year_of_n, allowance)) // the tile writes " of 30"
    }

    private val settings get() = TestData.repo.settings.state.value

    @Test
    fun carryOver_vacationDaysPerHoursChange_companyDay() {
        ActivityScenario.launch(MainActivity::class.java).use {
            yearShows(allowance = 30, left = 20)

            compose.settingsPage(R.string.set_days_off_page)
            compose.click(R.string.set_carry_over)
            compose.waitFor { settings.vacationCarryOver }
            compose.back()
            yearShows(allowance = 35, left = 25)

            // 30 -> 20 days on the hours period that applies today (from 1 January).
            compose.settingsPage(R.string.set_days_off_page)
            compose.click(R.string.set_vacation_days)
            repeat(10) { compose.onAllNodesWithContentDescription("−")[0].performClick() }
            compose.click(R.string.done)
            compose.waitFor { runBlocking { TestData.repo.exportBackup("").hourChanges.single().vacationDays } == 20 }
            compose.back()
            yearShows(allowance = 25, left = 15)

            compose.settingsPage(R.string.set_days_off_page)
            compose.click(R.string.set_company_days)
            compose.click(R.string.set_company_add)
            compose.click(R.string.done) // the dialog starts on 24 December
            compose.waitFor { runBlocking { TestData.repo.exportBackup("").companyDays }.isNotEmpty() }
            assertTrue(settings.companyDaysOff)
            assertEquals(listOf("12-24"), runBlocking { TestData.repo.exportBackup("").companyDays.map { it.monthDay } })
            compose.back()
            compose.tab(R.string.tab_year)
            compose.waitText(str(R.string.year_company_days))
        }
    }
}
