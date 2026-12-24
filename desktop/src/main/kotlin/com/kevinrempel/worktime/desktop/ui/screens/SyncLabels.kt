package com.kevinrempel.worktime.desktop.ui.screens

import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.CompanyDay
import com.kevinrempel.worktime.data.DayOff
import com.kevinrempel.worktime.data.HoursChange
import com.kevinrempel.worktime.data.NfcTag
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.data.TimeCalc
import com.kevinrempel.worktime.desktop.Strings
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.trn
import com.kevinrempel.worktime.desktop.ui.activityName
import com.kevinrempel.worktime.desktop.ui.dateFmt
import com.kevinrempel.worktime.desktop.ui.dayTypeLabel
import com.kevinrempel.worktime.desktop.ui.placeName
import com.kevinrempel.worktime.fmtTime
import com.kevinrempel.worktime.sync.ConflictNote
import com.kevinrempel.worktime.sync.SessionRecord
import com.kevinrempel.worktime.sync.SyncRecords
import com.kevinrempel.worktime.sync.TasksRecord
import java.time.LocalDate
import java.util.Locale

/* Texts for the list of changes that sync replaced (Backup view); the phone's ui/SyncLabels.kt. */

/** What the replaced change was about, e.g. "Entry · Tue, 23 Dec 2026" or "Places · Lab". */
fun conflictTitle(note: ConflictNote): String {
    val record = runCatching { note.keptRecord ?: note.lostRecord }.getOrNull()
    val day = dateFmt("fmt_day_title")
    fun date(iso: String) = runCatching { day.format(LocalDate.parse(iso)) }.getOrDefault(iso)
    val what = note.key.substringBefore(':')
    val arg = note.key.substringAfter(':', "")
    return when (what) {
        SyncRecords.SETTINGS -> tr("tab_settings")
        "session" -> tr("sy_what_entry") + ((record as? SessionRecord)?.let { " · " + day.format(TimeCalc.dateOf(it.session.startTime)) } ?: "")
        "dayoff" -> tr("sy_what_day_type") + " · " + date(arg)
        "tasks" -> tr("what_i_did") + " · " + date(arg)
        "hours" -> tr("set_hours_page") + " · " + tr("hours_from", date(arg))
        "place" -> tr("places_title") + ((record as? Place)?.let { " · " + placeName(it) } ?: "")
        "activity" -> tr("activities_title") + ((record as? Activity)?.let { " · " + activityName(it) } ?: "")
        "tag" -> tr("sy_what_tag") + ((record as? NfcTag)?.let { " · " + it.name } ?: "")
        "company" -> tr("daytype_company") + " · " +
            runCatching { dateFmt("fmt_day_month").format(CompanyDay(arg).day) }.getOrDefault(arg)
        else -> note.key
    }
}

/** One version of the record in a few words; "deleted" when there is none. */
fun conflictSummary(record: Any?, s: Snapshot?): String = when (record) {
    null -> tr("sy_deleted")
    is SessionRecord -> {
        val e = record.session
        val times = fmtTime(e.startTime) + "–" + (e.endTime?.let(::fmtTime) ?: "…")
        val place = s?.let { ", " + placeName(it.place(e.placeId)) } ?: ""
        val breaks = if (record.breaks.isEmpty()) "" else ", " + trn("sy_breaks", record.breaks.size, record.breaks.size)
        times + place + breaks
    }
    is DayOff -> dayTypeLabel(record.type)
    is TasksRecord -> record.tasks.joinToString("; ") { it.text }.ifEmpty { "–" }.let { if (it.length > 80) it.take(79) + "…" else it }
    is HoursChange -> {
        val minutes = record.dailyTargetMinutes.sum()
        val hours = if (minutes % 60 == 0) "${minutes / 60}" else String.format(Strings.locale, "%.1f", minutes / 60.0)
        tr("sy_hours_week", hours) +
            (record.vacationDays?.let { ", " + trn("sy_vacation_days", it, it) } ?: "")
    }
    is Place -> placeName(record) + if (record.archived) " (" + tr("sy_archived") + ")" else ""
    is Activity -> activityName(record) + if (record.archived) " (" + tr("sy_archived") + ")" else ""
    is NfcTag -> record.name + (s?.let { " → " + placeName(it.place(record.placeId)) } ?: "")
    is CompanyDay -> tr("daytype_company")
    else -> tr("sy_changed")
}

/** "Desktop, today 14:02". */
fun conflictWho(device: String, time: Long): String =
    String.format(Locale.ROOT, "%s, %s", device, whenText(time))

/** "today 17:30", "yesterday 09:12" or "19 Dec 2026 17:30". */
fun whenText(millis: Long): String {
    val d = TimeCalc.dateOf(millis)
    val today = LocalDate.now()
    val day = when (d) {
        today -> tr("today_lower")
        today.minusDays(1) -> tr("yesterday_lower")
        else -> dateFmt("fmt_day_month_year").format(d)
    }
    return "$day ${fmtTime(millis)}"
}
