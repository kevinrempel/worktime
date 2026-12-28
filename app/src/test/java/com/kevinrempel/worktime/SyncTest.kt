package com.kevinrempel.worktime

import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Ids
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.WorkRepository
import com.kevinrempel.worktime.data.WorkSession
import com.kevinrempel.worktime.sync.ConflictLog
import com.kevinrempel.worktime.sync.SessionRecord
import com.kevinrempel.worktime.sync.SyncCodec
import com.kevinrempel.worktime.sync.SyncEngine
import com.kevinrempel.worktime.sync.SyncFolder
import com.kevinrempel.worktime.sync.SyncTracker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class SyncTest {
    /** The shared folder (Nextcloud) in memory. */
    private class MemoryFolder : SyncFolder {
        val files = LinkedHashMap<String, String>()
        val writes = mutableListOf<String>()
        override fun list() = files.keys.toList()
        override fun read(name: String) = files[name] ?: throw java.io.FileNotFoundException(name)
        override fun write(name: String, text: String) { files[name] = text; writes += name }
    }

    private val day = LocalDate.of(2026, 12, 1)

    private fun settings() = AppSettings(
        dailyTargetMinutes = listOf(480, 480, 480, 480, 480, 0, 0),
        trackingStart = LocalDate.of(2026, 1, 1),
        startingBalanceMinutes = 0,
        csvGermanFormat = true,
    )

    /** One device: its own data, its own tracker file, and its id. */
    private inner class Device(val id: String) {
        val dao = FakeDao()
        val settings = FakeSettings(settings())
        var now = 1_000_000L
        val repo = WorkRepository(dao, settings, clock = { now })
        var metaFile: String? = null
        var tracker = SyncTracker({ metaFile }, { metaFile = it })
        var conflictFile: String? = null
        val conflicts = ConflictLog({ conflictFile }, { conflictFile = it })
        val engine get() = SyncEngine(repo, tracker, id, "Device $id", conflicts = conflicts)

        /** What the app does after every change: note it with the time it happened. */
        suspend fun track() = tracker.locked { tracker.stamp(it, repo.exportBackup(""), now) }

        suspend fun sync(folder: SyncFolder, at: Long = now) = engine.sync(folder, at)
        fun sessions() = dao.sessionsF.value
    }

    private suspend fun Device.addEntry(start: Int, end: Int, at: Long): WorkSession {
        now = at
        repo.addSession(day, LocalTime.of(start, 0), LocalTime.of(end, 0), Place.OFFICE)
        track()
        return sessions().last()
    }

    @Test
    fun ownFileIsOnlyWrittenWhenSomethingChanged() = runBlocking {
        val folder = MemoryFolder()
        val phone = Device("phone")
        val desk = Device("desk")
        val phoneFile = SyncCodec.fileName("phone")
        phone.addEntry(8, 12, 2_000_000)
        phone.sync(folder, 2_000_010)
        desk.track()
        desk.sync(folder, 2_000_020)
        phone.sync(folder, 2_000_030)
        val before = folder.writes.count { it == phoneFile }
        // Syncs with nothing new, as the desktop does every two minutes: the file stays as it is.
        repeat(3) { phone.sync(folder, 2_000_100L + it) }
        assertEquals(before, folder.writes.count { it == phoneFile })
        // A change is written, and reaches the other device.
        phone.addEntry(13, 17, 2_000_200)
        phone.sync(folder, 2_000_210)
        assertEquals(before + 1, folder.writes.count { it == phoneFile })
        assertTrue(desk.sync(folder, 2_000_220).changedHere)
        assertEquals(2, desk.sessions().size)
        // A missing file is written again.
        folder.files.remove(phoneFile)
        phone.sync(folder, 2_000_300)
        assertTrue(phoneFile in folder.files)
    }

    @Test
    fun newIdsAreRandomAndAboveOldOnes() = runBlocking {
        val d = Device("a")
        val s1 = d.addEntry(8, 12, 2_000_000)
        val s2 = d.addEntry(13, 17, 2_000_001)
        assertTrue(s1.id >= 1L shl 40)
        assertTrue(s1.id != s2.id)
        assertTrue(Ids.next() != Ids.next())
    }

    @Test
    fun entriesTravelBothWays() = runBlocking {
        val folder = MemoryFolder()
        val phone = Device("phone")
        val desk = Device("desk")
        phone.addEntry(8, 12, 2_000_000)
        phone.sync(folder)
        desk.track()
        val r = desk.sync(folder, 2_000_100)
        assertTrue(r.changedHere)
        assertEquals(listOf("Device phone"), r.devices)
        assertEquals(1, desk.sessions().size)

        desk.addEntry(13, 17, 2_000_200)
        desk.sync(folder)
        assertTrue(phone.sync(folder, 2_000_300).changedHere)
        assertEquals(2, phone.sessions().size)
        assertEquals(phone.sessions().toSet(), desk.sessions().toSet())
        assertEquals(setOf(SyncCodec.fileName("phone"), SyncCodec.fileName("desk")), folder.files.keys)

        // Nothing new: nothing is replaced.
        assertFalse(phone.sync(folder, 2_000_400).changedHere)
    }

    @Test
    fun newerEditOfTheSameEntryWins() = runBlocking {
        val folder = MemoryFolder()
        val phone = Device("phone")
        val desk = Device("desk")
        val s = phone.addEntry(8, 12, 2_000_000)
        phone.sync(folder)
        desk.track()
        desk.sync(folder, 2_000_100)

        // Phone edits first, the desktop later; both sync afterwards.
        phone.now = 3_000_000
        phone.repo.updateSession(s.copy(placeId = Place.HOME))
        phone.track()
        desk.now = 3_000_500
        desk.repo.updateSession(s.copy(placeId = Place.LAB))
        desk.track()
        desk.sync(folder)
        phone.sync(folder, 4_000_000)
        desk.sync(folder, 4_000_100)
        assertEquals(Place.LAB, phone.sessions().single().placeId)
        assertEquals(Place.LAB, desk.sessions().single().placeId)
    }

    @Test
    fun deletionsTravel() = runBlocking {
        val folder = MemoryFolder()
        val phone = Device("phone")
        val desk = Device("desk")
        val s = phone.addEntry(8, 12, 2_000_000)
        phone.addEntry(13, 17, 2_000_001)
        phone.sync(folder)
        desk.track()
        desk.sync(folder, 2_000_100)
        assertEquals(2, desk.sessions().size)

        desk.now = 3_000_000
        desk.repo.deleteSession(s)
        desk.track()
        desk.sync(folder)
        phone.sync(folder, 3_000_100)
        assertEquals(1, phone.sessions().size)
        // and it doesn't come back from the phone's older file
        desk.sync(folder, 3_000_200)
        assertEquals(1, desk.sessions().size)
    }

    @Test
    fun aNewDeviceTakesOverTheData() = runBlocking {
        val folder = MemoryFolder()
        val phone = Device("phone")
        phone.now = 2_000_000
        phone.repo.savePlace(phone.dao.place(Place.OFFICE)!!.copy(name = "Institute"))
        phone.addEntry(8, 12, 2_000_001)
        phone.sync(folder)

        // Started later, with the built-in places and settings: they must not win.
        val desk = Device("desk")
        desk.now = 5_000_000
        desk.track()
        desk.sync(folder)
        assertEquals("Institute", desk.dao.place(Place.OFFICE)!!.name)
        assertEquals(1, desk.sessions().size)
        phone.sync(folder, 5_000_100)
        assertEquals("Institute", phone.dao.place(Place.OFFICE)!!.name)
    }

    @Test
    fun restoreWinsEverywhere() = runBlocking {
        val folder = MemoryFolder()
        val phone = Device("phone")
        val desk = Device("desk")
        phone.addEntry(8, 12, 2_000_000)
        phone.sync(folder)
        desk.track()
        desk.sync(folder, 2_000_100)
        val backup = desk.repo.exportBackup("test")

        // Later the phone adds an entry, and the desktop restores the older backup.
        phone.addEntry(13, 17, 3_000_000)
        phone.sync(folder)
        desk.sync(folder, 3_000_100)
        assertEquals(2, desk.sessions().size)
        desk.now = 4_000_000
        desk.repo.restoreBackup(backup)
        desk.track()
        desk.sync(folder)
        phone.sync(folder, 4_000_100)
        assertEquals(1, phone.sessions().size)
        assertEquals(1, desk.sessions().size)
    }

    @Test
    fun phoneOnlySettingsStayOnThePhone() = runBlocking {
        val folder = MemoryFolder()
        val phone = Device("phone")
        val desk = Device("desk")
        phone.settings.update { it.copy(samsungPill = true, statusNotification = false) }
        phone.addEntry(8, 12, 2_000_000)
        phone.sync(folder)
        desk.track()
        desk.sync(folder, 2_000_100)
        assertFalse(desk.settings.state.value.samsungPill)
        assertTrue(desk.settings.state.value.statusNotification)

        desk.now = 3_000_000
        desk.settings.update { it.copy(vacationDaysPerYear = 28) }
        desk.track()
        desk.sync(folder)
        phone.sync(folder, 3_000_100)
        assertEquals(28, phone.settings.state.value.vacationDaysPerYear)
        assertTrue(phone.settings.state.value.samsungPill)
        assertFalse(phone.settings.state.value.statusNotification)
    }

    @Test
    fun daysOffAndPointsSync() = runBlocking {
        val folder = MemoryFolder()
        val phone = Device("phone")
        val desk = Device("desk")
        phone.addEntry(8, 12, 2_000_000)
        phone.sync(folder)
        desk.track()
        desk.sync(folder, 2_000_100)

        desk.now = 3_000_000
        desk.repo.setDayType(day.plusDays(1), DayType.VACATION)
        desk.repo.setTasks(day, listOf(com.kevinrempel.worktime.data.DayTask(date = "", position = 0, text = "Measured the trap")))
        desk.track()
        desk.sync(folder)
        phone.sync(folder, 3_000_100)
        assertEquals(DayType.VACATION, phone.dao.daysOffF.value.single().type)
        assertEquals("Measured the trap", phone.dao.tasksF.value.single().text)
    }

    @Test
    fun signedInOnBothDevicesLeavesOneOpenEntry() = runBlocking {
        val folder = MemoryFolder()
        val phone = Device("phone")
        val desk = Device("desk")
        phone.now = 2_000_000
        phone.repo.signInAt(Place.OFFICE)
        phone.track()
        desk.now = 2_600_000
        desk.repo.signInAt(Place.HOME)
        desk.track()
        phone.sync(folder)
        desk.sync(folder)
        phone.sync(folder, 2_700_000)
        for (d in listOf(phone, desk)) {
            val open = d.sessions().filter { it.endTime == null }
            assertEquals(1, open.size)
            assertEquals(Place.HOME, open.single().placeId)
            assertEquals(2_600_000L, d.sessions().single { it.placeId == Place.OFFICE }.endTime)
        }
    }

    @Test
    fun unreadableFilesAreReportedNotFatal() = runBlocking {
        val folder = MemoryFolder()
        folder.files[SyncCodec.fileName("broken")] = "{not json"
        val phone = Device("phone")
        phone.addEntry(8, 12, 2_000_000)
        val r = phone.sync(folder)
        assertEquals(listOf(SyncCodec.fileName("broken")), r.unreadable)
        assertNull(r.devices.firstOrNull())
    }

    /** Phone and desktop have the same entry, synced; returns it. */
    private suspend fun synced(folder: MemoryFolder, phone: Device, desk: Device): WorkSession {
        val s = phone.addEntry(8, 12, 2_000_000)
        phone.sync(folder)
        desk.track()
        desk.sync(folder, 2_000_100)
        return s
    }

    @Test
    fun editsOneAfterTheOtherAreNoConflict() = runBlocking {
        val folder = MemoryFolder()
        val phone = Device("phone")
        val desk = Device("desk")
        val s = synced(folder, phone, desk)
        desk.now = 3_000_000
        desk.repo.updateSession(s.copy(placeId = Place.HOME))
        desk.track()
        desk.sync(folder)
        phone.sync(folder, 3_000_100)
        // The phone changes it again, knowing the desktop's change.
        phone.now = 4_000_000
        phone.repo.updateSession(phone.sessions().single().copy(placeId = Place.LAB))
        phone.track()
        phone.sync(folder)
        desk.sync(folder, 4_000_100)
        assertEquals(Place.LAB, desk.sessions().single().placeId)
        assertTrue(phone.conflicts.all().isEmpty())
        assertTrue(desk.conflicts.all().isEmpty())
    }

    @Test
    fun editsOnBothSidesAreNotedAndCanBeTakenBack() = runBlocking {
        val folder = MemoryFolder()
        val phone = Device("phone")
        val desk = Device("desk")
        val s = synced(folder, phone, desk)
        phone.now = 3_000_000
        phone.repo.updateSession(s.copy(placeId = Place.HOME))
        phone.track()
        desk.now = 3_000_500
        desk.repo.updateSession(s.copy(placeId = Place.LAB))
        desk.track()
        desk.sync(folder)
        val r = phone.sync(folder, 4_000_000)
        assertEquals(1, r.newConflicts)
        val note = phone.conflicts.all().single()
        assertEquals("session:${s.id}", note.key)
        assertEquals("Device desk", note.keptBy)
        assertEquals("Device phone", note.lostBy)
        assertEquals(Place.LAB, (note.keptRecord as SessionRecord).session.placeId)
        assertEquals(Place.HOME, (note.lostRecord as SessionRecord).session.placeId)
        assertEquals(Place.LAB, phone.sessions().single().placeId)

        // Syncing again doesn't note it twice.
        assertEquals(0, phone.sync(folder, 4_000_100).newConflicts)
        assertEquals(1, phone.conflicts.all().size)

        // Take the phone's version back: it wins everywhere, as a new change.
        phone.now = 5_000_000
        assertTrue(phone.engine.takeBack(note))
        phone.track()
        assertTrue(phone.conflicts.all().isEmpty())
        phone.sync(folder)
        desk.sync(folder, 5_000_100)
        assertEquals(Place.HOME, phone.sessions().single().placeId)
        assertEquals(Place.HOME, desk.sessions().single().placeId)
        assertTrue(desk.conflicts.all().isEmpty())
    }

    @Test
    fun deletedOnOneSideChangedOnTheOtherIsNoted() = runBlocking {
        val folder = MemoryFolder()
        val phone = Device("phone")
        val desk = Device("desk")
        val s = synced(folder, phone, desk)
        phone.now = 3_000_000
        phone.repo.updateSession(s.copy(placeId = Place.HOME))
        phone.track()
        desk.now = 3_000_500
        desk.repo.deleteSession(s)
        desk.track()
        desk.sync(folder)
        phone.sync(folder, 4_000_000)
        val note = phone.conflicts.all().single()
        assertNull(note.keptRecord)
        assertEquals(Place.HOME, (note.lostRecord as SessionRecord).session.placeId)
        assertTrue(phone.sessions().isEmpty())
        // Taking it back brings the entry back, with its breaks.
        phone.now = 5_000_000
        assertTrue(phone.engine.takeBack(note))
        assertEquals(Place.HOME, phone.sessions().single().placeId)
    }

    @Test
    fun whatWasMadeOnTopOfWhatSurvivesARestart() = runBlocking {
        val folder = MemoryFolder()
        val phone = Device("phone")
        val desk = Device("desk")
        val s = synced(folder, phone, desk)
        desk.now = 3_000_000
        desk.repo.updateSession(s.copy(placeId = Place.HOME))
        desk.track()
        desk.sync(folder)
        phone.sync(folder, 3_000_100)
        // The phone app restarts: a new tracker reads the saved file.
        phone.tracker = SyncTracker({ phone.metaFile }, { phone.metaFile = it })
        phone.now = 4_000_000
        phone.repo.updateSession(phone.sessions().single().copy(placeId = Place.LAB))
        phone.track()
        phone.sync(folder)
        desk.sync(folder, 4_000_100)
        assertTrue(desk.conflicts.all().isEmpty())
        assertEquals(Place.LAB, desk.sessions().single().placeId)
    }
}
