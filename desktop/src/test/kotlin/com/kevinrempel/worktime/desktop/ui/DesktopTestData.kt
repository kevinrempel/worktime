package com.kevinrempel.worktime.desktop.ui

import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.BackupData
import com.kevinrempel.worktime.data.BreakEntry
import com.kevinrempel.worktime.data.DayOff
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.GermanState
import com.kevinrempel.worktime.data.Holidays
import com.kevinrempel.worktime.data.HoursChange
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.WorkSession
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.mail.Mail
import com.kevinrempel.worktime.mail.SecretStore
import kotlinx.coroutines.runBlocking
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The desktop app for the UI tests: one per test run (it opens the database in the throwaway data
 * folder that desktop/build.gradle.kts sets), with a keyring in memory and a mail program that
 * only records. Same test data as the phone's instrumented tests (app/src/androidTest/.../TestData.kt).
 */
object TestDesktop {
    val mails = CopyOnWriteArrayList<Mail>()
    val secrets = MemorySecrets()
    val app: DesktopApp by lazy { DesktopApp(secrets) { mails += it; true } }
    val repo get() = app.repo
    val settings get() = app.settings.state.value

    val today: LocalDate = LocalDate.now()
    val year = today.year

    fun free(d: LocalDate) =
        d.dayOfWeek != DayOfWeek.SATURDAY && d.dayOfWeek != DayOfWeek.SUNDAY && d !in Holidays.of(GermanState.NI, d.year)

    private fun weekdays(from: LocalDate, n: Int): List<LocalDate> =
        generateSequence(from) { it.plusDays(1) }.filter(::free).take(n).toList()

    /** Vacation: 25 days last year (5 left), 10 days this year; 30 days a year. */
    val vacationLastYear = weekdays(LocalDate.of(year - 1, 8, 1), 25)
    val vacationThisYear = weekdays(LocalDate.of(year, 2, 1), 10)
    val taken get() = vacationThisYear.count { !it.isAfter(today) }
    val booked get() = vacationThisYear.size - taken

    /** The last 10 workdays before today (not 24/31 December: company days in a test). */
    val workDays: List<LocalDate> = generateSequence(today.minusDays(1)) { it.minusDays(1) }
        .filter { free(it) && it !in vacationThisYear && !(it.monthValue == 12 && it.dayOfMonth in listOf(24, 31)) }
        .take(10).toList().reversed()
    val taskDays = workDays.take(3)

    private fun ms(d: LocalDate, h: Int, m: Int) = d.atTime(h, m).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun data(): BackupData = BackupData(
        createdAt = 0, appVersion = "test",
        settings = AppSettings(
            dailyTargetMinutes = listOf(480, 480, 480, 480, 480, 0, 0),
            trackingStart = LocalDate.of(year - 1, 1, 1),
            startingBalanceMinutes = 0,
            csvGermanFormat = true,
            statusNotification = false,
        ),
        places = Place.DEFAULTS,
        tags = emptyList(),
        sessions = workDays.mapIndexed { i, d -> WorkSession(id = i + 1L, startTime = ms(d, 8, 0), endTime = ms(d, 16, 30), placeId = Place.OFFICE) },
        breaks = workDays.mapIndexed { i, d -> BreakEntry(id = i + 1L, sessionId = i + 1L, startTime = ms(d, 12, 0), endTime = ms(d, 12, 30)) },
        daysOff = (vacationLastYear + vacationThisYear).map { DayOff(it.toString(), DayType.VACATION) },
        tasks = taskDays.flatMap { d -> (0..1).map { p -> DayTask(date = d.toString(), position = p, text = "Seed task ${p + 1}", minutes = 60, activityId = Activity.WORK) } },
        activities = Activity.DEFAULTS,
        hourChanges = listOf(HoursChange(id = 1, validFrom = "$year-01-01", targets = "360,360,360,360,360,0,0")),
    )

    /** Replaces everything with [d], empties the keyring and the recorded mails, closes "back at work". */
    fun reset(d: BackupData = data()) {
        runBlocking { repo.restoreBackup(d) }
        secrets.clear()
        mails.clear()
        app.backAtWork.value = null
    }
}

class MemorySecrets : SecretStore {
    private val values = ConcurrentHashMap<String, String>()
    override fun get(key: String): String? = values[key]
    override fun set(key: String, value: String?) {
        if (value.isNullOrBlank()) values.remove(key) else values[key] = value
    }
    fun clear() = values.clear()
}
