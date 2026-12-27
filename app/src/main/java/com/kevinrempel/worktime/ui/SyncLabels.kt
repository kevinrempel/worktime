package com.kevinrempel.worktime.ui

import android.content.Context
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.CompanyDay
import com.kevinrempel.worktime.data.DayOff
import com.kevinrempel.worktime.data.HoursChange
import com.kevinrempel.worktime.data.NfcTag
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.data.TimeCalc
import com.kevinrempel.worktime.fmtTime
import com.kevinrempel.worktime.sync.ConflictNote
import com.kevinrempel.worktime.sync.SessionRecord
import com.kevinrempel.worktime.sync.SyncRecords
import com.kevinrempel.worktime.sync.TasksRecord
import java.time.LocalDate
import java.util.Locale

/* Texts for the list of changes that sync replaced (Settings › Backup). */

/** What the replaced change was about, e.g. "Entry · Tue, 23 Dec 2026" or "Places · Lab". */
fun Context.conflictTitle(note: ConflictNote): String {
    val record = runCatching { note.keptRecord ?: note.lostRecord }.getOrNull()
    val day = dateFmt(R.string.fmt_day_title)
    fun date(iso: String) = runCatching { day.format(LocalDate.parse(iso)) }.getOrDefault(iso)
    val what = note.key.substringBefore(':')
    val arg = note.key.substringAfter(':', "")
    return when (what) {
        SyncRecords.SETTINGS -> getString(R.string.tab_settings)
        "session" -> getString(R.string.sy_what_entry) + ((record as? SessionRecord)?.let { " · " + day.format(TimeCalc.dateOf(it.session.startTime)) } ?: "")
        "dayoff" -> getString(R.string.sy_what_day_type) + " · " + date(arg)
        "tasks" -> getString(R.string.what_i_did) + " · " + date(arg)
        "hours" -> getString(R.string.set_hours_page) + " · " + getString(R.string.hours_from, date(arg))
        "place" -> getString(R.string.places_title) + ((record as? Place)?.let { " · " + placeName(it) } ?: "")
        "activity" -> getString(R.string.activities_title) + ((record as? Activity)?.let { " · " + activityName(it) } ?: "")
        "tag" -> getString(R.string.sy_what_tag) + ((record as? NfcTag)?.let { " · " + it.name } ?: "")
        "company" -> getString(R.string.daytype_company) + " · " +
            runCatching { dateFmt(R.string.fmt_day_month).format(CompanyDay(arg).day) }.getOrDefault(arg)
        else -> note.key
    }
}

/** One version of the record in a few words; "deleted" when there is none. */
fun Context.conflictSummary(record: Any?, s: Snapshot?): String = when (record) {
    null -> getString(R.string.sy_deleted)
    is SessionRecord -> {
        val e = record.session
        val times = fmtTime(e.startTime) + "–" + (e.endTime?.let(::fmtTime) ?: "…")
        val place = s?.let { ", " + placeName(it.place(e.placeId)) } ?: ""
        val breaks = if (record.breaks.isEmpty()) "" else ", " + resources.getQuantityString(R.plurals.sy_breaks, record.breaks.size, record.breaks.size)
        times + place + breaks
    }
    is DayOff -> dayTypeLabel(record.type)
    is TasksRecord -> record.tasks.joinToString("; ") { it.text }.ifEmpty { "–" }.let { if (it.length > 80) it.take(79) + "…" else it }
    is HoursChange -> {
        val minutes = record.dailyTargetMinutes.sum()
        val hours = if (minutes % 60 == 0) "${minutes / 60}" else String.format(locale, "%.1f", minutes / 60.0)
        getString(R.string.sy_hours_week, hours) +
            (record.vacationDays?.let { ", " + resources.getQuantityString(R.plurals.sy_vacation_days, it, it) } ?: "")
    }
    is Place -> placeName(record) + if (record.archived) " (" + getString(R.string.sy_archived) + ")" else ""
    is Activity -> activityName(record) + if (record.archived) " (" + getString(R.string.sy_archived) + ")" else ""
    is NfcTag -> record.name + (s?.let { " → " + placeName(it.place(record.placeId)) } ?: "")
    is CompanyDay -> getString(R.string.daytype_company)
    else -> getString(R.string.sy_changed)
}

/** "Desktop, today 14:02". */
fun Context.conflictWho(device: String, time: Long): String =
    String.format(Locale.ROOT, "%s, %s", device, conflictWhen(time))

private fun Context.conflictWhen(millis: Long): String {
    val d = TimeCalc.dateOf(millis)
    val today = LocalDate.now()
    val day = when (d) {
        today -> getString(R.string.today_lower)
        today.minusDays(1) -> getString(R.string.yesterday_lower)
        else -> dateFmt(R.string.fmt_day_month_year).format(d)
    }
    return "$day ${fmtTime(millis)}"
}
