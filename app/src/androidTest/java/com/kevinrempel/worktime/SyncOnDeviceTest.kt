package com.kevinrempel.worktime

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kevinrempel.worktime.data.DayOff
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.sync.ConflictLog
import com.kevinrempel.worktime.sync.SyncCodec
import com.kevinrempel.worktime.sync.SyncEngine
import com.kevinrempel.worktime.sync.SyncFolder
import com.kevinrempel.worktime.sync.SyncState
import com.kevinrempel.worktime.sync.SyncTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Two-way sync on the phone's real Room database (the JVM tests use a fake DAO): a simulated
 * desktop adds a day off, deletes a day's points and changes one the phone changed too. The
 * newer change wins, the other is noted and can be taken back. The folder is a plain directory
 * here; the document access to Nextcloud/Seafile (SafSyncFolder) is a manual test (TESTING.md).
 */
@RunWith(AndroidJUnit4::class)
class SyncOnDeviceTest {
    private class DirFolder(private val dir: File) : SyncFolder {
        override fun list() = dir.list()?.toList().orEmpty()
        override fun read(name: String) = File(dir, name).readText()
        override fun write(name: String, text: String) = File(dir, name).writeText(text)
    }

    private val ctx get() = TestData.context
    private lateinit var folder: DirFolder
    private lateinit var log: ConflictLog
    private lateinit var phone: SyncEngine

    private fun fileStore(name: String): Pair<() -> String?, (String) -> Unit> {
        val f = File(ctx.cacheDir, name).apply { delete() }
        return { if (f.exists()) f.readText() else null } to { t: String -> f.writeText(t) }
    }

    @Before
    fun setUp() {
        TestData.reset()
        val dir = File(ctx.cacheDir, "sync-test").apply { deleteRecursively(); mkdirs() }
        folder = DirFolder(dir)
        val (lm, sm) = fileStore("sync-test-meta.json")
        val (lc, sc) = fileStore("sync-test-conflicts.json")
        log = ConflictLog(lc, sc)
        phone = SyncEngine(TestData.repo, SyncTracker(lm, sm), "phonetest", "Test phone", "test", log)
    }

    private fun sync(now: Long) = runBlocking { withContext(Dispatchers.IO) { phone.sync(folder, now) } }

    @Test
    fun desktopChangesArrive_conflictIsNoted_andCanBeTakenBack() {
        val t0 = 1_800_000_000_000L
        sync(t0)
        val first = SyncCodec.decode(folder.read(phone.ownFile)).state
        assertEquals(10, first.data.sessions.size)
        assertEquals(6, first.data.tasks.size)

        val del = TestData.taskDays[0].toString()
        val conf = TestData.taskDays[1].toString()
        val kDel = "tasks:$del"
        val kConf = "tasks:$conf"

        // The phone changes a point, unknown to the desktop.
        runBlocking {
            TestData.repo.replaceAllWith { d -> d.copy(tasks = d.tasks.map { if (it.date == conf && it.position == 0) it.copy(text = "Phone edit") else it }) }
        }
        sync(t0 + 30_000)

        // The desktop, built on what it saw first: one new day off, one day's points deleted, the same point changed.
        val now = t0 + 60_000
        val newDay = TestData.today.plusDays(40).toString()
        val desk = SyncState(
            data = first.data.copy(
                daysOff = first.data.daysOff + DayOff(newDay, DayType.SICK),
                tasks = first.data.tasks.filter { it.date != del }.map { if (it.date == conf && it.position == 0) it.copy(text = "Desktop edit") else it },
            ),
            meta = first.meta - kDel + mapOf("dayoff:$newDay" to now, kConf to now),
            deleted = first.deleted + (kDel to now),
            base = first.base + mapOf(kDel to first.meta.getValue(kDel), kConf to first.meta.getValue(kConf)),
        )
        folder.write(SyncCodec.fileName("desktest"), SyncCodec.encode(desk, "desktest", "Test desktop", now))

        val r = sync(now + 1_000)
        assertEquals(listOf("Test desktop"), r.devices)
        assertTrue(r.changedHere)
        assertEquals(1, r.newConflicts)
        val d = runBlocking { TestData.repo.exportBackup("") }
        assertTrue("new day off", d.daysOff.any { it.date == newDay && it.type == DayType.SICK })
        assertTrue("deleted points gone", d.tasks.none { it.date == del })
        assertEquals("Desktop edit", d.tasks.first { it.date == conf && it.position == 0 }.text)
        assertEquals(1, log.all().size)
        assertEquals("Test desktop", log.all().single().keptBy)

        // Take back puts the phone's version back.
        assertTrue(runBlocking { phone.takeBack(log.all().single()) })
        val back = runBlocking { TestData.repo.exportBackup("") }
        assertEquals("Phone edit", back.tasks.first { it.date == conf && it.position == 0 }.text)
        assertTrue(log.all().isEmpty())
    }
}
