package com.kevinrempel.worktime.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.GermanState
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
    else -> p.name
}

/** The built-in activities get a translated name as long as nobody renamed them. */
fun Context.activityName(a: Activity): String = when {
    a.name == "?" && a.archived -> getString(R.string.act_unknown)
    !a.hasDefaultName -> a.name
    a.defaultKey == "WORK" -> getString(R.string.act_work)
    a.defaultKey == "MEETING" -> getString(R.string.act_meeting)
    a.defaultKey == "TRAVEL" -> getString(R.string.act_travel)
    else -> a.name
}

fun Context.holidayName(h: Holiday): String = getString(
    when (h) {
        Holiday.NEW_YEAR -> R.string.hol_new_year
        Holiday.EPIPHANY -> R.string.hol_epiphany
        Holiday.WOMENS_DAY -> R.string.hol_womens_day
        Holiday.GOOD_FRIDAY -> R.string.hol_good_friday
        Holiday.EASTER_SUNDAY -> R.string.hol_easter_sunday
        Holiday.EASTER_MONDAY -> R.string.hol_easter_monday
        Holiday.LABOUR_DAY -> R.string.hol_labour_day
        Holiday.LIBERATION_DAY -> R.string.hol_liberation_day
        Holiday.ASCENSION -> R.string.hol_ascension
        Holiday.WHIT_SUNDAY -> R.string.hol_whit_sunday
        Holiday.WHIT_MONDAY -> R.string.hol_whit_monday
        Holiday.CORPUS_CHRISTI -> R.string.hol_corpus_christi
        Holiday.ASSUMPTION -> R.string.hol_assumption
        Holiday.CHILDRENS_DAY -> R.string.hol_childrens_day
        Holiday.GERMAN_UNITY -> R.string.hol_german_unity
        Holiday.REFORMATION -> R.string.hol_reformation
        Holiday.ALL_SAINTS -> R.string.hol_all_saints
        Holiday.REPENTANCE -> R.string.hol_repentance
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
        DayType.OVERTIME_OFF -> R.string.daytype_overtime_off
        DayType.COMPANY -> R.string.daytype_company
    },
)

fun Context.stateName(st: GermanState?): String = if (st == null) getString(R.string.state_none) else getString(
    when (st) {
        GermanState.BW -> R.string.state_bw
        GermanState.BY -> R.string.state_by
        GermanState.BE -> R.string.state_be
        GermanState.BB -> R.string.state_bb
        GermanState.HB -> R.string.state_hb
        GermanState.HH -> R.string.state_hh
        GermanState.HE -> R.string.state_he
        GermanState.MV -> R.string.state_mv
        GermanState.NI -> R.string.state_ni
        GermanState.NW -> R.string.state_nw
        GermanState.RP -> R.string.state_rp
        GermanState.SL -> R.string.state_sl
        GermanState.SN -> R.string.state_sn
        GermanState.ST -> R.string.state_st
        GermanState.SH -> R.string.state_sh
        GermanState.TH -> R.string.state_th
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
