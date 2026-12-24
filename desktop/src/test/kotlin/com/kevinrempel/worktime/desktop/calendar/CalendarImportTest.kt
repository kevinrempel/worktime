package com.kevinrempel.worktime.desktop.calendar

import com.kevinrempel.worktime.calendar.CalendarEvent
import com.kevinrempel.worktime.calendar.CalendarImport
import com.kevinrempel.worktime.calendar.CalendarRole
import com.kevinrempel.worktime.calendar.ImportState
import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.BackupData
import com.kevinrempel.worktime.data.DayOff
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.data.TimeCalc
import com.kevinrempel.worktime.data.WorkSession
import com.kevinrempel.worktime.desktop.data.FileSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

class CalendarImportTest {
    private val monday = LocalDate.of(2026, 3, 2)
    private val settings = FileSettings.DEFAULTS.copy(dailyTargetMinutes = listOf(480, 480, 480, 480, 480, 0, 0), trackingStart = monday.minusDays(30), holidayState = null)
    private val empty = BackupData(0, "", settings, Place.DEFAULTS, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), Activity.DEFAULTS, emptyList())

    private fun at(d: LocalDate, h: Int, m: Int = 0) = TimeCalc.millisOf(d, LocalTime.of(h, m))
    private fun allDay(d: LocalDate) = d.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun meeting(key: String, d: LocalDate, h: Int, minutes: Int, title: String = "Group meeting") =
        CalendarEvent(key, title, at(d, h), at(d, h) + minutes * 60_000L, false, CalendarRole.AUTO)

    private fun run(data: BackupData, events: List<CalendarEvent>, state: ImportState): CalendarImport.Applied {
        val snap = Snapshot(data.tags, data.sessions, data.breaks, data.daysOff, data.settings, data.places, data.tasks, data.activities, data.hourChanges)
        val plan = CalendarImport.plan(events, snap, monday.minusDays(7), monday.plusDays(60))
        return CalendarImport.apply(data, plan, state, "Business travel")
    }

    @Test fun meetingsBecomePointsAndFollowTheCalendar() {
        val own = DayTask(date = monday.toString(), position = 0, text = "Wrote report", minutes = 60)
        val a = run(empty.copy(tasks = listOf(own)), listOf(meeting("m1", monday, 10, 90)), ImportState())
        val d = a.data!!
        assertEquals(listOf("Wrote report", "Group meeting"), d.tasks.sortedBy { it.position }.map { it.text })
        assertEquals(90, d.tasks.first { it.text == "Group meeting" }.minutes)
        assertEquals(Activity.MEETING, d.tasks.first { it.text == "Group meeting" }.activityId)
        // The same again: nothing to do.
        assertNull(run(d, listOf(meeting("m1", monday, 10, 90)), a.state).data)
        // Longer in the calendar: the point follows; your own point stays.
        val b = run(d, listOf(meeting("m1", monday, 10, 120)), a.state)
        assertEquals(listOf("Wrote report" to 60, "Group meeting" to 120), b.data!!.tasks.sortedBy { it.position }.map { it.text to it.minutes })
        // Deleted in the calendar: the point goes.
        val c = run(b.data!!, emptyList(), b.state)
        assertEquals(listOf("Wrote report"), c.data!!.tasks.map { it.text })
    }

    @Test fun whatYouChangedIsNeverTouchedAgain() {
        val a = run(empty, listOf(meeting("m1", monday, 10, 90)), ImportState())
        val edited = a.data!!.copy(tasks = a.data!!.tasks.map { it.copy(text = "Group meeting (chaired)") })
        val b = run(edited, listOf(meeting("m1", monday, 10, 30)), a.state)
        assertNull(b.data)
        assertTrue(b.state.ignored.isNotEmpty())
        // Deleted by hand: doesn't come back either.
        val c = run(a.data!!.copy(tasks = emptyList()), listOf(meeting("m1", monday, 10, 90)), a.state)
        assertNull(c.data)
        assertNull(run(a.data!!.copy(tasks = emptyList()), listOf(meeting("m1", monday, 10, 90)), c.state).data)
    }

    @Test fun vacationOnWorkdaysOnlyAndNotOverYourOwnDays() {
        val ev = CalendarEvent("v1", "Urlaub", allDay(monday.plusDays(3)), allDay(monday.plusDays(7)), true, CalendarRole.AUTO) // Thu..Sun
        val withSick = empty.copy(daysOff = listOf(DayOff(monday.plusDays(4).toString(), DayType.SICK)))
        val a = run(withSick, listOf(ev), ImportState())
        val types = a.data!!.daysOff.associate { it.date to it.type }
        assertEquals(DayType.VACATION, types[monday.plusDays(3).toString()])
        assertEquals(DayType.SICK, types[monday.plusDays(4).toString()]) // yours stays
        assertNull(types[monday.plusDays(5).toString()]) // Saturday
        // Removed from the calendar: the vacation day goes again.
        assertEquals(listOf(DayType.SICK), run(a.data!!, emptyList(), a.state).data!!.daysOff.map { it.type })
    }

    @Test fun tripsGetAnEntryAndAPointUnlessYouWereWorkingThen() {
        val trip = CalendarEvent("t1", "Dienstreise Berlin", allDay(monday), allDay(monday.plusDays(2)), true, CalendarRole.AUTO)
        val signedIn = WorkSession(id = 5, startTime = at(monday.plusDays(1), 9), endTime = at(monday.plusDays(1), 12), placeId = Place.OFFICE)
        val a = run(empty.copy(sessions = listOf(signedIn)), listOf(trip), ImportState())
        val d = a.data!!
        val travel = d.places.single { it.name == "Business travel" }
        val trips = d.sessions.filter { it.placeId == travel.id }
        assertEquals(1, trips.size) // Tuesday already has an entry
        assertEquals(at(monday, 8), trips[0].startTime)
        assertEquals(at(monday, 16), trips[0].endTime)
        assertEquals(2, d.tasks.count { it.activityId == Activity.TRAVEL }) // both days get a point
        // Run again: same place, nothing new. Delete the point by hand: the entry stays.
        assertNull(run(d, listOf(trip), a.state).data)
        val noPoints = d.copy(tasks = emptyList())
        val b = run(noPoints, listOf(trip), a.state)
        assertNull(b.data)
        assertEquals(1, noPoints.sessions.count { it.placeId == travel.id })
        assertEquals(travel.id, b.state.travelPlaceId)
    }

    @Test fun rolesAndDeclinedWords() {
        fun kind(title: String, allDay: Boolean, role: CalendarRole = CalendarRole.AUTO, cats: List<String> = emptyList()) =
            CalendarImport.kind(CalendarEvent("k", title, 0, 1, allDay, role, cats))
        assertEquals(com.kevinrempel.worktime.calendar.EventKind.VACATION, kind("Urlaub", true))
        assertEquals(com.kevinrempel.worktime.calendar.EventKind.TRAVEL, kind("Trip", false, cats = listOf("Dienstreise")))
        assertNull(kind("Birthday Anna", true))
        assertEquals(com.kevinrempel.worktime.calendar.EventKind.MEETING, kind("Jour fixe", false))
        assertNull(kind("Jour fixe", false, CalendarRole.OFF))
        assertEquals(com.kevinrempel.worktime.calendar.EventKind.VACATION, kind("anything", true, CalendarRole.VACATION))
    }

    @Test fun stateSurvivesTheFile() {
        val a = run(empty, listOf(meeting("m1", monday, 10, 90)), ImportState(ignored = setOf("cal:x:2026-03-03#task")))
        val again = ImportState.decode(a.state.encode())
        assertEquals(a.state, again)
    }
}
