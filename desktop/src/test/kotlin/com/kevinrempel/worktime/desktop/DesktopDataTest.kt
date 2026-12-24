package com.kevinrempel.worktime.desktop

import com.kevinrempel.worktime.data.BackupFolder
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.ScanResult
import com.kevinrempel.worktime.data.SettingsSource
import com.kevinrempel.worktime.data.WorkRepository
import com.kevinrempel.worktime.desktop.backup.FileSyncFolder
import com.kevinrempel.worktime.desktop.data.DesktopDatabase
import com.kevinrempel.worktime.desktop.data.DesktopPrefs
import com.kevinrempel.worktime.desktop.data.FileSettings
import com.kevinrempel.worktime.desktop.data.insertDefaultsIfEmpty
import com.kevinrempel.worktime.sync.SyncEngine
import com.kevinrempel.worktime.sync.SyncTracker
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalTime

/** The desktop's SQLite database and files, run through the same repository and sync as the phone. */
class DesktopDataTest {
    private val dir: File = Files.createTempDirectory("wt-desktop-test").toFile()
    private val open = mutableListOf<DesktopDatabase>()

    @After fun cleanUp() {
        open.forEach { it.close() }
        dir.deleteRecursively()
    }

    private class Device(val db: DesktopDatabase, val repo: WorkRepository, val engine: SyncEngine)

    private fun device(name: String): Device {
        val d = File(dir, name).apply { mkdirs() }
        val db = DesktopDatabase.open(File(d, "worktime.db")).also { open += it }
        runBlocking { db.insertDefaultsIfEmpty() }
        val settings: SettingsSource = FileSettings(File(d, "settings.json"))
        val repo = WorkRepository(db.dao(), settings, transaction = { block -> db.transaction(block) })
        val meta = File(d, "sync_meta.json")
        val tracker = SyncTracker({ if (meta.exists()) meta.readText() else null }, { meta.writeText(it) })
        return Device(db, repo, SyncEngine(repo, tracker, name, "Desktop $name"))
    }

    @Test fun newDatabaseHasDefaultsAndKeepsData() = runBlocking {
        val a = device("a")
        val s = a.repo.snapshotNow()
        assertEquals(Place.DEFAULTS.map { it.id }, s.places.map { it.id })
        assertEquals(3, s.activities.size)
        assertTrue(a.repo.signInAt(Place.OFFICE) is ScanResult.SignedIn)
        a.repo.startBreak()
        a.repo.endBreak()
        val today = LocalDate.now()
        a.repo.setTasks(today, listOf(DayTask(date = "", position = 0, text = "Write tests", minutes = 30)))
        a.repo.setDayType(today.plusDays(3), DayType.VACATION)
        a.db.close()
        open.remove(a.db)
        // Opened again: same data, defaults not added twice.
        val again = device("a").repo.snapshotNow()
        assertEquals(3, again.places.size)
        assertEquals(Place.OFFICE, again.openSession?.placeId)
        assertEquals(1, again.breaksOf(again.openSession!!).size)
        assertEquals(listOf("Write tests"), again.tasksOn(today).map { it.text })
        assertEquals(DayType.VACATION, again.dayType(today.plusDays(3)))
    }

    @Test fun restoreReplacesEverythingInOneTransaction() = runBlocking {
        val a = device("a")
        a.repo.addSession(LocalDate.now().minusDays(1), LocalTime.of(8, 0), LocalTime.of(16, 0), Place.HOME)
        val backup = a.repo.exportBackup("test")
        a.repo.addSession(LocalDate.now().minusDays(2), LocalTime.of(9, 0), LocalTime.of(10, 0), Place.LAB)
        assertEquals(2, a.repo.snapshotNow().sessions.size)
        a.repo.restoreBackup(backup)
        assertEquals(listOf(Place.HOME), a.repo.snapshotNow().sessions.map { it.placeId })
    }

    @Test fun twoDesktopsSyncThroughAFolder() = runBlocking {
        val folder = FileSyncFolder(File(dir, "Nextcloud").apply { mkdirs() })
        val a = device("a")
        val b = device("b")
        val day = LocalDate.now().minusDays(1)
        a.repo.addSession(day, LocalTime.of(8, 0), LocalTime.of(12, 0), Place.OFFICE)
        a.engine.sync(folder)
        val r = b.engine.sync(folder)
        assertTrue(r.changedHere)
        assertEquals(listOf("Desktop a"), r.devices)
        val onB = b.repo.snapshotNow().sessionsOn(day)
        assertEquals(1, onB.size)
        // A change on b goes back to a; nothing is duplicated.
        b.repo.updateSession(onB[0].copy(placeId = Place.HOME))
        b.engine.sync(folder)
        a.engine.sync(folder)
        assertEquals(listOf(Place.HOME), a.repo.snapshotNow().sessionsOn(day).map { it.placeId })
        assertFalse(a.engine.sync(folder).changedHere)
        assertTrue(File(dir, "Nextcloud").list()!!.all { it.startsWith("worktime-sync-") })
    }

    @Test fun backupFolderRules() {
        val names = (1..35).map { BackupFolder.fileName(it * 86_400_000L) } + listOf("notes.txt", "worktime-sync-abc.json")
        val drop = BackupFolder.toDelete(names.shuffled())
        assertEquals(5, drop.size)
        assertEquals(names.take(5).toSet(), drop.toSet()) // the oldest five, never other files
        val day = 24 * 3_600_000L
        assertFalse(BackupFolder.due(dirty = false, lastSuccess = 0L + 1000, now = 2000, signedIn = false))
        assertTrue(BackupFolder.due(dirty = false, lastSuccess = 0, now = day + 1, signedIn = false))
        assertFalse(BackupFolder.due(dirty = true, lastSuccess = 0, now = 3_600_000L, signedIn = true))
        assertTrue(BackupFolder.due(dirty = true, lastSuccess = 0, now = 3_600_000L, signedIn = false))
    }

    @Test fun settingsAndPrefsFilesRoundTrip() {
        val f = File(dir, "settings.json")
        val s = FileSettings(f)
        s.update { it.copy(vacationDaysPerYear = 27, dailyTargetMinutes = listOf(480, 480, 480, 480, 240, 0, 0)) }
        val again = FileSettings(f).state.value
        assertEquals(27, again.vacationDaysPerYear)
        assertEquals(1920 + 240, again.weeklyTargetMinutes)
        val p = DesktopPrefs(File(dir, "desktop.properties"))
        p.edit { put("backup.folder", "/home/x/Nextcloud/WorkTime"); put("sync.enabled", "true") }
        val p2 = DesktopPrefs(File(dir, "desktop.properties"))
        assertEquals("/home/x/Nextcloud/WorkTime", p2["backup.folder"])
        assertTrue(p2.bool("sync.enabled"))
        p2.edit { put("backup.folder", null) }
        assertNull(DesktopPrefs(File(dir, "desktop.properties"))["backup.folder"])
    }
}
