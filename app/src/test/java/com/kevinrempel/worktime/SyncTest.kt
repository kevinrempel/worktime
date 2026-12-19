package com.kevinrempel.worktime

import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.TimeCalc
import com.kevinrempel.worktime.data.WorkRepository
import com.kevinrempel.worktime.sync.SyncCodec
import com.kevinrempel.worktime.sync.SyncEngine
import com.kevinrempel.worktime.sync.SyncFolder
import com.kevinrempel.worktime.sync.SyncMerge
import com.kevinrempel.worktime.sync.SyncRecords
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class SyncTest {
    private val day = LocalDate.of(2026, 11, 10)
    private var clock = TimeCalc.millisOf(day, LocalTime.of(7, 0))
    private fun tick(minutes: Int = 1) { clock += minutes * 60_000L }

    /** A shared folder in memory, like the Nextcloud folder. */
    private class MemoryFolder : SyncFolder {
        val files = LinkedHashMap<String, String>()
        override fun list() = files.keys.toList()
        override fun read(name: String) = files.getValue(name)
        override fun write(name: String, text: String) { files[name] = text }
    }

    private inner class Device(val id: String) {
        val dao = FakeDao()
        val settings = FakeSettings(AppSettings(listOf(480, 480, 480, 480, 480, 0, 0), day.minusDays(30), 0, true))
        val repo = WorkRepository(dao, settings, clock = { clock })
        val engine = SyncEngine(repo, id, id)
        fun sync(folder: SyncFolder) = runBlocking { engine.sync(folder, clock) }
        fun snap() = runBlocking { repo.snapshotNow() }
    }

    @Test fun entriesFromBothDevicesEndUpOnBoth() = runBlocking {
        val folder = MemoryFolder()
        val phone = Device("phone")
        val laptop = Device("laptop")
        phone.repo.addSession(day, LocalTime.of(8, 0), LocalTime.of(12, 0), Place.OFFICE)
        tick()
        laptop.repo.addSession(day, LocalTime.of(13, 0), LocalTime.of(15, 0), Place.HOME)
        tick()
        phone.sync(folder)
        val r = laptop.sync(folder)
        assertTrue(r.changedHere)
        assertEquals(listOf("phone"), r.devices)
        phone.sync(folder)
        assertEquals(6 * 3_600_000L, phone.snap().workedOn(day, clock))
        assertEquals(6 * 3_600_000L, laptop.snap().workedOn(day, clock))
        // Nothing new: another round changes nothing.
        assertFalse(laptop.sync(folder).changedHere)
        assertEquals(setOf(SyncCodec.fileName("phone"), SyncCodec.fileName("laptop")), folder.files.keys)
    }

    @Test fun newerEditWinsAndDeletionsSync() = runBlocking {
        val folder = MemoryFolder()
        val phone = Device("phone")
        val laptop = Device("laptop")
        phone.repo.addSession(day, LocalTime.of(8, 0), LocalTime.of(12, 0), Place.OFFICE)
        phone.repo.setDayType(day.plusDays(1), DayType.VACATION)
        phone.sync(folder); laptop.sync(folder)

        // Both edit the same entry; the laptop's edit is later.
        tick()
        val onPhone = phone.snap().sessionsOn(day).single()
        phone.repo.updateSession(onPhone.copy(endTime = onPhone.endTime!! + 30 * 60_000L))
        tick()
        val onLaptop = laptop.snap().sessionsOn(day).single()
        laptop.repo.updateSession(onLaptop.copy(endTime = onLaptop.endTime!! + 60 * 60_000L))
        // The phone takes back the vacation day (a deletion).
        tick()
        phone.repo.setDayType(day.plusDays(1), DayType.WORK)
        tick()

        phone.sync(folder); laptop.sync(folder); phone.sync(folder)
        for (d in listOf(phone, laptop)) {
            assertEquals(5 * 3_600_000L, d.snap().workedOn(day, clock))
            assertEquals(DayType.WORK, d.snap().dayType(day.plusDays(1)))
        }
    }

    @Test fun mergeIsTheSameInBothDirections() = runBlocking {
        val a = Device("a")
        val b = Device("b")
        a.repo.addSession(day, LocalTime.of(8, 0), LocalTime.of(9, 0), Place.OFFICE)
        a.repo.setTasks(day, listOf(DayTask(date = "", position = 0, text = "Review", minutes = 60)))
        tick()
        b.repo.setTasks(day, listOf(DayTask(date = "", position = 0, text = "Planning", minutes = 30, activityId = Activity.MEETING)))
        b.repo.addCompanyDay("12-24")
        val sa = a.repo.syncState()
        val sb = b.repo.syncState()
        val ab = SyncMerge.merge(sa, sb)
        val ba = SyncMerge.merge(sb, sa)
        assertEquals(SyncRecords.of(ab.data), SyncRecords.of(ba.data))
        assertEquals(ab.meta, ba.meta)
        // b's "What I did" for the day is newer, so it wins as a whole.
        assertEquals(listOf("Planning"), ab.data.tasks.map { it.text })
        assertEquals(listOf("12-24"), ab.data.companyDays.map { it.monthDay })
    }

    @Test fun aNewDeviceTakesOverEverythingFromAnOldOne() = runBlocking {
        val folder = MemoryFolder()
        val phone = Device("phone")
        // Data from before sync existed: no change times yet.
        phone.dao.placesF.value = phone.dao.placesF.value.map { if (it.id == Place.OFFICE) it.copy(name = "Institute") else it }
        phone.repo.addSession(day, LocalTime.of(8, 0), LocalTime.of(10, 0), Place.OFFICE)
        phone.dao.clearMeta()
        phone.repo.ensureSyncMeta()
        phone.sync(folder)

        tick()
        val laptop = Device("laptop") // fresh install: built-in places, nothing else
        laptop.repo.ensureSyncMeta() // no entries: does nothing, so its defaults are oldest
        laptop.sync(folder)
        assertEquals("Institute", laptop.snap().place(Place.OFFICE).name)
        assertEquals(2 * 3_600_000L, laptop.snap().workedOn(day, clock))
    }

    @Test fun phoneOnlySettingsStayOnThePhone() = runBlocking {
        val folder = MemoryFolder()
        val phone = Device("phone")
        val laptop = Device("laptop")
        phone.repo.updateSettings { it.copy(statusNotification = false, startingBalanceMinutes = 90) }
        Thread.sleep(50) // updateSettings records the change in the background
        tick()
        phone.sync(folder)
        laptop.sync(folder)
        assertEquals(90, laptop.settings.state.value.startingBalanceMinutes)
        assertTrue(laptop.settings.state.value.statusNotification)
        assertFalse(phone.settings.state.value.statusNotification)
    }

    @Test fun unreadableFilesAreReportedNotFatal() {
        val folder = MemoryFolder()
        folder.files["worktime-sync-broken.json"] = "{ not json"
        val phone = Device("phone")
        val r = phone.sync(folder)
        assertEquals(listOf("worktime-sync-broken.json"), r.unreadable)
        assertTrue(folder.files.containsKey(SyncCodec.fileName("phone")))
    }
}
