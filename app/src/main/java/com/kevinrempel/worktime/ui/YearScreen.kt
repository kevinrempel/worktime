package com.kevinrempel.worktime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtSigned
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle

/** The year at a glance: months, vacation, and where the time went (activities, tasks, places). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YearScreen(vm: MainViewModel) {
    val snap by vm.snapshot.collectAsState()
    val now by vm.now.collectAsState()
    val ctx = LocalContext.current
    val today = LocalDate.now()
    var year by rememberSaveable { mutableStateOf(today.year) }
    var statsMonth by rememberSaveable { mutableStateOf(0) } // 0 = whole year, 1..12 = that month

    Scaffold(
        containerColor = wt.bg,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_year), fontWeight = FontWeight.Medium) },
                actions = {
                    IconButton(onClick = { year--; statsMonth = 0 }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.year_prev), tint = wt.ink2) }
                    Text(year.toString(), fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = wt.ink)
                    IconButton(onClick = { year++; statsMonth = 0 }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.year_next), tint = wt.ink2) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = wt.bg, scrolledContainerColor = wt.bg),
            )
        },
    ) { inner ->
        val s = snap ?: return@Scaffold
        val months = (1..12).map { s.monthSummary(YearMonth.of(year, it), today, now) }
        val worked = months.sumOf { it.worked }
        val target = months.sumOf { it.target }
        val diff = months.sumOf { it.difference }
        val lastDay = minOf(LocalDate.of(year, 12, 31), today)

        Column(
            Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile(stringResource(R.string.day_worked), fmtDur(worked), stringResource(R.string.year_of_target, fmtDur(target)), wt.card, wt.ink, Modifier.weight(1f).fillMaxHeight())
                Tile(stringResource(R.string.day_difference), fmtSigned(diff), stringResource(R.string.hist_against_target), wt.lav, wt.onLav, Modifier.weight(1f).fillMaxHeight())
                if (!lastDay.isBefore(s.settings.trackingStart)) {
                    Tile(stringResource(R.string.hist_balance), fmtSigned(s.balanceUntil(lastDay, now)), stringResource(R.string.year_balance_at, rememberFmt(R.string.fmt_day_month).format(lastDay)), wt.card, wt.ink, Modifier.weight(1f).fillMaxHeight())
                }
            }

            // ---- Vacation ----
            val v = s.vacationYear(year, today)
            SectionLabel(stringResource(R.string.vac_title))
            WtCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(fmtDays(v.remaining, ctx.locale), fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, color = if (v.remaining < 0) wt.neg else wt.ink)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.vac_remaining), color = wt.ink2, fontSize = 14.sp, modifier = Modifier.padding(bottom = 4.dp))
                    }
                    VacLine(stringResource(R.string.vac_allowance), fmtDays(v.allowance, ctx.locale))
                    VacLine(stringResource(R.string.vac_carried), fmtDays(v.carriedOver, ctx.locale))
                    VacLine(stringResource(R.string.vac_taken), v.taken.toString())
                    VacLine(stringResource(R.string.vac_planned), v.planned.toString())
                }
            }
            if (s.contracts.none { it.vacationDays > 0 }) Hint(stringResource(R.string.vac_no_allowance))

            // ---- Months ----
            SectionLabel(stringResource(R.string.year_months))
            WtCard {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    MonthRow(
                        listOf(stringResource(R.string.year_col_month), stringResource(R.string.year_col_days), stringResource(R.string.year_col_vac),
                            stringResource(R.string.year_col_sick), stringResource(R.string.year_col_off), stringResource(R.string.day_target),
                            stringResource(R.string.day_worked), "±"),
                        header = true,
                    )
                    months.forEach { m ->
                        HorizontalDivider(color = wt.line)
                        val future = m.month.atDay(1).isAfter(today)
                        MonthRow(
                            listOf(
                                m.month.month.getDisplayName(TextStyle.SHORT, ctx.locale).trimEnd('.'),
                                m.workdays.toString(), m.vacation.toString(), m.sick.toString(), m.daysOff.toString(),
                                fmtDur(m.target), if (future) "–" else fmtDur(m.worked), if (future) "" else fmtSigned(m.difference),
                            ),
                            diffColor = if (future) null else diffColor(m.difference),
                            onClick = { statsMonth = m.month.monthValue },
                        )
                    }
                    HorizontalDivider(color = wt.ink2)
                    MonthRow(
                        listOf(
                            stringResource(R.string.year_total), months.sumOf { it.workdays }.toString(), months.sumOf { it.vacation }.toString(),
                            months.sumOf { it.sick }.toString(), months.sumOf { it.daysOff }.toString(), fmtDur(target), fmtDur(worked), fmtSigned(diff),
                        ),
                        header = true, diffColor = diffColor(diff),
                    )
                }
            }
            Hint(stringResource(R.string.year_months_hint))

            // ---- Statistics ----
            SectionLabel(stringResource(R.string.stats_title))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (0..12).forEach { m ->
                    val sel = m == statsMonth
                    Text(
                        if (m == 0) year.toString() else YearMonth.of(year, m).month.getDisplayName(TextStyle.SHORT, ctx.locale).trimEnd('.'),
                        color = if (sel) wt.onLav else wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(if (sel) wt.lav else wt.card)
                            .clickable { statsMonth = m }.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
            val dates = if (statsMonth == 0) (1..12).flatMap { m -> YearMonth.of(year, m).let { ym -> (1..ym.lengthOfMonth()).map(ym::atDay) } }
            else YearMonth.of(year, statsMonth).let { ym -> (1..ym.lengthOfMonth()).map(ym::atDay) }
            Statistics(s, dates, now)
        }
    }
}

@Composable
private fun VacLine(label: String, value: String) {
    Row {
        Text(label, color = wt.ink2, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
        Text(value, color = wt.ink, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
    }
}

/** Month | days | vac | sick | off | target | worked | ± — narrow columns for the counts. */
@Composable
private fun MonthRow(cells: List<String>, header: Boolean = false, diffColor: Color? = null, onClick: (() -> Unit)? = null) {
    val weights = listOf(1.1f, 0.7f, 0.6f, 0.6f, 0.6f, 1.15f, 1.15f, 1.15f)
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        cells.forEachIndexed { i, c ->
            Text(
                c,
                color = when { i == 7 && diffColor != null -> diffColor; header -> wt.ink2; else -> wt.ink },
                fontSize = if (header && i in 1..6 && c.length > 4) 10.5.sp else 12.sp,
                fontWeight = if (header) FontWeight.Medium else FontWeight.Normal,
                textAlign = if (i == 0) TextAlign.Start else TextAlign.End,
                maxLines = 1, overflow = TextOverflow.Clip,
                modifier = Modifier.weight(weights[i]),
            )
        }
    }
}

/** Where the time went over [dates]: per activity and per task (from "What I did"), and per place (from entries). */
@Composable
private fun Statistics(s: Snapshot, dates: List<LocalDate>, now: Long) {
    val ctx = LocalContext.current
    val worked = dates.sumOf { s.workedOn(it, now) }
    if (worked == 0L) {
        WtCard { Text(stringResource(R.string.stats_no_data), color = wt.ink2, modifier = Modifier.padding(16.dp)) }
        return
    }
    val daysWorked = dates.count { s.workedOn(it, now) > 0 }
    val byActivity = s.byActivity(dates).filterValues { it > 0 }
    val unassigned = s.unassigned(dates, now)
    val tasks = s.byTask(dates)
    val byPlace = s.byPlace(dates, now).filterValues { it > 0 }

    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile(stringResource(R.string.stats_days_worked), daysWorked.toString(), null, wt.card, wt.ink, Modifier.weight(1f).fillMaxHeight())
        Tile(stringResource(R.string.stats_per_day), fmtDur(worked / daysWorked.coerceAtLeast(1)), null, wt.card, wt.ink, Modifier.weight(1f).fillMaxHeight())
        Tile(stringResource(R.string.stats_assigned), "${(100 * (worked - unassigned) / worked)} %", null, wt.lav, wt.onLav, Modifier.weight(1f).fillMaxHeight())
    }

    WtCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.stats_by_activity), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            byActivity.forEach { (a, ms) -> ShareBar(a.label(), ms, worked, a.solid()) }
            if (unassigned > 0) ShareBar(stringResource(R.string.stats_unassigned), unassigned, worked, wt.track)
        }
    }
    if (byActivity.isEmpty()) Hint(stringResource(R.string.stats_assign_hint))

    if (tasks.isNotEmpty()) WtCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.stats_by_task), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            tasks.take(15).forEach { t ->
                val a = s.activity(t.activityId)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(a.solid()))
                    Spacer(Modifier.width(10.dp))
                    Text(t.text, color = wt.ink, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (t.days > 1) Text(ctx.resources.getQuantityString(R.plurals.stats_days, t.days, t.days) + "  ", color = wt.ink2, fontSize = 12.sp)
                    Text("${fmtDur(t.millis)} h", color = wt.ink, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                }
            }
            if (tasks.size > 15) Text(stringResource(R.string.stats_more_tasks, tasks.size - 15), color = wt.ink2, fontSize = 12.sp)
        }
    }

    if (byPlace.isNotEmpty()) WtCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.stats_by_place), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            byPlace.forEach { (p, ms) -> ShareBar(p.label(), ms, worked, p.solid()) }
        }
    }
}

/** "Meeting  12:30 h  18 %" with a bar below. */
@Composable
private fun ShareBar(label: String, ms: Long, total: Long, color: Color) {
    val share = if (total > 0) ms.toFloat() / total else 0f
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(label, color = wt.ink, fontSize = 13.5.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${fmtDur(ms)} h", color = wt.ink, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
            Text("  ${Math.round(share * 100)} %", color = wt.ink2, fontSize = 12.sp, modifier = Modifier.width(48.dp), textAlign = TextAlign.End)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(wt.card2)) {
            Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(color))
        }
    }
}
