package com.kevinrempel.worktime

import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.DayOff
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.HoursChange
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.DeletePlaceResult
import com.kevinrempel.worktime.data.GermanState
import com.kevinrempel.worktime.data.Holiday
import com.kevinrempel.worktime.data.Holidays
import com.kevinrempel.worktime.data.NextDayOff
import com.kevinrempel.worktime.data.NfcTag
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.ScanResult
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

class RepositoryTest {
    private val day = LocalDate.of(2026, 11, 10) // a Tuesday
    private var clock = 0L
    private fun at(h: Int, m: Int = 0) { clock = TimeCalc.millisOf(day, LocalTime.of(h, m)) }
    private val min = 60_000L
    private lateinit var dao: FakeDao
    private lateinit var settings: FakeSettings
    private lateinit var repo: WorkRepository
    private val office get() = dao.placesF.value.first { it.id == Place.OFFICE }
    private val home get() = dao.placesF.value.first { it.id == Place.HOME }
    private val lab get() = dao.placesF.value.first { it.id == Place.LAB }
    private var meeting = 0L
    private fun placeIds() = sessions().map { it.placeId }

    @Before fun setUp() {
        dao = FakeDao()
        settings = FakeSettings(AppSettings(listOf(360, 360, 360, 360, 360, 0, 0), day, 0, true))
        repo = WorkRepository(dao, settings, clock = { clock })
        runBlocking {
            dao.upsertTag(NfcTag("HOME", "Home office", 0, Place.HOME))
            dao.upsertTag(NfcTag("OFFICE", "Office", 0, Place.OFFICE))
            dao.upsertTag(NfcTag("LAB", "Lab", 0, Place.LAB))
            meeting = repo.savePlace(Place(name = "Meeting", icon = "meeting", color = "rose", sideTrip = true))
            dao.upsertTag(NfcTag("MEET", "Meeting room", 0, meeting))
        }
    }

    private fun sessions() = dao.sessionsF.value.sortedBy { it.startTime }
    private fun t(ms: Long) = TimeCalc.timeOf(ms).toString()

    @Test fun sameTagSignsOut() = runBlocking {
        at(8); assertEquals(ScanResult.SignedIn(home), repo.handleScan("HOME"))
        at(14); val r = repo.handleScan("HOME")
        assertTrue(r is ScanResult.SignedOut)
        assertEquals(360 * min, (r as ScanResult.SignedOut).workedToday)
        assertNull(dao.openSession())
    }

    @Test fun otherTagSwitchesWithoutBreak() = runBlocking {
        at(8); repo.handleScan("HOME")
        at(10); val r = repo.handleScan("OFFICE") as ScanResult.Switched
        assertEquals(home, r.from); assertEquals(office, r.to); assertEquals(0L, r.travel)
        val s = sessions()
        assertEquals(2, s.size)
        assertEquals("10:00", t(s[0].endTime!!)); assertEquals(Place.OFFICE, s[1].placeId); assertNull(s[1].endTime)
    }

    @Test fun officeToLabAndBackSwitches() = runBlocking {
        at(8); repo.handleScan("OFFICE")
        at(10); val r = repo.handleScan("LAB") as ScanResult.Switched
        assertEquals(office, r.from); assertEquals(lab, r.to)
        at(12); assertEquals(office, (repo.handleScan("OFFICE") as ScanResult.Switched).to)
        at(14); assertTrue(repo.handleScan("OFFICE") is ScanResult.SignedOut)
        assertEquals(listOf(Place.OFFICE, Place.LAB, Place.OFFICE), placeIds())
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
        assertEquals(215 * min, snap.byPlace(listOf(day), clock).getValue(home))
        assertEquals(135 * min, snap.byPlace(listOf(day), clock).getValue(office))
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
        assertEquals(Holiday.GOOD_FRIDAY, h[LocalDate.of(2026, 4, 3)])
        assertEquals(Holiday.EASTER_MONDAY, h[LocalDate.of(2026, 4, 6)])
        assertEquals(Holiday.ASCENSION, h[LocalDate.of(2026, 5, 14)])
        assertEquals(Holiday.WHIT_MONDAY, h[LocalDate.of(2026, 5, 25)])
        assertEquals(Holiday.REFORMATION, h[LocalDate.of(2026, 10, 31)])
        assertEquals(LocalDate.of(2027, 3, 28), Holidays.easter(2027))
        assertEquals(LocalDate.of(2025, 4, 20), Holidays.easter(2025))
    }

    // ---- v3: side trips ----

    /** Office, meeting (scan the meeting tag twice), back at the office automatically. */
    @Test fun sideTripGoesBack() = runBlocking {
        at(8); repo.handleScan("OFFICE")
        at(14); val r1 = repo.handleScan("MEET") as ScanResult.Switched
        assertEquals(office, r1.from); assertFalse(r1.back)
        assertEquals(Place.OFFICE, dao.openSession()!!.returnPlaceId)
        at(15); val r2 = repo.handleScan("MEET") as ScanResult.Switched
        assertTrue(r2.back); assertEquals(office, r2.to)
        assertEquals(listOf(Place.OFFICE, meeting, Place.OFFICE), placeIds())
        assertNull(dao.openSession()!!.returnPlaceId)
        at(16); assertTrue(repo.handleScan("OFFICE") is ScanResult.SignedOut)
    }

    @Test fun sideTripBackButtonIsTheSameAsTheTag() = runBlocking {
        at(8); repo.signInAt(Place.LAB)
        at(10); repo.signInAt(meeting)
        at(11); val r = repo.signInAt(meeting) as ScanResult.Switched
        assertEquals(lab, r.to); assertTrue(r.back)
    }

    @Test fun sideTripWithoutOriginSignsOut() = runBlocking {
        at(9); repo.handleScan("MEET")
        at(10); assertTrue(repo.handleScan("MEET") is ScanResult.SignedOut)
        assertNull(dao.openSession())
    }

    @Test fun otherTagDuringSideTripSwitchesNormally() = runBlocking {
        at(8); repo.handleScan("OFFICE")
        at(10); repo.handleScan("MEET")
        at(11); val r = repo.handleScan("HOME") as ScanResult.Switched
        assertFalse(r.back); assertEquals(home, r.to)
        assertNull(dao.openSession()!!.returnPlaceId)
        at(12); assertTrue(repo.handleScan("HOME") is ScanResult.SignedOut)
    }

    @Test fun breakBeforeLeavingSideTripIsTravel() = runBlocking {
        at(8); repo.handleScan("HOME")
        at(10); repo.handleScan("MEET")
        at(11); repo.startBreak()
        at(11, 20); val r = repo.handleScan("MEET") as ScanResult.Switched
        assertEquals(20 * min, r.travel); assertEquals(home, r.to)
    }

    // ---- v3: places, notes, days off ----

    @Test fun usedPlaceCannotBeDeleted() = runBlocking {
        at(8); repo.signInAt(meeting)
        assertEquals(DeletePlaceResult.IN_USE, repo.deletePlace(dao.place(meeting)!!))
        val unused = repo.savePlace(Place(name = "Seminar", icon = "school", color = "sky"))
        assertEquals(DeletePlaceResult.DELETED, repo.deletePlace(dao.place(unused)!!))
    }

    @Test fun newPlacesGoLastAndCanBeReordered() = runBlocking {
        val snap = repo.snapshotNow()
        assertEquals(listOf(Place.OFFICE, Place.HOME, Place.LAB, meeting), snap.activePlaces.map { it.id })
        repo.reorderPlaces(listOf(lab, office, home, dao.place(meeting)!!))
        assertEquals(listOf(Place.LAB, Place.OFFICE, Place.HOME, meeting), repo.snapshotNow().activePlaces.map { it.id })
        repo.savePlace(lab.copy(archived = true))
        assertEquals(listOf(Place.OFFICE, Place.HOME, meeting), repo.snapshotNow().activePlaces.map { it.id })
    }

    @Test fun sickLeaveMarksWorkdaysAndTheFirstWorkEndsIt() = runBlocking {
        val back = mutableListOf<LocalDate>()
        val r = WorkRepository(dao, settings, clock = { clock }, onBackAtWork = { back += it })
        val wed = day.plusDays(1)
        dao.upsertDayOff(DayOff(wed.plusDays(2).toString(), DayType.VACATION)) // Friday booked before
        r.reportSick(wed, wed.plusDays(5)) // Wed 11 .. Mon 16 Nov
        fun types() = dao.daysOffF.value.associate { LocalDate.parse(it.date) to it.type }
        assertEquals(
            mapOf(wed to DayType.SICK, wed.plusDays(1) to DayType.SICK, wed.plusDays(2) to DayType.VACATION, wed.plusDays(5) to DayType.SICK),
            types(),
        )
        assertEquals(wed.toString(), settings.state.value.sickLeave?.from)
        // Work before the leave changes nothing.
        r.addSession(day, LocalTime.of(8, 0), LocalTime.of(12, 0), Place.OFFICE)
        assertTrue(back.isEmpty())
        // Back on Thursday (signing in): the sick days from Thursday on are free again.
        clock = TimeCalc.millisOf(wed.plusDays(1), LocalTime.of(9, 0))
        r.signInAt(Place.OFFICE)
        assertEquals(listOf(wed.plusDays(1)), back)
        assertEquals(mapOf(wed to DayType.SICK, wed.plusDays(2) to DayType.VACATION), types())
        assertNull(settings.state.value.sickLeave)
        // Later work doesn't offer it again.
        r.signOut()
        r.signInAt(Place.OFFICE)
        assertEquals(1, back.size)
    }

    @Test fun dayTasks() = runBlocking {
        fun t(text: String, minutes: Int? = null, act: Long = Activity.WORK) = DayTask(date = "", position = 9, text = text, minutes = minutes, activityId = act)
        repo.setTasks(day, listOf(t(" Aligned the beam ", 90), t("  "), t("Group meeting", 30, Activity.MEETING), t("Report", 25 * 60)))
        val snap = repo.snapshotNow()
        assertEquals(listOf("Aligned the beam", "Group meeting", "Report"), snap.tasksOn(day).map { it.text })
        assertEquals(listOf(0, 1, 2), snap.tasksOn(day).map { it.position })
        assertEquals(24 * 60, snap.tasksOn(day)[2].minutes) // capped at a day
        assertEquals(listOf("Aligned the beam (1:30)", "Group meeting (0:30)", "Report (24:00)"), snap.notePoints(day))
        val byAct = snap.byActivity(listOf(day))
        assertEquals((90 + 24 * 60) * min, byAct.entries.first { it.key.id == Activity.WORK }.value)
        assertEquals(30 * min, byAct.entries.first { it.key.id == Activity.MEETING }.value)
        assertFalse(byAct.keys.any { it.id == Activity.TRAVEL }) // no time, not listed
        repo.setTasks(day, emptyList())
        assertTrue(dao.tasksF.value.isEmpty())
    }

    @Test fun activities() = runBlocking {
        val id = repo.saveActivity(Activity(name = "Teaching", icon = "school", color = "sand"))
        assertEquals(listOf(Activity.WORK, Activity.MEETING, Activity.TRAVEL, id), repo.snapshotNow().activeActivities.map { it.id })
        repo.setTasks(day, listOf(DayTask(date = "", position = 0, text = "Tutorial", activityId = id)))
        assertFalse(repo.deleteActivity(repo.snapshotNow().activity(id))) // in use
        repo.saveActivity(repo.snapshotNow().activity(id).copy(archived = true))
        assertFalse(repo.snapshotNow().activeActivities.any { it.id == id })
        assertEquals("Teaching", repo.snapshotNow().activity(id).name) // archived still has its name for old points
    }

    @Test fun hoursChangeKeepsEarlierOvertime() = runBlocking {
        // 6 h Mon–Fri until the change; from Mon 16 Nov: 8 h Mon–Thu.
        settings.update { it.copy(trackingStart = LocalDate.of(2026, 11, 2), startingBalanceMinutes = 0) }
        val wk1 = LocalDate.of(2026, 11, 9)
        val wk2 = LocalDate.of(2026, 11, 16)
        val before = repo.snapshotNow().balanceUntil(wk1.plusDays(6), 0)
        assertEquals(-2 * 30 * 60 * min, before) // two empty weeks of 30 h
        repo.saveHoursChange(HoursChange(validFrom = wk2.toString(), targets = HoursChange.joinTargets(listOf(480, 480, 480, 480, 0, 0, 0))))
        val snap = repo.snapshotNow()
        assertEquals(before, snap.balanceUntil(wk1.plusDays(6), 0)) // earlier days unchanged
        assertEquals(360 * min, snap.targetOn(wk1.plusDays(4))) // Friday before
        assertEquals(0L, snap.targetOn(wk2.plusDays(4))) // Friday after
        assertEquals(480 * min, snap.targetOn(wk2))
        assertEquals(before - 32 * 60 * min, snap.balanceUntil(wk2.plusDays(6), 0))
        // A second change on the same date replaces the first.
        repo.saveHoursChange(HoursChange(validFrom = wk2.toString(), targets = HoursChange.joinTargets(listOf(420, 420, 420, 420, 420, 0, 0))))
        assertEquals(1, dao.hoursF.value.size)
        assertEquals(420 * min, repo.snapshotNow().targetOn(wk2.plusDays(4)))
        // Editing the settings' hours only changes the days before the change.
        settings.update { it.copy(dailyTargetMinutes = listOf(0, 0, 0, 0, 0, 0, 0)) }
        assertEquals(0L, repo.snapshotNow().balanceUntil(wk1.plusDays(6), 0))
        assertEquals(420 * min, repo.snapshotNow().targetOn(wk2))
    }

    @Test fun holidaysByState() {
        fun d(m: Int, day: Int) = LocalDate.of(2026, m, day)
        // Nationwide days are everywhere.
        for (st in GermanState.entries) assertEquals(Holiday.GERMAN_UNITY, Holidays.of(st, 2026)[d(10, 3)])
        assertEquals(Holiday.CORPUS_CHRISTI, Holidays.of(GermanState.BY, 2026)[d(6, 4)])
        assertNull(Holidays.of(GermanState.NI, 2026)[d(6, 4)])
        assertEquals(Holiday.ALL_SAINTS, Holidays.of(GermanState.NW, 2026)[d(11, 1)])
        assertEquals(Holiday.EPIPHANY, Holidays.of(GermanState.ST, 2026)[d(1, 6)])
        assertEquals(Holiday.WOMENS_DAY, Holidays.of(GermanState.BE, 2026)[d(3, 8)])
        assertNull(Holidays.of(GermanState.MV, 2022)[LocalDate.of(2022, 3, 8)])
        assertEquals(Holiday.ASSUMPTION, Holidays.of(GermanState.SL, 2026)[d(8, 15)])
        assertNull(Holidays.of(GermanState.BY, 2026)[d(8, 15)]) // only in some towns
        assertEquals(Holiday.CHILDRENS_DAY, Holidays.of(GermanState.TH, 2026)[d(9, 20)])
        assertEquals(Holiday.REPENTANCE, Holidays.of(GermanState.SN, 2026)[d(11, 18)])
        assertEquals(Holiday.REPENTANCE, Holidays.of(GermanState.SN, 2027)[LocalDate.of(2027, 11, 17)])
        assertEquals(Holiday.EASTER_SUNDAY, Holidays.of(GermanState.BB, 2026)[d(4, 5)])
        assertNull(Holidays.of(GermanState.BW, 2026)[d(10, 31)])
        assertEquals(Holiday.REFORMATION, Holidays.of(GermanState.BW, 2017)[LocalDate.of(2017, 10, 31)])
        assertNull(Holidays.of(GermanState.NI, 2016)[LocalDate.of(2016, 10, 31)])
        assertEquals(10, Holidays.of(GermanState.NI, 2026).size)
        assertEquals(12, Holidays.of(GermanState.BY, 2026).size)
        assertTrue(Holidays.of(null, 2026).isEmpty())
    }

    @Test fun stateChangesHolidays() = runBlocking {
        val corpus = LocalDate.of(2026, 6, 4)
        assertEquals(DayType.WORK, repo.snapshotNow().dayType(corpus))
        settings.update { it.copy(holidayState = GermanState.BY) }
        assertEquals(DayType.HOLIDAY, repo.snapshotNow().dayType(corpus))
        settings.update { it.copy(holidayState = null) }
        assertEquals(DayType.WORK, repo.snapshotNow().dayType(LocalDate.of(2026, 12, 25)))
    }

    @Test fun overtimeOffKeepsTarget() = runBlocking {
        // day = Tue 10 Nov 2026, tracking starts there.
        repo.addSession(day, LocalTime.of(8, 0), LocalTime.of(16, 0), Place.OFFICE) // +2:00
        val wed = day.plusDays(1)
        repo.setDayType(wed, DayType.OVERTIME_OFF)
        val snap = repo.snapshotNow()
        assertEquals(360 * min, snap.targetOn(wed))
        assertEquals(-240 * min, snap.balanceUntil(wed, clock))
        assertEquals(NextDayOff.Booked(wed, wed, DayType.OVERTIME_OFF), snap.nextDayOff(day))
        assertEquals(listOf(wed), snap.daysOfType(2026, DayType.OVERTIME_OFF))
    }

    @Test fun bookingSkipsWeekendsAndHolidays() = runBlocking {
        val snap = repo.snapshotNow()
        // Thu 24 Dec 2026 to Mon 28 Dec: Christmas (Fri), 2nd day (Sat), Sunday are skipped.
        val days = snap.bookableDays(LocalDate.of(2026, 12, 24), LocalDate.of(2026, 12, 28))
        assertEquals(listOf(LocalDate.of(2026, 12, 24), LocalDate.of(2026, 12, 28)), days)
        val today = LocalDate.of(2026, 12, 20)
        assertEquals(-720 * min, snap.bookingDelta(days, DayType.OVERTIME_OFF, today))
        assertEquals(0L, snap.bookingDelta(days, DayType.VACATION, today))
        // A past work day already costs its target; overtime off doesn't change that, vacation gives it back.
        val past = listOf(LocalDate.of(2026, 12, 14))
        assertEquals(0L, snap.bookingDelta(past, DayType.OVERTIME_OFF, today))
        assertEquals(360 * min, snap.bookingDelta(past, DayType.VACATION, today))
        repo.bookDays(days, DayType.VACATION)
        assertEquals(days, repo.snapshotNow().daysOfType(2026, DayType.VACATION))
    }

    @Test fun nextDayOffPicksHolidayOrVacation() = runBlocking {
        val today = LocalDate.of(2026, 12, 18) // Friday
        assertEquals(NextDayOff.PublicHoliday(LocalDate.of(2026, 12, 25), Holiday.CHRISTMAS), repo.snapshotNow().nextDayOff(today))
        // Vacation from Mon 21 Dec; Christmas, New Year and weekends in between don't break the run.
        for (d in listOf(21, 22, 23, 24, 28, 29, 30, 31)) repo.setDayType(LocalDate.of(2026, 12, d), DayType.VACATION)
        repo.setDayType(LocalDate.of(2027, 1, 2), DayType.VACATION) // a Saturday, still part of it
        assertEquals(
            NextDayOff.Booked(LocalDate.of(2026, 12, 21), LocalDate.of(2027, 1, 2)),
            repo.snapshotNow().nextDayOff(today),
        )
        // Work starts again on Mon 4 Jan; the next day off after that is Good Friday.
        assertEquals(
            NextDayOff.PublicHoliday(LocalDate.of(2027, 3, 26), Holiday.GOOD_FRIDAY),
            repo.snapshotNow().nextDayOff(LocalDate.of(2027, 1, 3)),
        )
    }

    @Test fun weekendWorkIsAllOvertime() = runBlocking {
        val sat = LocalDate.of(2026, 11, 14)
        repo.addSession(sat, LocalTime.of(10, 0), LocalTime.of(12, 30), Place.LAB)
        val snap = repo.snapshotNow()
        assertEquals(0L, snap.targetOn(sat))
        assertEquals(150 * min, snap.balanceUntil(sat, 0) - snap.balanceUntil(sat.minusDays(1), 0))
    }
}
