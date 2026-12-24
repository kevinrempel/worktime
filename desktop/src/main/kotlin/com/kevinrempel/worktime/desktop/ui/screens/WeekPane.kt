package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.ui.ActivityTotals
import com.kevinrempel.worktime.desktop.ui.DateField
import com.kevinrempel.worktime.desktop.ui.Navigator
import com.kevinrempel.worktime.desktop.ui.PaneScaffold
import com.kevinrempel.worktime.desktop.ui.PeriodNav
import com.kevinrempel.worktime.desktop.ui.WidthAware
import com.kevinrempel.worktime.desktop.ui.PlaceTotals
import com.kevinrempel.worktime.desktop.ui.TaskPoints
import com.kevinrempel.worktime.desktop.ui.TextAction
import com.kevinrempel.worktime.desktop.ui.WeekBars
import com.kevinrempel.worktime.desktop.ui.WtCard
import com.kevinrempel.worktime.desktop.ui.dateFmt
import com.kevinrempel.worktime.desktop.ui.dayTypeColors
import com.kevinrempel.worktime.desktop.ui.diffColor
import com.kevinrempel.worktime.desktop.ui.typeLabel
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtSigned
import com.kevinrempel.worktime.ui.wt
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.IsoFields

private val dayCol = 140.dp
private val typeCol = 130.dp
private val numCol = 92.dp

/** The Week view: totals, bars, places and activities of a week, and every day of it with its What I did. */
@Composable
fun WeekPane(app: DesktopApp, nav: Navigator) {
    val snap by app.snapshot.collectAsState()
    val now by app.now.collectAsState()
    val today = LocalDate.now()
    val thisMonday = today.with(DayOfWeek.MONDAY)
    var monday by remember { mutableStateOf(thisMonday) }
    var booking by remember { mutableStateOf(false) }
    val s = snap ?: return
    val days = (0L..6L).map { monday.plusDays(it) }

    if (booking) {
        // Start on the shown week when it lies ahead, else on the next free workday.
        val start = s.firstBookableDay(maxOf(today, monday.minusDays(1)))
        BookDaysDialog(app, s, start, start) { booking = false }
    }

    PaneScaffold(
        tr("tab_week"),
        actions = {
            TextAction(tr("book_title"), { booking = true }, icon = Icons.Filled.Add)
            Spacer(Modifier.width(8.dp))
            DateField(monday, { monday = it.with(DayOfWeek.MONDAY) })
        },
    ) {
        PeriodNav(
            tr("week_n_year", monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR), monday.get(IsoFields.WEEK_BASED_YEAR)) + " · " + rangeText(monday, monday.plusDays(6)),
            { monday = monday.minusWeeks(1) }, { monday = monday.plusWeeks(1) },
            if (monday != thisMonday) ({ monday = thisMonday }) else null,
        )
        WidthAware { wide ->
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(3f)) { WeekSummary(s, days, today, now, nav) }
                        Column(Modifier.weight(2f)) { WeekTiles(s, today, stacked = true) }
                    }
                } else {
                    WeekSummary(s, days, today, now, nav)
                    WeekTiles(s, today)
                }
                WeekDays(app, s, monday, days, today, now, nav, wide)
            }
        }
    }
}

@Composable
private fun WeekSummary(s: Snapshot, days: List<LocalDate>, today: LocalDate, now: Long, nav: Navigator) {
    val worked = days.sumOf { s.workedOn(it, now) }
    val target = days.sumOf { s.targetOn(it) }
    val targetSoFar = days.filter { !it.isAfter(today) }.sumOf { s.targetOn(it) }
    val byPlace = s.byPlace(days, now)
    WtCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Text(tr("week_worked"), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(fmtDur(worked), fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold, color = wt.ink)
                Text("  " + tr("of_h", fmtDur(target)), fontSize = 14.sp, color = wt.ink2, modifier = Modifier.padding(bottom = 5.dp).weight(1f))
                // Past weeks: against the whole target. This week: against the target up to today.
                val diff = worked - targetSoFar
                Text(fmtSigned(diff), color = diffColor(diff), fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 5.dp))
            }
            Spacer(Modifier.height(14.dp))
            WeekBars(s, days, today, now, nav::openDay, height = 110.dp)
            Spacer(Modifier.height(14.dp))
            PlaceTotals(s.placesFor(byPlace).filter { (byPlace[it] ?: 0L) > 0 || !it.archived }, byPlace)
            val byActivity = s.byActivity(days)
            if (byActivity.isNotEmpty()) {
                HorizontalDivider(color = wt.line, modifier = Modifier.padding(vertical = 10.dp))
                ActivityTotals(byActivity)
            }
        }
    }
}

/** Saturday and Sunday without work or notes share one row ("Sat 19 – Sun 20 · Weekend"). */
private fun groupDays(s: Snapshot, days: List<LocalDate>, now: Long): List<List<LocalDate>> {
    fun empty(d: LocalDate) = s.workedOn(d, now) == 0L && s.notePoints(d).isEmpty() && s.targetOn(d) == 0L && s.dayType(d) == DayType.WORK
    val sat = days[5]
    val sun = days[6]
    return if (empty(sat) && empty(sun)) days.take(5).map { listOf(it) } + listOf(listOf(sat, sun))
    else days.map { listOf(it) }
}

@Composable
private fun WeekDays(app: DesktopApp, s: Snapshot, monday: LocalDate, days: List<LocalDate>, today: LocalDate, now: Long, nav: Navigator, wide: Boolean) {
    val clipboard = LocalClipboardManager.current
    WtCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp)) {
                Text(tr("what_i_did_week"), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                TextAction(tr("copy"), {
                    clipboard.setText(AnnotatedString(weekText(s, monday, now)))
                    app.message(tr("copied"))
                }, icon = Icons.Filled.ContentCopy)
            }
            Row(Modifier.padding(horizontal = 8.dp).padding(bottom = 4.dp)) {
                if (wide) Header("", dayCol) else Spacer(Modifier.weight(1f))
                if (wide) Header("", typeCol)
                Header(tr("day_worked"), numCol, TextAlign.End)
                Header(tr("day_target"), numCol, TextAlign.End)
                Header(tr("day_difference"), numCol, TextAlign.End)
            }
            groupDays(s, days, now).forEachIndexed { i, group ->
                if (i > 0) HorizontalDivider(color = wt.line, modifier = Modifier.padding(horizontal = 8.dp))
                WeekDayRow(s, group, today, now, nav, wide)
            }
        }
    }
}

@Composable
private fun Header(text: String, width: androidx.compose.ui.unit.Dp, align: TextAlign = TextAlign.Start) {
    Text(text, color = wt.ink2, fontSize = 11.5.sp, textAlign = align, maxLines = 1, modifier = Modifier.width(width))
}

/** One day: date, type, worked, target, difference and What I did; below [wide] the type and points go under the numbers. */
@Composable
private fun WeekDayRow(s: Snapshot, group: List<LocalDate>, today: LocalDate, now: Long, nav: Navigator, wide: Boolean) {
    val dayFmt = dateFmt("fmt_weekday_day")
    val d = group.first()
    val rowMod = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
        .background(if (nav.day == d) wt.bg else wt.card).clickable { nav.openDay(d) }.padding(horizontal = 8.dp, vertical = 10.dp)
    if (group.size > 1) {
        Text(
            dayFmt.format(group.first()) + " – " + dayFmt.format(group.last()) + " · " + tr("weekend"),
            color = wt.ink2, fontSize = 13.5.sp, modifier = rowMod,
        )
        return
    }
    val w = s.workedOn(d, now)
    val t = s.targetOn(d)
    val type = s.dayType(d)
    val future = d.isAfter(today)
    val dayText: @Composable (Modifier) -> Unit = { m ->
        Text(
            dayFmt.format(d) + if (d == today) " · " + tr("today_lc") else "",
            color = if (d == today) wt.accentInk else wt.ink, fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 1,
            modifier = m,
        )
    }
    val typePill: @Composable () -> Unit = {
        if (type != DayType.WORK) {
            val (bg, fg) = dayTypeColors(type)
            Text(
                typeLabel(s, d), color = fg, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(bg).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
    val points: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            val tasks = s.tasksOn(d)
            if (tasks.isNotEmpty()) TaskPoints(tasks, s)
            else if (!future && (w > 0 || t > 0)) Text(tr("no_notes"), color = wt.ink2, fontSize = 13.sp)
        }
    }
    if (!wide) {
        Column(rowMod, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row { dayText(Modifier.weight(1f)); Numbers(w, t, d, today, future) }
            typePill()
            points(Modifier.fillMaxWidth())
        }
        return
    }
    Row(rowMod) {
        dayText(Modifier.width(dayCol))
        Box(Modifier.width(typeCol)) { typePill() }
        Numbers(w, t, d, today, future)
        points(Modifier.weight(1f).padding(start = 20.dp))
    }
}

/** Worked, target and difference of day [d], in three right-aligned columns. */
@Composable
private fun Numbers(w: Long, t: Long, d: LocalDate, today: LocalDate, future: Boolean) {
    val show = w > 0 || (t > 0 && !future)
    Text(if (show) fmtDur(w) else "", color = wt.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.End, modifier = Modifier.width(numCol))
    Text(if (t > 0) fmtDur(t) else "", color = wt.ink2, fontSize = 14.sp, textAlign = TextAlign.End, modifier = Modifier.width(numCol))
    Box(Modifier.width(numCol), contentAlignment = Alignment.CenterEnd) {
        if (show) when {
            d == today -> Text(tr("so_far"), color = wt.ink2, fontSize = 12.sp)
            t == 0L -> Text(tr("overtime_badge", fmtDur(w)), color = wt.pos, fontSize = 12.sp, maxLines = 1)
            else -> Text(if (w == t) "±0:00" else fmtSigned(w - t), color = diffColor(w - t), fontSize = 12.sp)
        }
    }
}

/** The week as plain text for a weekly report. */
private fun weekText(s: Snapshot, monday: LocalDate, now: Long): String {
    val dayFmt = dateFmt("fmt_weekday_day")
    val days = (0L..6L).map { monday.plusDays(it) }
    val sb = StringBuilder()
    sb.append(tr("week_n", monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)))
        .append(" (").append(rangeText(monday, monday.plusDays(6))).append(")\n")
    sb.append(tr("week_copy_total", fmtDur(days.sumOf { s.workedOn(it, now) }))).append('\n')
    for (d in days) {
        val points = s.notePoints(d)
        val w = s.workedOn(d, now)
        if (points.isEmpty() && w == 0L) continue
        sb.append('\n').append(dayFmt.format(d))
        if (w > 0) sb.append(" (").append(fmtDur(w)).append(" h)")
        sb.append('\n')
        points.forEach { sb.append("- ").append(it).append('\n') }
    }
    return sb.toString().trimEnd() + "\n"
}
