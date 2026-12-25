package com.kevinrempel.worktime.desktop.ui

import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.GermanState
import com.kevinrempel.worktime.data.Holiday
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.ScanResult
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.desktop.Strings
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtTime
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/* Enum → text, the same as app/…/ui/Labels.kt but on the desktop's Strings. */

/** The built-in places get a translated name as long as nobody renamed them. */
fun placeName(p: Place): String = when {
    p.name == "?" && p.archived -> tr("place_unknown")
    !p.hasDefaultName -> p.name
    p.defaultKey == "OFFICE" -> tr("place_office")
    p.defaultKey == "HOME" -> tr("place_home")
    p.defaultKey == "LAB" -> tr("place_lab")
    else -> p.name
}

fun activityName(a: Activity): String = when {
    a.name == "?" && a.archived -> tr("act_unknown")
    !a.hasDefaultName -> a.name
    a.defaultKey == "WORK" -> tr("act_work")
    a.defaultKey == "MEETING" -> tr("act_meeting")
    a.defaultKey == "TRAVEL" -> tr("act_travel")
    else -> a.name
}

val Place.label: String get() = placeName(this)
val Activity.label: String get() = activityName(this)
val DayType.label: String get() = dayTypeLabel(this)

/** Enum name → resource key: GOOD_FRIDAY → hol_good_friday (same keys as the phone uses). */
fun holidayName(h: Holiday): String = tr(
    when (h) {
        Holiday.CHRISTMAS_2 -> "hol_christmas_2"
        else -> "hol_" + h.name.lowercase()
    },
)

fun dayTypeLabel(t: DayType): String = tr("daytype_" + t.name.lowercase())

fun stateName(st: GermanState?): String = if (st == null) tr("state_none") else tr("state_" + st.name.lowercase())

/** "Vacation", or the holiday's name ("Christmas Day"). */
fun typeLabel(s: Snapshot, d: LocalDate): String {
    val t = s.dayType(d)
    return if (t == DayType.HOLIDAY) s.holiday(d)?.let(::holidayName) ?: dayTypeLabel(t) else dayTypeLabel(t)
}

fun tagName(s: Snapshot, uid: String?): String =
    if (uid == null) tr("tag_manual") else s.tag(uid)?.name ?: tr("tag_removed")

/** Date format from a pattern text (e.g. "fmt_day"), so each language has its own word order. */
fun dateFmt(patternKey: String): DateTimeFormatter = DateTimeFormatter.ofPattern(tr(patternKey), Strings.locale)

fun weekdayShort(d: LocalDate): String = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Strings.locale).trimEnd('.').take(2)

/** The message after signing in, out or switching (the phone's Feedback.message). */
fun scanMessage(r: ScanResult): String = when (r) {
    is ScanResult.SignedIn -> tr("fb_signed_in", placeName(r.place))
    is ScanResult.SignedOut -> tr("fb_signed_out", fmtTime(r.at), fmtDur(r.workedToday))
    is ScanResult.Switched -> when {
        r.back && r.travel >= 60_000 -> tr("fb_back_travel", placeName(r.to), fmtDur(r.travel))
        r.back -> tr("fb_back", placeName(r.to), placeName(r.from), fmtDur(r.fromWorked))
        r.travel >= 60_000 -> tr("fb_switched_travel", placeName(r.to), fmtDur(r.travel))
        else -> tr("fb_switched", placeName(r.to), placeName(r.from), fmtDur(r.fromWorked))
    }
    is ScanResult.Unknown -> tr("fb_unknown_tag", r.uid)
    ScanResult.TooSoon -> tr("fb_too_soon")
    ScanResult.NotSignedIn -> tr("fb_not_signed_in")
}
