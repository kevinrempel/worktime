package com.kevinrempel.worktime

import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.BackupCodec
import com.kevinrempel.worktime.data.SickLeave
import com.kevinrempel.worktime.data.SickProfile
import com.kevinrempel.worktime.data.BackupData
import com.kevinrempel.worktime.data.BackupException
import com.kevinrempel.worktime.data.BreakEntry
import com.kevinrempel.worktime.data.CompanyDay
import com.kevinrempel.worktime.data.DayOff
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.GermanState
import com.kevinrempel.worktime.data.HoursChange
import com.kevinrempel.worktime.data.Migration3To4Sql
import com.kevinrempel.worktime.data.NfcTag
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.WorkRepository
import com.kevinrempel.worktime.data.WorkSession
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONObject
import java.time.LocalDate
import java.time.MonthDay

class BackupTest {
    private val settings = AppSettings(
        dailyTargetMinutes = listOf(480, 480, 480, 480, 0, 0, 0),
        trackingStart = LocalDate.of(2026, 9, 1),
        startingBalanceMinutes = -75,
        csvGermanFormat = false,
        holidayState = GermanState.BY,
        overtimeOffDays = true,
        companyDaysOff = true,
        vacationDaysPerYear = 28,
        vacationCarryOver = true,
        vacationCarriedIn = -2,
        vacationCarryExpiry = MonthDay.of(3, 31),
        statusNotification = false,
        samsungPill = true,
        sickProfile = SickProfile("Eve Example", "office@example.org", "en"),
        sickLeave = SickLeave("2026-12-14", "2026-12-16", 1_765_600_000_000),
    )

    private fun sample() = BackupData(
        createdAt = 1_766_000_000_000,
        appVersion = "3.2",
        settings = settings,
        places = Place.DEFAULTS + Place(7, "Meeting room \"B\"", "meeting", "rose", 3, sideTrip = true),
        tags = listOf(NfcTag("04:A1", "Desk", 1_765_000_000_000, Place.OFFICE)),
        sessions = listOf(
            WorkSession(1, 1_765_100_000_000, 1_765_120_000_000, "04:A1", "04:A1", Place.OFFICE, null),
            WorkSession(2, 1_765_200_000_000, null, null, null, 7, Place.OFFICE),
        ),
        breaks = listOf(BreakEntry(1, 1, 1_765_110_000_000, 1_765_111_800_000)),
        daysOff = listOf(DayOff("2026-12-23", DayType.VACATION), DayOff("2026-12-28", DayType.OVERTIME_OFF), DayOff("2026-05-15", DayType.COMPANY)),
        tasks = listOf(
            DayTask(date = "2026-12-01", position = 0, text = "Ümlauts, \"quotes\"\nand ; separators", minutes = 90, activityId = Activity.MEETING),
            DayTask(date = "2026-12-01", position = 1, text = "No time"),
        ),
        activities = Activity.DEFAULTS + Activity(4, "Teaching", "school", "sand", 3, archived = true),
        hourChanges = listOf(
            HoursChange(validFrom = "2027-03-01", targets = "360,360,360,360,360,0,0"),
            HoursChange(validFrom = "2027-07-01", targets = "480,480,480,480,0,0,0", vacationDays = 24),
        ),
        companyDays = listOf(CompanyDay("12-24"), CompanyDay("12-31")),
    )

    /** Ids of auto-generated rows aren't kept for tasks and hour changes; compare without them. */
    private fun BackupData.normalized() = copy(tasks = tasks.map { it.copy(id = 0) }, hourChanges = hourChanges.map { it.copy(id = 0) })

    @Test fun roundTrip() {
        val d = sample()
        assertEquals(d.normalized(), BackupCodec.decode(BackupCodec.encode(d)).normalized())
    }

    @Test fun noCarryExpiryRoundTrips() {
        val d = sample().copy(settings = settings.copy(vacationCarryExpiry = null))
        assertEquals(null, BackupCodec.decode(BackupCodec.encode(d)).settings.vacationCarryExpiry)
    }

    @Test fun olderBackupsWithoutCarryOverStillLoad() {
        val json = JSONObject(BackupCodec.encode(sample()))
        val st = json.getJSONObject("settings")
        listOf("vacationCarryOver", "vacationCarriedIn", "vacationCarryExpiry", "companyDaysOff").forEach { st.remove(it) }
        json.remove("companyDays")
        val decoded = BackupCodec.decode(json.toString())
        assertEquals(emptyList<CompanyDay>(), decoded.companyDays)
        assertEquals(false, decoded.settings.companyDaysOff)
        val restored = decoded.settings
        assertEquals(false, restored.vacationCarryOver)
        assertEquals(0, restored.vacationCarriedIn)
        assertEquals(AppSettings.DEFAULT_CARRY_EXPIRY, restored.vacationCarryExpiry)
    }

    @Test fun sickLeaveSettingsRoundTripAndOldBackupsHaveNone() {
        val decoded = BackupCodec.decode(BackupCodec.encode(sample())).settings
        assertEquals(settings.sickProfile, decoded.sickProfile)
        assertEquals(settings.sickLeave, decoded.sickLeave)
        val json = JSONObject(BackupCodec.encode(sample()))
        json.getJSONObject("settings").apply { remove("sickProfile"); remove("sickLeave") }
        val old = BackupCodec.decode(json.toString()).settings
        assertEquals(SickProfile(), old.sickProfile)
        assertEquals(null, old.sickLeave)
        // Birth date and insurance number never go into a backup.
        val text = BackupCodec.encode(sample()).lowercase()
        assertEquals(false, "birth" in text || "insurance" in text)
    }

    @Test fun rejectsOtherFiles() {
        assertThrows(BackupException::class.java) { BackupCodec.decode("not json") }
        assertThrows(BackupException::class.java) { BackupCodec.decode("""{"format":"something-else","version":1}""") }
        val newer = BackupCodec.encode(sample()).replace("\"version\": 1", "\"version\": 99")
        val e = assertThrows(BackupException::class.java) { BackupCodec.decode(newer) }
        assertTrue(e.message!!.contains("newer"))
        val broken = BackupCodec.encode(sample()).replace("\"sessionId\": 1", "\"sessionId\": 42")
        assertThrows(BackupException::class.java) { BackupCodec.decode(broken) }
    }

    @Test fun restoreReplacesEverything() = runBlocking {
        val dao = FakeDao()
        val st = FakeSettings(AppSettings(listOf(360, 360, 360, 360, 360, 0, 0), LocalDate.of(2026, 1, 1), 0, true))
        val repo = WorkRepository(dao, st)
        repo.setTasks(LocalDate.of(2026, 1, 5), listOf(DayTask(date = "", position = 0, text = "old")))
        val d = BackupCodec.decode(BackupCodec.encode(sample()))
        repo.restoreBackup(d)
        assertEquals(settings, st.state.value)
        val again = repo.exportBackup("3.2").copy(createdAt = d.createdAt)
        assertEquals(d.normalized(), again.normalized())
    }

    @Test fun notesBecomePoints() {
        val t = Migration3To4Sql.notesToTasks("2026-11-10", "Aligned the beam\n\n  Group meeting \r\n\n")
        assertEquals(listOf("Aligned the beam", "Group meeting"), t.map { it.text })
        assertEquals(listOf(0, 1), t.map { it.position })
        assertTrue(t.all { it.minutes == null && it.activityId == Activity.WORK && it.date == "2026-11-10" })
        assertTrue(Migration3To4Sql.notesToTasks("2026-11-10", " \n").isEmpty())
    }
}
