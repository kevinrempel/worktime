package com.kevinrempel.worktime

import com.kevinrempel.worktime.calendar.CalendarEvent
import com.kevinrempel.worktime.calendar.CalendarImport
import com.kevinrempel.worktime.calendar.CalendarRole
import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.Contract
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.Profile
import com.kevinrempel.worktime.data.TimeCalc
import com.kevinrempel.worktime.data.WorkRepository
import com.kevinrempel.worktime.mail.MailTexts
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

class CalendarImportTest {
    private val h = 3_600_000L
    private lateinit var dao: FakeDao
    private lateinit var settings: FakeSettings
    private lateinit var repo: WorkRepository
    private val from = LocalDate.of(2026, 11, 1)
    private val to = LocalDate.of(2026, 12, 31)

    @Before fun setUp() = runBlocking {
        dao = FakeDao()
        settings = FakeSettings(AppSettings(listOf(480, 480, 480, 480, 480, 0, 0), from, 0, true))
        repo = WorkRepository(dao, settings, clock = { TimeCalc.millisOf(LocalDate.of(2026, 11, 1), LocalTime.NOON) })
        repo.saveContract(Contract(validFrom = "2026-01-01", targets = Contract.joinTargets(listOf(480, 480, 480, 480, 480, 0, 0)), vacationDays = 30.0))
    }

    private fun timed(key: String, title: String, day: LocalDate, start: Int, end: Int, role: CalendarRole = CalendarRole.AUTO) =
        CalendarEvent(key, title, TimeCalc.millisOf(day, LocalTime.of(start, 0)), TimeCalc.millisOf(day, LocalTime.of(end, 0)), false, role)

    private fun allDay(key: String, title: String, first: LocalDate, lastInclusive: LocalDate, role: CalendarRole = CalendarRole.AUTO) =
        CalendarEvent(
            key, title, first.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            lastInclusive.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), true, role,
        )

    private fun import(events: List<CalendarEvent>) = runBlocking {
        val s = repo.snapshotNow()
        repo.applyCalendar(CalendarImport.plan(events, s, from, to, s.settings.calendarIgnored.toSet()))
    }

    private val mon = LocalDate.of(2026, 11, 9)

    @Test fun meetingsTripsAndVacationComeIn() = runBlocking {
        val events = listOf(
            timed("1:10:a", "Sprint review", mon, 10, 11),
            allDay("1:11:b", "Dienstreise Hamburg", mon.plusDays(1), mon.plusDays(1)),
            allDay("1:12:c", "Urlaub", mon.plusDays(3), mon.plusDays(6)), // Thu to Sun
            allDay("1:13:d", "Birthday Anna", mon, mon), // all-day, not work: skipped
        )
        import(events)
        val s = repo.snapshotNow()
        assertEquals(listOf("Sprint review (1:00)"), s.notePoints(mon))
        assertEquals(Activity.MEETING, s.tasksOn(mon).single().activityId)
        // Trip: an entry 08:00-16:00 at the "Business travel" place, plus a point.
        val trip = s.sessionsOn(mon.plusDays(1)).single()
        assertEquals(Place.TRAVEL, trip.placeId)
        assertEquals(8 * h, s.worked(trip, 0))
        assertEquals(Activity.TRAVEL, s.tasksOn(mon.plusDays(1)).single().activityId)
        // Vacation only on Thursday and Friday; the weekend stays as it is.
        assertEquals(DayType.VACATION, s.dayType(mon.plusDays(3)))
        assertEquals(DayType.VACATION, s.dayType(mon.plusDays(4)))
        assertEquals(DayType.WORK, s.dayType(mon.plusDays(5)))
        // Importing again changes nothing.
        assertEquals(0, import(events))
    }

    @Test fun removedEventsGoAwayAndOwnPointsStay() = runBlocking {
        repo.setTasks(mon, listOf(DayTask(date = "", position = 0, text = "Coding", minutes = 120)))
        import(listOf(timed("1:10:a", "Sprint review", mon, 10, 11), allDay("1:11:b", "Business trip", mon.plusDays(1), mon.plusDays(1))))
        import(emptyList())
        val s = repo.snapshotNow()
        assertEquals(listOf("Coding (2:00)"), s.notePoints(mon))
        assertTrue(s.sessionsOn(mon.plusDays(1)).isEmpty())
    }

    @Test fun whatYouChangeByHandIsLeftAlone() = runBlocking {
        val events = listOf(timed("1:10:a", "Sprint review", mon, 10, 11), allDay("1:12:c", "Vacation", mon, mon))
        import(events)
        // Rename the imported point and take back the vacation day.
        val t = repo.snapshotNow().tasksOn(mon).single()
        repo.setTasks(mon, listOf(t.copy(text = "Sprint review + planning", minutes = 90, source = null)))
        repo.setDayType(mon, DayType.WORK)
        Thread.sleep(50) // the ignore list is saved in the background
        import(events)
        val s = repo.snapshotNow()
        assertEquals(listOf("Sprint review + planning (1:30)"), s.notePoints(mon))
        assertEquals(DayType.WORK, s.dayType(mon))
    }

    @Test fun calendarsThatAreOffAreNotUsed() {
        val e = timed("1:10:a", "Sprint review", mon, 10, 11, CalendarRole.OFF)
        assertEquals(null, CalendarImport.kind(e))
        assertEquals(0, import(listOf(e)))
    }

    @Test fun sickLeaveMailHasTheProfile() {
        val p = Profile("Erika Muster", "1990-05-17", "A123456789", "sekretariat@example.org")
        val m = MailTexts.sickLeave(p, "de", LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 16))
        assertEquals("sekretariat@example.org", m.to)
        assertTrue(m.body, m.body.contains("ab dem 14.12.2026 voraussichtlich bis einschließlich 16.12.2026"))
        assertTrue(m.body.contains("Geburtsdatum: 17.05.1990"))
        assertTrue(m.body.contains("Krankenversicherungsnummer: A123456789"))
    }

    @Test fun sickDaysAreMarkedAndFreedWhenBackEarly() = runBlocking {
        repo.markSick(mon, mon.plusDays(6)) // Mon to Sun
        var s = repo.snapshotNow()
        assertEquals(DayType.SICK, s.dayType(mon.plusDays(4)))
        assertEquals(DayType.WORK, s.dayType(mon.plusDays(5))) // Saturday not marked
        repo.endSickLeave(mon.plusDays(3), mon.plusDays(6)) // back on Thursday
        s = repo.snapshotNow()
        assertEquals(DayType.SICK, s.dayType(mon.plusDays(2)))
        assertEquals(DayType.WORK, s.dayType(mon.plusDays(3)))
    }
}
