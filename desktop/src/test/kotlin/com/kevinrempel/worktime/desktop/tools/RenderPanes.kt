package com.kevinrempel.worktime.desktop.tools

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.HoursChange
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.TimeCalc
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.desktop.ui.Pane
import com.kevinrempel.worktime.desktop.ui.WorkTimeDesktopWith
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.nio.file.Files
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/**
 * Draws views to PNG files without a screen, with demo data in a throwaway data folder:
 *
 *   ./gradlew :desktop:renderPanes -Pout=/tmp/shots [-Ppanes=TODAY,WEEK] [-Plang=de] [-Pday=-3] [-Pheight=1400]
 *
 * One file per view (TODAY.png …), 1200×820 like the window at start. -Pday opens the day panel
 * on that day (days from today, or yyyy-MM-dd); -Pheight makes the images taller, to see a long
 * view without scrolling. Your own data is never used.
 */
fun main(args: Array<String>) {
    val out = File(args.getOrNull(0) ?: "build/shots").apply { mkdirs() }
    val panes = args.getOrNull(1)?.takeIf { it.isNotBlank() }?.split(',')?.map { Pane.valueOf(it.trim()) } ?: Pane.entries
    val day = args.getOrNull(2)?.takeIf { it.isNotBlank() }?.let { it.toLongOrNull()?.let(LocalDate.now()::plusDays) ?: LocalDate.parse(it) }
    val height = args.getOrNull(3)?.toIntOrNull() ?: 820
    System.setProperty("worktime.dataDir", Files.createTempDirectory("worktime-render").toString())
    val app = DesktopApp()
    runBlocking { fillDemo(app) }
    for (p in panes) {
        val bytes = ImageComposeScene(1200, height, Density(1f)) { WorkTimeDesktopWith(app, p, day) }.use { scene ->
            // A few frames so that flows and effects have settled.
            var t = 0L
            repeat(5) { scene.render(t); t += 100_000_000L; Thread.sleep(60) }
            scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes
        }
        File(out, "${p.name}.png").writeBytes(bytes)
        println("wrote ${File(out, "${p.name}.png")}")
    }
    System.exit(0)
}

/** Three weeks of entries, breaks, What I did, a vacation, a sick day, an hours change, a tag; signed in now. */
suspend fun fillDemo(app: DesktopApp) {
    val repo = app.repo
    val today = LocalDate.now()
    app.updateSettings { it.copy(trackingStart = today.minusDays(40), startingBalanceMinutes = 95, companyDaysOff = true, overtimeOffDays = true) }
    val snap0 = repo.snapshotNow()
    val places = snap0.activePlaces
    repo.saveHoursChange(HoursChange(validFrom = today.minusDays(30).toString(), targets = "480,480,480,480,360,0,0", vacationDays = 30))
    repo.savePlace(Place(name = "Meeting room", icon = "meeting", color = "orchid", sideTrip = true))
    repo.savePlace(Place(name = "Old lab", icon = "biotech", color = "sky", archived = true))
    repo.saveTag("04:A2:1B:7C", "Desk", Place.OFFICE)
    repo.saveTag("04:11:22:33", "Kitchen table", Place.HOME)
    for (back in 21 downTo 1) {
        val d = today.minusDays(back.toLong())
        if (d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY) continue
        when (back) {
            9 -> { repo.setDayType(d, DayType.VACATION); continue }
            12 -> { repo.setDayType(d, DayType.SICK); continue }
        }
        val p = places[back % places.size]
        repo.addSession(d, LocalTime.of(8, back % 4 * 10), LocalTime.of(12, 15), p.id)
        repo.addSession(d, LocalTime.of(12, 50), LocalTime.of(16, 30 + back % 3 * 10), places[(back + 1) % places.size].id)
        val acts = repo.snapshotNow().activeActivities
        repo.setTasks(d, listOf(
            DayTask(date = d.toString(), position = 0, text = "Reviewed measurement script", minutes = 90, activityId = acts[0].id),
            DayTask(date = d.toString(), position = 1, text = "Group meeting", minutes = 60, activityId = acts[1 % acts.size].id),
            DayTask(date = d.toString(), position = 2, text = "Emails", activityId = acts[0].id),
        ))
    }
    // Next week's vacation, so "next day off" has something to show.
    repo.bookDays((1..3).map { today.plusDays(7L + it) }.filter { it.dayOfWeek.value < 6 }, DayType.VACATION)
    // Today: signed in since 08:05 with a finished break.
    val start = TimeCalc.millisOf(today, LocalTime.of(8, 5))
    if (System.currentTimeMillis() > start + 3_600_000L) {
        repo.addSession(today, LocalTime.of(8, 5), LocalTime.of(8, 6), Place.OFFICE)
        val s = repo.snapshotNow().sessionsOn(today).last()
        repo.updateSession(s.copy(endTime = null))
        repo.addBreak(s.id, start + 3_600_000L, start + 3_600_000L + 20 * 60_000L)
    } else {
        repo.signInAt(Place.OFFICE)
    }
    repo.setTasks(today, listOf(DayTask(date = today.toString(), position = 0, text = "Desktop app", minutes = 120)))
}
