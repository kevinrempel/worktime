package com.kevinrempel.worktime.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Holiday
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.Snapshot
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/* Texts that depend on the app language. Usable from the UI and from notifications and the widget. */

val Context.locale: Locale get() = resources.configuration.locales[0]

/** The built-in places get a translated name as long as nobody renamed them. */
fun Context.placeName(p: Place): String = when {
    p.name == "?" && p.archived -> getString(R.string.place_unknown)
    !p.hasDefaultName -> p.name
    p.defaultKey == "OFFICE" -> getString(R.string.place_office)
    p.defaultKey == "HOME" -> getString(R.string.place_home)
    p.defaultKey == "LAB" -> getString(R.string.place_lab)
    p.defaultKey == "TRAVEL" -> getString(R.string.act_travel)
    else -> p.name
}

/** The built-in activities get a translated name as long as nobody renamed them. */
fun Context.activityName(a: Activity): String = when {
    a.name == "?" && a.archived -> getString(R.string.place_unknown)
    !a.hasDefaultName -> a.name
    a.defaultKey == "WORK" -> getString(R.string.act_work)
    a.defaultKey == "MEETING" -> getString(R.string.act_meeting)
    a.defaultKey == "TRAVEL" -> getString(R.string.act_travel)
    else -> a.name
}

fun Context.holidayName(h: Holiday): String = getString(
    when (h) {
        Holiday.NEW_YEAR -> R.string.hol_new_year
        Holiday.GOOD_FRIDAY -> R.string.hol_good_friday
        Holiday.EASTER_MONDAY -> R.string.hol_easter_monday
        Holiday.LABOUR_DAY -> R.string.hol_labour_day
        Holiday.ASCENSION -> R.string.hol_ascension
        Holiday.WHIT_MONDAY -> R.string.hol_whit_monday
        Holiday.GERMAN_UNITY -> R.string.hol_german_unity
        Holiday.REFORMATION -> R.string.hol_reformation
        Holiday.CHRISTMAS -> R.string.hol_christmas
        Holiday.CHRISTMAS_2 -> R.string.hol_christmas_2
    },
)

fun Context.dayTypeLabel(t: DayType): String = getString(
    when (t) {
        DayType.WORK -> R.string.daytype_work
        DayType.VACATION -> R.string.daytype_vacation
        DayType.SICK -> R.string.daytype_sick
        DayType.HOLIDAY -> R.string.daytype_holiday
        DayType.COMPANY -> R.string.daytype_company
    },
)

/** "Vacation", or the holiday's name ("Christmas Day"). */
fun Context.typeLabel(s: Snapshot, d: LocalDate): String {
    val t = s.dayType(d)
    return if (t == DayType.HOLIDAY) s.holiday(d)?.let { holidayName(it) } ?: dayTypeLabel(t) else dayTypeLabel(t)
}

fun Context.tagName(s: Snapshot, uid: String?): String =
    if (uid == null) getString(R.string.tag_manual) else s.tag(uid)?.name ?: getString(R.string.tag_removed)

/** Date format from a pattern string resource, so each language can have its own word order. */
fun Context.dateFmt(@StringRes pattern: Int): DateTimeFormatter = DateTimeFormatter.ofPattern(getString(pattern), locale)

fun Context.weekdayShort(d: LocalDate): String = d.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).trimEnd('.').take(2)

// ---- Compose shortcuts ----

@Composable fun Place.label(): String = LocalContext.current.placeName(this)

@Composable fun Activity.label(): String = LocalContext.current.activityName(this)

@Composable fun DayType.label(): String = LocalContext.current.dayTypeLabel(this)

@Composable fun rememberFmt(@StringRes pattern: Int): DateTimeFormatter {
    val ctx = LocalContext.current
    return remember(ctx.locale, pattern) { ctx.dateFmt(pattern) }
}
