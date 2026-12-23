package com.kevinrempel.worktime.export

import android.content.Context
import android.net.Uri
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class ExportKind(val fileSuffix: String) {
    /** One row per day, with hours per place. */
    DAILY("days"),
    /** One row per entry, with its place. */
    SESSIONS("entries"),
}

/**
 * CSV files for Excel. Column names, day types and holiday names stay English in every app
 * language, so the files look the same for everyone; place names are written as typed.
 */
object CsvExport {
    private val dateFmt = DateTimeFormatter.ISO_LOCAL_DATE
    private val weekdayFmt = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)

    fun fileName(month: YearMonth, kind: ExportKind) = "worktime_${month}_${kind.fileSuffix}.csv"

    private fun typeLabel(snap: Snapshot, d: java.time.LocalDate): String = when (snap.dayType(d)) {
        DayType.WORK -> "Work"
        DayType.VACATION -> "Vacation"
        DayType.SICK -> "Sick"
        DayType.OVERTIME_OFF -> "Overtime off"
        DayType.HOLIDAY -> snap.holiday(d)?.english ?: "Holiday"
        DayType.COMPANY -> "Company day off"
    }

    fun build(snap: Snapshot, month: YearMonth, kind: ExportKind, now: Long): String {
        val german = snap.settings.csvGermanFormat
        val sep = if (german) ";" else ","
        fun hours(ms: Long): String {
            val s = String.format(Locale.ROOT, "%.2f", ms / 3_600_000.0)
            return if (german) s.replace('.', ',') else s
        }
        fun field(v: String): String =
            if (v.contains(sep) || v.contains('"') || v.contains('\n')) "\"" + v.replace("\"", "\"\"") + "\"" else v
        fun line(vararg v: String) = v.joinToString(sep) { field(it) }
        fun line(v: List<String>) = line(*v.toTypedArray())

        val rows = mutableListOf<String>()
        val days = (1..month.lengthOfMonth()).map { month.atDay(it) }
        when (kind) {
            ExportKind.DAILY -> {
                val monthByPlace = snap.byPlace(days, now)
                val places = snap.placesFor(monthByPlace)
                rows += line(
                    listOf("Date", "Weekday", "Day type", "Places", "First in", "Last out", "Break [min]", "Worked [h:mm]", "Worked [h]") +
                        places.map { "${it.name} [h]" } +
                        listOf("Target [h]", "Difference [h]", "What I did"),
                )
                var totalWorked = 0L
                var totalTarget = 0L
                for (d in days) {
                    val sessions = snap.sessionsOn(d)
                    val worked = snap.workedOn(d, now)
                    val target = snap.targetOn(d)
                    val bp = snap.byPlace(listOf(d), now)
                    totalWorked += worked
                    totalTarget += target
                    rows += line(
                        listOf(
                            dateFmt.format(d),
                            weekdayFmt.format(d),
                            typeLabel(snap, d),
                            snap.placesOn(d).joinToString(" + ") { it.name },
                            sessions.firstOrNull()?.let { fmtTime(it.startTime) } ?: "",
                            sessions.lastOrNull()?.let { s -> s.endTime?.let(::fmtTime) ?: "running" } ?: "",
                            (snap.breakOn(d, now) / 60_000).toString(),
                            fmtDur(worked),
                            hours(worked),
                        ) + places.map { hours(bp[it] ?: 0L) } + listOf(
                            hours(target),
                            hours(worked - target),
                            snap.notePoints(d).joinToString(" | "),
                        ),
                    )
                }
                rows += line(
                    listOf("Total", "", "", "", "", "", "", fmtDur(totalWorked), hours(totalWorked)) +
                        places.map { hours(monthByPlace[it] ?: 0L) } +
                        listOf(hours(totalTarget), hours(totalWorked - totalTarget), ""),
                )
            }
            ExportKind.SESSIONS -> {
                rows += line(
                    "Date", "Place", "Start", "End", "Break [min]", "Worked [h:mm]", "Worked [h]",
                    "Signed in with", "Signed out with",
                )
                fun tagName(uid: String?) = if (uid == null) "manual" else snap.tag(uid)?.name ?: "removed tag"
                for (d in days) for (s in snap.sessionsOn(d)) {
                    val worked = snap.worked(s, now)
                    rows += line(
                        dateFmt.format(d),
                        snap.placeOf(s).name,
                        fmtTime(s.startTime),
                        s.endTime?.let(::fmtTime) ?: "running",
                        (snap.breakTime(s, now) / 60_000).toString(),
                        fmtDur(worked),
                        hours(worked),
                        tagName(s.tagIn),
                        if (s.endTime != null) tagName(s.tagOut) else "",
                    )
                }
            }
        }
        return rows.joinToString("\r\n", postfix = "\r\n")
    }

    fun write(context: Context, uri: Uri, text: String) {
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())) // UTF-8 BOM so Excel reads umlauts
            out.write(text.toByteArray(Charsets.UTF_8))
        } ?: error("Could not open file")
    }
}
