package com.kevinrempel.worktime.desktop

import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.data.TimeCalc
import com.kevinrempel.worktime.data.WorkSession
import com.kevinrempel.worktime.desktop.data.FileSettings
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class StatisticsTest {
    private val d1 = LocalDate.of(2026, 3, 2)
    private val d2 = d1.plusDays(1)

    private fun session(id: Long, d: LocalDate, from: Int, to: Int, place: Long) =
        WorkSession(id = id, startTime = TimeCalc.millisOf(d, LocalTime.of(from, 0)), endTime = TimeCalc.millisOf(d, LocalTime.of(to, 0)), placeId = place)

    private fun task(d: LocalDate, pos: Int, text: String, minutes: Int?, act: Long = Activity.WORK) =
        DayTask(date = d.toString(), position = pos, text = text, minutes = minutes, activityId = act)

    private val snap = Snapshot(
        emptyList(),
        listOf(session(1, d1, 8, 12, Place.OFFICE), session(2, d1, 13, 16, Place.HOME), session(3, d2, 9, 11, Place.OFFICE)),
        emptyList(), emptyList(), FileSettings.DEFAULTS,
        tasks = listOf(
            task(d1, 0, "Measurement script", 120), task(d1, 1, "Group meeting", 60, Activity.MEETING), task(d1, 2, "Emails", null),
            task(d2, 0, " measurement Script ", 90), task(d2, 1, "Emails", null),
        ),
    )

    @Test fun tasksAddUpByText() {
        val t = snap.byTask(listOf(d1, d2))
        assertEquals(listOf("Measurement script", "Group meeting", "Emails"), t.map { it.text })
        assertEquals(210 * 60_000L, t[0].millis)
        assertEquals(2, t[0].days)
        assertEquals(d2, t[0].last)
        assertEquals(0L, t[2].millis) // points without time count as days only
        assertEquals(2, t[2].days)
        assertEquals(Activity.MEETING, t[1].activityId)
    }

    @Test fun unassignedTimeAndDaysPerPlace() {
        // d1: 7 h worked, 3 h in points → 4 h; d2: 2 h worked, 1:30 in points → 0:30.
        assertEquals((4 * 60 + 30) * 60_000L, snap.unassigned(listOf(d1, d2), 0))
        assertEquals(mapOf(Place.OFFICE to 2, Place.HOME to 1), snap.placeDays(listOf(d1, d2), 0))
    }
}
