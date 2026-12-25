package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.data.TaskTotal
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.desktop.Strings
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.ui.Hint
import com.kevinrempel.worktime.desktop.ui.Navigator
import com.kevinrempel.worktime.desktop.ui.PaneScaffold
import com.kevinrempel.worktime.desktop.ui.PeriodNav
import com.kevinrempel.worktime.desktop.ui.SectionLabel
import com.kevinrempel.worktime.desktop.ui.WidthAware
import com.kevinrempel.worktime.desktop.ui.WtCard
import com.kevinrempel.worktime.desktop.ui.dateFmt
import com.kevinrempel.worktime.desktop.ui.label
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.ui.solid
import com.kevinrempel.worktime.ui.wt
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle

/** Sort order of the task table. */
private enum class TaskSort(val key: String) { TIME("dt_stats_col_time"), DAYS("dt_stats_col_days"), NAME("dt_stats_col_task"), LAST("dt_stats_col_last") }

/**
 * Statistics (desktop only) for a year or one of its months: worked time, how much of it is in
 * What I did points, time and days per place, per activity, and per task (points with the same
 * text added up). Clicking a task's last day opens it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatisticsPane(app: DesktopApp, nav: Navigator) {
    val snap by app.snapshot.collectAsState()
    val now by app.now.collectAsState()
    val s = snap ?: return
    val today = LocalDate.now()
    var year by remember { mutableStateOf(today.year) }
    var month by remember { mutableStateOf<Int?>(null) } // null = whole year
    val dates = (month?.let { listOf(it) } ?: (1..12).toList()).flatMap { m ->
        YearMonth.of(year, m).let { ym -> (1..ym.lengthOfMonth()).map(ym::atDay) }
    }.filter { !it.isAfter(today) }

    PaneScaffold(tr("dt_stats_title")) {
        PeriodNav(year.toString(), { year-- }, { year++ }, if (year != today.year) ({ year = today.year; month = null }) else null, nextEnabled = year < today.year)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(tr("dt_stats_whole_year"), month == null) { month = null }
            for (m in 1..12) {
                val future = YearMonth.of(year, m).atDay(1).isAfter(today)
                if (!future) Chip(Month.of(m).getDisplayName(TextStyle.SHORT, Strings.locale), month == m) { month = m }
            }
        }
        val worked = dates.sumOf { s.workedOn(it, now) }
        if (worked == 0L) {
            Hint(tr("dt_stats_none"))
            return@PaneScaffold
        }
        val daysWorked = dates.count { s.workedOn(it, now) > 0 }
        val unassigned = s.unassigned(dates, now)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(tr("day_worked"), fmtDur(worked) + " h", Modifier.weight(1f))
            Tile(tr("dt_stats_days"), daysWorked.toString(), Modifier.weight(1f))
            Tile(tr("dt_stats_per_day"), fmtDur(worked / daysWorked.coerceAtLeast(1)) + " h", Modifier.weight(1f))
            Tile(tr("dt_stats_assigned"), "${100 * (worked - unassigned) / worked} %", Modifier.weight(1f))
        }
        WidthAware { wide ->
            val places = @Composable { m: Modifier -> PlaceCard(s, dates, now, worked, m) }
            val activities = @Composable { m: Modifier -> ActivityCard(s, dates, worked, unassigned, m) }
            if (wide) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { places(Modifier.weight(1f)); activities(Modifier.weight(1f)) }
            else Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { places(Modifier.fillMaxWidth()); activities(Modifier.fillMaxWidth()) }
        }
        TaskTable(s, s.byTask(dates), worked, nav)
        Hint(tr("dt_stats_hint"))
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick, label = { Text(text) },
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = wt.lav, selectedLabelColor = wt.onLav),
    )
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier) {
    WtCard(modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(label, color = wt.ink2, fontSize = 13.sp)
            Text(value, color = wt.ink, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** A row with a name, a share bar and the numbers on the right. */
@Composable
private fun Bar(name: String, color: Color, ms: Long, total: Long, extra: String = "") {
    val share = if (total > 0) ms.toFloat() / total else 0f
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(8.dp))
            Text(name, color = wt.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(fmtDur(ms) + " h" + extra + " · " + Math.round(share * 100) + " %", color = wt.ink2, fontSize = 13.sp)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(wt.card2)) {
            Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(color))
        }
    }
}

@Composable
private fun PlaceCard(s: Snapshot, dates: List<LocalDate>, now: Long, worked: Long, modifier: Modifier) {
    val byPlace = s.byPlace(dates, now).filterValues { it > 0 }.entries.sortedByDescending { it.value }
    val days = s.placeDays(dates, now)
    WtCard(modifier) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("dt_stats_by_place"), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            for ((p, ms) in byPlace) {
                val n = days[p.id] ?: 0
                Bar(p.label, p.solid(), ms, worked, " · " + tr("dt_stats_n_days", n))
            }
        }
    }
}

@Composable
private fun ActivityCard(s: Snapshot, dates: List<LocalDate>, worked: Long, unassigned: Long, modifier: Modifier) {
    val byActivity = s.byActivity(dates).entries.sortedByDescending { it.value }
    WtCard(modifier) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("dt_stats_by_activity"), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            for ((a, ms) in byActivity) Bar(a.label, a.solid(), ms, worked)
            if (unassigned > 0) Bar(tr("dt_stats_unassigned"), wt.travel, unassigned, worked)
        }
    }
}

private const val MAX_TASKS = 200

@Composable
private fun TaskTable(s: Snapshot, tasks: List<TaskTotal>, worked: Long, nav: Navigator) {
    var filter by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(TaskSort.TIME) }
    val shown = tasks.filter { filter.isBlank() || filter.trim().lowercase() in it.text.lowercase() }.let { l ->
        when (sort) {
            TaskSort.TIME -> l
            TaskSort.DAYS -> l.sortedByDescending { it.days }
            TaskSort.NAME -> l.sortedBy { it.text.lowercase() }
            TaskSort.LAST -> l.sortedByDescending { it.last }
        }
    }
    val dayFmt = dateFmt("fmt_day_month_year")
    WtCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("dt_stats_by_task") + " · ${tasks.size}", color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                OutlinedTextField(filter, { filter = it }, singleLine = true, placeholder = { Text(tr("dt_stats_filter")) }, modifier = Modifier.width(240.dp))
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.padding(vertical = 6.dp)) {
                Header(TaskSort.NAME, sort, Modifier.weight(1f)) { sort = it }
                Header(TaskSort.DAYS, sort, Modifier.width(70.dp), TextAlign.End) { sort = it }
                Header(TaskSort.TIME, sort, Modifier.width(90.dp), TextAlign.End) { sort = it }
                Text(tr("dt_stats_col_share"), color = wt.ink2, fontSize = 12.sp, textAlign = TextAlign.End, modifier = Modifier.width(70.dp))
                Header(TaskSort.LAST, sort, Modifier.width(140.dp), TextAlign.End) { sort = it }
            }
            HorizontalDivider(color = wt.line)
            for (t in shown.take(MAX_TASKS)) {
                Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    val a = s.activity(t.activityId)
                    Box(Modifier.size(8.dp).clip(CircleShape).background(a.solid()))
                    Spacer(Modifier.width(8.dp))
                    Text(t.text, color = wt.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Num(t.days.toString(), 70.dp)
                    Num(if (t.millis > 0) fmtDur(t.millis) else "–", 90.dp)
                    Num(if (t.millis > 0 && worked > 0) "${Math.round(100.0 * t.millis / worked)} %" else "", 70.dp)
                    Text(
                        dayFmt.format(t.last), color = wt.accentInk, fontSize = 13.sp, textAlign = TextAlign.End,
                        modifier = Modifier.width(140.dp).clickable { nav.openDay(t.last) },
                    )
                }
            }
            if (shown.size > MAX_TASKS) Hint(tr("dt_stats_more", shown.size - MAX_TASKS))
        }
    }
}

@Composable
private fun Header(col: TaskSort, sort: TaskSort, modifier: Modifier, align: TextAlign = TextAlign.Start, onSort: (TaskSort) -> Unit) {
    Text(
        tr(col.key) + if (col == sort) " ▾" else "",
        color = if (col == sort) wt.ink else wt.ink2, fontSize = 12.sp, fontWeight = if (col == sort) FontWeight.Medium else FontWeight.Normal,
        textAlign = align, modifier = modifier.clickable { onSort(col) },
    )
}

@Composable
private fun Num(text: String, width: Dp) {
    Text(text, color = wt.ink, fontSize = 13.5.sp, textAlign = TextAlign.End, modifier = Modifier.width(width))
}
