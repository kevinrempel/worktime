package com.kevinrempel.worktime.export

import android.content.Context
import android.net.Uri
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class ExportKind(val label: String, val fileSuffix: String) {
    DAILY("One row per day (with Office / Home / Lab hours)", "days"),
    SESSIONS("One row per entry (with place)", "entries"),
}

object CsvExport {
    private val dateFmt = DateTimeFormatter.ISO_LOCAL_DATE
    private val weekdayFmt = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)

    fun fileName(month: YearMonth, kind: ExportKind) = "worktime_${month}_${kind.fileSuffix}.csv"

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

        val rows = mutableListOf<String>()
        val days = (1..month.lengthOfMonth()).map { month.atDay(it) }
        when (kind) {
            ExportKind.DAILY -> {
                rows += line(
                    "Date", "Weekday", "Day type", "Places", "First in", "Last out", "Break [min]",
                    "Worked [h:mm]", "Worked [h]", "Office [h]", "Home office [h]", "Lab [h]", "Target [h]", "Difference [h]", "Notes",
                )
                var totalWorked = 0L
                var totalTarget = 0L
                var totalOffice = 0L
                var totalHome = 0L
                var totalLab = 0L
                for (d in days) {
                    val sessions = snap.sessionsOn(d)
                    val worked = snap.workedOn(d, now)
                    val target = snap.targetOn(d)
                    val bp = snap.byPlace(listOf(d), now)
                    totalWorked += worked
                    totalTarget += target
                    totalOffice += bp.getValue(Place.OFFICE)
                    totalHome += bp.getValue(Place.HOME)
                    totalLab += bp.getValue(Place.LAB)
                    rows += line(
                        dateFmt.format(d),
                        weekdayFmt.format(d),
                        snap.typeLabel(d),
                        snap.placesOn(d).joinToString(" + ") { it.label },
                        sessions.firstOrNull()?.let { fmtTime(it.startTime) } ?: "",
                        sessions.lastOrNull()?.let { s -> s.endTime?.let(::fmtTime) ?: "running" } ?: "",
                        (snap.breakOn(d, now) / 60_000).toString(),
                        fmtDur(worked),
                        hours(worked),
                        hours(bp.getValue(Place.OFFICE)),
                        hours(bp.getValue(Place.HOME)),
                        hours(bp.getValue(Place.LAB)),
                        hours(target),
                        hours(worked - target),
                        sessions.map { it.note }.filter { it.isNotBlank() }.joinToString(" | "),
                    )
                }
                rows += line(
                    "Total", "", "", "", "", "", "", fmtDur(totalWorked), hours(totalWorked),
                    hours(totalOffice), hours(totalHome), hours(totalLab), hours(totalTarget), hours(totalWorked - totalTarget), "",
                )
            }
            ExportKind.SESSIONS -> {
                rows += line(
                    "Date", "Place", "Start", "End", "Break [min]", "Worked [h:mm]", "Worked [h]",
                    "Signed in with", "Signed out with", "Note",
                )
                for (d in days) for (s in snap.sessionsOn(d)) {
                    val worked = snap.worked(s, now)
                    rows += line(
                        dateFmt.format(d),
                        s.place.label,
                        fmtTime(s.startTime),
                        s.endTime?.let(::fmtTime) ?: "running",
                        (snap.breakTime(s, now) / 60_000).toString(),
                        fmtDur(worked),
                        hours(worked),
                        snap.tagName(s.tagIn),
                        if (s.endTime != null) snap.tagName(s.tagOut) else "",
                        s.note,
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
