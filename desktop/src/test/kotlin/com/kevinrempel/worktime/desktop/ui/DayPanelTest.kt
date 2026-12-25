package com.kevinrempel.worktime.desktop.ui

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performTextInput
import com.kevinrempel.worktime.desktop.tr
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.LocalTime

/**
 * The day panel on a past workday without entries: "Add entry" adds 08:00 + the day's target, and a
 * "What I did" point typed in is stored.
 */
class DayPanelTest {
    @get:Rule val compose = createComposeRule()

    @Before fun seed() = TestDesktop.reset()

    private val d = TestDesktop
    private val day = generateSequence(d.today.minusDays(1)) { it.minusDays(1) }
        .first { d.free(it) && it !in d.workDays && it !in d.vacationThisYear }

    @Test
    fun addEntryAndAPoint() {
        compose.show(Pane.WEEK, day)
        val target = runBlocking { d.repo.snapshotNow() }.targetMinutesFor(day)
        compose.clickKey("day_add_entry")
        compose.waitFor { runBlocking { d.repo.snapshotNow() }.sessionsOn(day).isNotEmpty() }
        val s = runBlocking { d.repo.snapshotNow() }
        val session = s.sessionsOn(day).single()
        val start = day.atTime(LocalTime.of(8, 0)).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(start, session.startTime)
        assertEquals(start + target * 60_000L, session.endTime)
        assertEquals(target * 60_000L, s.workedOn(day, System.currentTimeMillis()))

        compose.clickKey("notes_add_point")
        compose.waitFor { compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasSetTextAction() and isFocused()).performTextInput("Wrote the report")
        compose.waitFor { runBlocking { d.repo.exportBackup("") }.tasks.filter { it.date == day.toString() }.map { it.text } == listOf("Wrote the report") }
        compose.waitText(tr("what_i_did"))
    }
}
