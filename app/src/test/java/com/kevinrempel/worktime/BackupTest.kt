package com.kevinrempel.worktime

import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.BackupCodec
import com.kevinrempel.worktime.data.BackupException
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.NfcTag
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.TimeCalc
import com.kevinrempel.worktime.data.WorkRepository
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class BackupTest {
    private val day = LocalDate.of(2026, 11, 10)
    private var clock = TimeCalc.millisOf(day, LocalTime.of(8, 0))
    private fun at(h: Int, m: Int = 0) { clock = TimeCalc.millisOf(day, LocalTime.of(h, m)) }

    private fun newRepo(dao: FakeDao = FakeDao(), settings: FakeSettings = FakeSettings(
        AppSettings(listOf(360, 360, 360, 360, 360, 0, 0), day, 90, false, holidaysEnabled = false),
    )) = WorkRepository(dao, settings, clock = { clock })

    /** A phone with some history: two entries (one with a break), a tag, a custom place, a day off and a note. */
    private fun filled(): Pair<WorkRepository, FakeDao> = runBlocking {
        val dao = FakeDao()
        val repo = newRepo(dao)
        val meeting = repo.savePlace(Place(name = "Meeting", icon = "meeting", color = "rose", sideTrip = true))
        repo.saveTag("04:AA", "Desk", Place.OFFICE)
        at(8); repo.handleScan("04:AA")
        at(10); repo.startBreak()
        at(10, 30); repo.endBreak()
        at(12); repo.signInAt(meeting)
        at(13); repo.signInAt(meeting) // back to the office
        repo.setDayType(day.plusDays(1), DayType.VACATION)
        repo.setTasks(day, listOf(
            com.kevinrempel.worktime.data.DayTask(date = "", position = 0, text = "Planning", minutes = 60),
            com.kevinrempel.worktime.data.DayTask(date = "", position = 0, text = "Review", activityId = com.kevinrempel.worktime.data.Activity.MEETING),
        ))
        repo.ensureContract()
        repo.addCompanyDay("12-24")
        repo to dao
    }

    @Test fun roundTripKeepsEverything() = runBlocking {
        val (repo, _) = filled()
        val before = repo.exportBackup("3.1.0")
        val again = BackupCodec.decode(BackupCodec.encode(before))
        assertEquals(before, again)
        assertEquals(1, again.sessions.count { it.endTime == null }) // still signed in at the office
    }

    @Test fun restoreReplacesAllDataAndSettings() = runBlocking {
        val (source, _) = filled()
        val backup = BackupCodec.decode(BackupCodec.encode(source.exportBackup("3.1.0")))

        val dao = FakeDao()
        val settings = FakeSettings(AppSettings(listOf(480, 480, 480, 480, 480, 0, 0), day.minusDays(30), 0, true))
        val target = newRepo(dao, settings)
        target.saveTag("OLD", "Old tag", Place.HOME)
        at(7); target.signInAt(Place.LAB)

        target.restoreBackup(backup)

        val after = target.exportBackup("3.1.0")
        assertEquals(backup.copy(createdAt = after.createdAt), after)
        assertEquals(90, settings.state.value.startingBalanceMinutes)
        assertTrue(dao.tagsF.value.none { it.uid == "OLD" })
        // The restored data works as before: the next scan of the same tag signs out.
        at(16)
        assertTrue(target.handleScan("04:AA") is com.kevinrempel.worktime.data.ScanResult.SignedOut)
    }

    @Test fun rejectsOtherFiles() {
        expectFailure("not json at all")
        expectFailure("""{"format":"something-else","version":1}""")
    }

    @Test fun rejectsBackupsFromNewerApps() {
        val (repo, _) = filled()
        val json = JSONObject(BackupCodec.encode(runBlocking { repo.exportBackup("x") })).put("version", BackupCodec.VERSION + 1)
        val e = expectFailure(json.toString())
        assertTrue(e.message!!.contains("newer"))
    }

    @Test fun rejectsBreaksWithoutEntry() {
        val (repo, _) = filled()
        val json = JSONObject(BackupCodec.encode(runBlocking { repo.exportBackup("x") }))
        json.getJSONArray("breaks").getJSONObject(0).put("sessionId", 999_999)
        expectFailure(json.toString())
    }

    @Test fun olderFilesWithoutNewFieldsStillLoad() {
        val (repo, _) = filled()
        val json = JSONObject(BackupCodec.encode(runBlocking { repo.exportBackup("x") }))
        json.getJSONObject("settings").remove("samsungPill")
        json.getJSONArray("places").getJSONObject(0).remove("defaultKey")
        val d = BackupCodec.decode(json.toString())
        assertEquals(false, d.settings.samsungPill)
    }

    @Test fun restoreKeepsPlacesAndTagsTogether() = runBlocking {
        val (source, _) = filled()
        val backup = source.exportBackup("x")
        val dao = FakeDao()
        newRepo(dao).restoreBackup(backup)
        assertEquals(backup.places.map { it.id }.toSet(), dao.placesF.value.map { it.id }.toSet())
        assertEquals(NfcTag("04:AA", "Desk", backup.tags.single().createdAt, Place.OFFICE), dao.tagsF.value.single())
    }

    @Test fun readsBackupsOf31() {
        val start = TimeCalc.millisOf(LocalDate.of(2026, 1, 6), LocalTime.of(8, 0))
        val v1 = """
            {"format":"worktime-backup","version":1,"createdAt":0,"appVersion":"3.1.0",
             "settings":{"dailyTargetMinutes":[480,480,480,480,480,0,0],"trackingStart":"2026-01-07","startingBalanceMinutes":0},
             "places":[{"id":1,"name":"Office","icon":"office","color":"blue","sortOrder":0,"archived":false,"sideTrip":false,"defaultKey":"OFFICE"}],
             "tags":[],
             "sessions":[{"id":5,"startTime":$start,"endTime":${start + 3_600_000},"tagIn":null,"tagOut":null,"placeId":1,"returnPlaceId":null}],
             "breaks":[],"daysOff":[],
             "notes":[{"date":"2026-01-06","text":"Planning\n\nReview"}]}
        """.trimIndent()
        val d = BackupCodec.decode(v1)
        assertEquals(listOf("Planning", "Review"), d.tasks.map { it.text })
        assertEquals(listOf(1L, 2L), d.tasks.map { it.id })
        // The contract starts with the first entry, which is before the tracking start.
        assertEquals("2026-01-06", d.contracts.single().validFrom)
        assertEquals(listOf(480, 480, 480, 480, 480, 0, 0), d.contracts.single().dailyTargetMinutes)
        assertEquals(com.kevinrempel.worktime.data.Activity.DEFAULTS, d.activities)
    }

    private fun expectFailure(text: String): BackupException {
        try {
            BackupCodec.decode(text)
        } catch (e: BackupException) {
            return e
        }
        fail("should have been rejected")
        throw AssertionError()
    }
}
