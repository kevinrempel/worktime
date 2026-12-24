package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.trn
import com.kevinrempel.worktime.desktop.ui.ActivityTotals
import com.kevinrempel.worktime.desktop.ui.DateField
import com.kevinrempel.worktime.desktop.ui.Navigator
import com.kevinrempel.worktime.desktop.ui.PaneScaffold
import com.kevinrempel.worktime.desktop.ui.PeriodNav
import com.kevinrempel.worktime.desktop.ui.PillButton
import com.kevinrempel.worktime.desktop.ui.PillSelector
import com.kevinrempel.worktime.desktop.ui.PlaceDot
import com.kevinrempel.worktime.desktop.ui.Sheet
import com.kevinrempel.worktime.desktop.ui.SheetTitle
import com.kevinrempel.worktime.desktop.ui.Tile
import com.kevinrempel.worktime.desktop.ui.WtCard
import com.kevinrempel.worktime.desktop.ui.chooseSaveFile
import com.kevinrempel.worktime.desktop.ui.dateFmt
import com.kevinrempel.worktime.desktop.ui.dayTypeColors
import com.kevinrempel.worktime.desktop.ui.diffColor
import com.kevinrempel.worktime.desktop.ui.label
import com.kevinrempel.worktime.desktop.ui.typeLabel
import com.kevinrempel.worktime.export.CsvExport
import com.kevinrempel.worktime.export.ExportKind
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtSigned
import com.kevinrempel.worktime.fmtTime
import com.kevinrempel.worktime.ui.solid
import com.kevinrempel.worktime.ui.wt
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

private enum class ChartKind { DAILY, BALANCE }

/** Width from which the table also shows the target and What I did, and charts sit next to the totals. */
private val WIDE = 760.dp

/**
 * The Month view: totals, charts and a table of the month's days. A click on a day opens the day
 * panel; "Add entry" creates an entry on any day; the month can be exported as CSV.
 */
@Composable
fun MonthPane(app: DesktopApp, nav: Navigator) {
    val snap by app.snapshot.collectAsState()
    val now by app.now.collectAsState()
    val requested by app.openMonth.collectAsState()
    val thisMonth = YearMonth.now()
    var month by remember { mutableStateOf(thisMonth) }
    var chart by remember { mutableStateOf(ChartKind.DAILY) }
    var exporting by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    // A month clicked in the Year view.
    LaunchedEffect(requested) {
        requested?.let { month = it; app.openMonth.value = null }
    }
    val monthFmt = dateFmt("fmt_month_year")
    val s = snap

    PaneScaffold(
        tr("tab_month"),
        actions = {
            // With the day panel open the view is narrow: icons only.
            val compact = nav.day != null
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MonthAction(Icons.Filled.Add, tr("day_add_entry"), compact, s != null) { adding = true }
                MonthAction(Icons.Filled.Download, tr("hist_export_csv"), compact, s != null) { exporting = true }
            }
        },
    ) {
        PeriodNav(
            monthFmt.format(month), { month = month.minusMonths(1) }, { month = month.plusMonths(1) },
            if (month != thisMonth) ({ month = thisMonth }) else null,
        )
        if (s == null) return@PaneScaffold
        val today = LocalDate.now()
        val days = (1..month.lengthOfMonth()).map { month.atDay(it) }
        val worked = days.sumOf { s.workedOn(it, now) }
        val targetMonth = days.sumOf { s.targetOn(it) }
        val targetSoFar = days.filter { !it.isAfter(today) }.sumOf { s.targetOn(it) }
        val places = s.byPlace(days, now)

        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= WIDE
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                val balanceTile: @Composable (Modifier) -> Unit = { m ->
                    val upTo = minOf(month.atEndOfMonth(), today)
                    Tile(tr("hist_balance"), fmtSigned(s.balanceUntil(upTo, now)), dateFmt("fmt_day_month_year").format(upTo), wt.card, wt.ink, m)
                }
                val showBalance = !month.atDay(1).isAfter(today)
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Tile(tr("day_worked"), fmtDur(worked), tr("hist_of_month", fmtDur(targetMonth)), wt.card, wt.ink, Modifier.weight(1f).fillMaxHeight())
                    Tile(tr("day_difference"), fmtSigned(worked - targetSoFar), tr("hist_against_target"), wt.lav, wt.onLav, Modifier.weight(1f).fillMaxHeight())
                    if (showBalance && wide) balanceTile(Modifier.weight(1f).fillMaxHeight())
                }
                if (showBalance && !wide) balanceTile(Modifier.fillMaxWidth())
                val chartCard: @Composable (Modifier) -> Unit = { m ->
                    WtCard(m) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillSelector(
                                listOf(ChartKind.DAILY, ChartKind.BALANCE), chart, { chart = it },
                                { tr(if (it == ChartKind.DAILY) "hist_daily" else "hist_balance") },
                                container = wt.card2, selectedBg = { wt.card }, selectedFg = { wt.ink },
                            )
                            if (chart == ChartKind.DAILY) MonthDailyChart(s, days, today, now, nav.day) { nav.openDay(it) }
                            else MonthBalanceChart(s, days, today, now, nav.day) { nav.openDay(it) }
                            MonthChartLegend(s, places, chart == ChartKind.DAILY, days.any { s.targetOn(it) == 0L && s.workedOn(it, now) > 0 })
                        }
                    }
                }
                val totals: @Composable (Modifier) -> Unit = { m ->
                    Column(m, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        PlaceSplit(s, days, places)
                        val byActivity = s.byActivity(days)
                        if (byActivity.isNotEmpty()) WtCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(tr("what_i_did"), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                ActivityTotals(byActivity)
                            }
                        }
                    }
                }
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        chartCard(Modifier.weight(1.5f))
                        totals(Modifier.weight(1f))
                    }
                } else {
                    totals(Modifier)
                    chartCard(Modifier)
                }
                DayTable(s, days, now, today, nav, wide, worked, targetSoFar)
            }
        }
    }

    if (adding && s != null) AddEntryDialog(app, s, if (month == thisMonth) LocalDate.now() else month.atDay(1)) { adding = false }
    if (exporting) {
        Sheet(onDismiss = { exporting = false }) {
            SheetTitle(tr("hist_export_title", monthFmt.format(month)))
            Text(tr("hist_export_text"), color = wt.ink2)
            ExportKind.entries.forEach { kind ->
                PillButton(tr(if (kind == ExportKind.DAILY) "export_daily" else "export_sessions"), {
                    exporting = false
                    chooseSaveFile(tr("hist_export_csv"), CsvExport.fileName(month, kind))?.let { app.exportCsv(it, month, kind) }
                }, wt.card2, wt.accentInk, Modifier.fillMaxWidth(), height = 44.dp)
            }
            PillButton(tr("cancel"), { exporting = false }, wt.card, wt.ink2, Modifier.fillMaxWidth(), height = 44.dp)
        }
    }
}

@Composable
private fun MonthAction(icon: ImageVector, text: String, compact: Boolean, enabled: Boolean, onClick: () -> Unit) {
    if (compact) IconButton(onClick, enabled = enabled) { Icon(icon, text, tint = wt.accentInk) }
    else OutlinedButton(onClick, enabled = enabled) {
        Icon(icon, null, tint = wt.accentInk)
        Spacer(Modifier.width(6.dp))
        Text(text, color = wt.ink)
    }
}

/** "Add entry" for any day: date, place, start and end. */
@Composable
private fun AddEntryDialog(app: DesktopApp, s: Snapshot, initial: LocalDate, onClose: () -> Unit) {
    var date by remember { mutableStateOf(initial) }
    Sheet(onDismiss = onClose) {
        SheetTitle(tr("day_add_entry"))
        DateField(date, { date = it })
        AddEntryFields(s, date) { start, end, place ->
            app.addSession(date, start, end, place)
            onClose()
        }
    }
}

@Composable
private fun PlaceSplit(s: Snapshot, days: List<LocalDate>, places: Map<Place, Long>) {
    val sum = places.values.sum().coerceAtLeast(1)
    WtCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(tr("hist_where"), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 10.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(wt.card2),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                places.filter { it.value > 0 }.forEach { (p, ms) ->
                    Spacer(Modifier.weight(ms.toFloat()).fillMaxHeight().background(p.solid()))
                }
            }
            s.placesFor(places).forEach { p ->
                val ms = places[p] ?: 0L
                val nDays = days.count { d -> s.placesOn(d).any { it.id == p.id } }
                Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlaceDot(p)
                    Spacer(Modifier.width(10.dp))
                    Text(p.label, color = wt.ink, fontSize = 13.5.sp, modifier = Modifier.weight(1f), maxLines = 1)
                    Text("${fmtDur(ms)} h", color = wt.ink, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(10.dp))
                    Text(trn("days_percent", nDays, nDays, (ms * 100 / sum).toInt()), color = wt.ink2, fontSize = 13.5.sp, modifier = Modifier.width(110.dp), textAlign = TextAlign.End)
                }
            }
        }
    }
}

private val DATE_W = 78.dp
private val DOTS_W = 44.dp
private val NUM_W = 80.dp
private val DIFF_W = 84.dp

/** The month's days by week, oldest first: date, places, times and day type, worked, target, difference, What I did. */
@Composable
private fun DayTable(s: Snapshot, days: List<LocalDate>, now: Long, today: LocalDate, nav: Navigator, wide: Boolean, worked: Long, targetSoFar: Long) {
    val dayFmt = dateFmt("fmt_weekday_day")
    val weeks = days.groupBy { it.with(DayOfWeek.MONDAY) }
    WtCard {
        Column(Modifier.padding(vertical = 8.dp)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(DATE_W + DOTS_W))
                Spacer(Modifier.weight(1f))
                HeaderCell(tr("day_worked"), NUM_W)
                if (wide) HeaderCell(tr("day_target"), NUM_W)
                HeaderCell(tr("day_difference"), DIFF_W)
                if (wide) Text(tr("what_i_did"), color = wt.ink2, fontSize = 12.sp, modifier = Modifier.weight(1.6f).padding(start = 20.dp))
            }
            weeks.forEach { (_, ds) ->
                val ww = ds.sumOf { s.workedOn(it, now) }
                val wt0 = ds.filter { !it.isAfter(today) }.sumOf { s.targetOn(it) }
                Row(Modifier.fillMaxWidth().background(wt.card2).padding(horizontal = 16.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("hist_week_from", dayFmt.format(ds.first())), fontSize = 12.sp, color = wt.ink2, modifier = Modifier.weight(1f))
                    Text("${fmtDur(ww)} h", fontSize = 12.sp, color = wt.ink2)
                    if (wt0 > 0) Text(" · ${fmtSigned(ww - wt0)}", fontSize = 12.sp, color = diffColor(ww - wt0))
                }
                ds.forEach { d -> DayRow(s, d, now, today, dayFmt.format(d), wide, selected = nav.day == d) { nav.openDay(d) } }
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("hist_month"), fontWeight = FontWeight.SemiBold, color = wt.ink, modifier = Modifier.weight(1f))
                Text(fmtDur(worked), fontWeight = FontWeight.SemiBold, color = wt.ink, textAlign = TextAlign.End, modifier = Modifier.width(NUM_W))
                if (wide) Text(fmtDur(days.sumOf { s.targetOn(it) }), color = wt.ink2, textAlign = TextAlign.End, modifier = Modifier.width(NUM_W))
                Text(fmtSigned(worked - targetSoFar), color = diffColor(worked - targetSoFar), fontWeight = FontWeight.Medium, textAlign = TextAlign.End, modifier = Modifier.width(DIFF_W))
                if (wide) Spacer(Modifier.weight(1.6f))
            }
        }
    }
}

@Composable
private fun HeaderCell(text: String, width: Dp) {
    Text(text, color = wt.ink2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.width(width))
}

@Composable
private fun DayRow(s: Snapshot, d: LocalDate, now: Long, today: LocalDate, dateText: String, wide: Boolean, selected: Boolean, onClick: () -> Unit) {
    val w = s.workedOn(d, now)
    val t = s.targetOn(d)
    val type = s.dayType(d)
    val sessions = s.sessionsOn(d)
    val future = d.isAfter(today)
    val quiet = t == 0L && w == 0L && type == DayType.WORK
    Row(
        Modifier.fillMaxWidth().background(if (selected) wt.lav.copy(alpha = .45f) else wt.card).clickable(onClick = onClick)
            .padding(horizontal = 16.dp).height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            dateText,
            color = when { d == today -> wt.accentInk; quiet || future -> wt.ink2; else -> wt.ink },
            fontWeight = if (d == today) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1, modifier = Modifier.width(DATE_W),
        )
        Row(Modifier.width(DOTS_W), horizontalArrangement = Arrangement.spacedBy(3.dp)) { s.placesOn(d).forEach { PlaceDot(it) } }
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            if (sessions.isNotEmpty()) {
                Text("${fmtTime(sessions.first().startTime)} – ${sessions.last().endTime?.let(::fmtTime) ?: tr("now")}", color = wt.ink2, fontSize = 13.sp, maxLines = 1)
                Spacer(Modifier.width(8.dp))
            }
            if (type != DayType.WORK) {
                val (bg, fg) = dayTypeColors(type)
                Text(
                    typeLabel(s, d), color = fg, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(13.dp)).background(bg).padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
        }
        val showTimes = w > 0 || (t > 0 && !future)
        Text(if (showTimes) fmtDur(w) else "", color = wt.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, textAlign = TextAlign.End, modifier = Modifier.width(NUM_W))
        if (wide) Text(if (t > 0) fmtDur(t) else "", color = wt.ink2, fontSize = 13.sp, maxLines = 1, textAlign = TextAlign.End, modifier = Modifier.width(NUM_W))
        Row(Modifier.width(DIFF_W), horizontalArrangement = Arrangement.End) {
            if (showTimes) when {
                d == today -> Text(tr("so_far"), color = wt.ink2, fontSize = 12.sp, maxLines = 1)
                future -> {}
                t == 0L -> Text(fmtSigned(w), color = wt.pos, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                else -> Text(if (w == t) "±0:00" else fmtSigned(w - t), color = diffColor(w - t), fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
        if (wide) Text(
            s.notePoints(d).joinToString(" · "), color = wt.ink2, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.6f).padding(start = 20.dp),
        )
    }
}
