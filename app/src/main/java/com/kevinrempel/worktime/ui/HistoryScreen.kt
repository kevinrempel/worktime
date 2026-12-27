package com.kevinrempel.worktime.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import android.content.Context
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.kevinrempel.worktime.R
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.export.CsvExport
import com.kevinrempel.worktime.export.ExportKind
import com.kevinrempel.worktime.export.write
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtSigned
import com.kevinrempel.worktime.fmtTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt


private enum class ChartKind { DAILY, BALANCE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(vm: MainViewModel, onOpenDay: (LocalDate) -> Unit) {
    val snap by vm.snapshot.collectAsState()
    val now by vm.now.collectAsState()
    // Swipe left/right for other months; the pager keeps the shown month.
    val thisMonth = YearMonth.now()
    val pager = rememberPeriodPager()
    val pagerScope = rememberCoroutineScope()
    fun go(page: Int) { pagerScope.launch { pager.animateScrollToPage(page) } }
    val month = thisMonth.plusMonths((pager.currentPage - PAGER_NOW).toLong())
    // A month tapped in the Year tab.
    LaunchedEffect(vm.openMonth) {
        vm.openMonth?.let { m ->
            pager.scrollToPage(PAGER_NOW + java.time.temporal.ChronoUnit.MONTHS.between(thisMonth, m).toInt())
            vm.openMonth = null
        }
    }
    var jumping by rememberSaveable { mutableStateOf(false) }
    if (jumping) snap?.let { sn -> MonthJumpDialog(sn, month, { m ->
        jumping = false
        pagerScope.launch { pager.scrollToPage(PAGER_NOW + java.time.temporal.ChronoUnit.MONTHS.between(thisMonth, m).toInt()) }
    }, { jumping = false }) }
    var chart by rememberSaveable { mutableStateOf(ChartKind.DAILY) }
    var showExport by remember { mutableStateOf(false) }
    var pendingKind by remember { mutableStateOf(ExportKind.DAILY) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val monthFmt = rememberFmt(R.string.fmt_month_year)
    val dayFmt = rememberFmt(R.string.fmt_weekday_day)

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val s = snap
        if (uri != null && s != null) scope.launch {
            val ok = runCatching {
                withContext(Dispatchers.IO) {
                    CsvExport.write(context, uri, CsvExport.build(s, month, pendingKind, System.currentTimeMillis()))
                }
            }.isSuccess
            vm.message(if (ok) context.getString(R.string.hist_exported, monthFmt.format(month)) else context.getString(R.string.hist_export_failed))
        }
    }

    Scaffold(
        containerColor = wt.bg,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_month), fontWeight = FontWeight.Medium) },
                actions = {
                    IconButton(onClick = { showExport = true }) { Icon(Icons.Filled.Download, stringResource(R.string.hist_export_csv), tint = wt.ink2) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = wt.bg, scrolledContainerColor = wt.bg),
            )
        },
    ) { inner ->
        val s = snap ?: return@Scaffold
        val today = LocalDate.now()
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { it }) { page ->
        val month = thisMonth.plusMonths((page - PAGER_NOW).toLong())
        var selected by remember(month) { mutableStateOf<LocalDate?>(null) }
        val days = (1..month.lengthOfMonth()).map { month.atDay(it) }
        val worked = days.sumOf { s.workedOn(it, now) }
        val targetMonth = days.sumOf { s.targetOn(it) }
        val targetSoFar = days.filter { !it.isAfter(today) }.sumOf { s.targetOn(it) }
        val places = s.byPlace(days, now)

        // Day rows grouped by week, newest first.
        val weeks = days.reversed().groupBy { it.with(DayOfWeek.MONDAY) }

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp, top = inner.calculateTopPadding()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                PeriodHeader(
                    monthFmt.format(month), null, stringResource(R.string.hist_prev_month), stringResource(R.string.hist_next_month),
                    { go(page - 1) }, { go(page + 1) }, { jumping = true },
                    if (month != thisMonth) stringResource(R.string.hist_back_to_month) else null, { go(PAGER_NOW) },
                )
            }
            item {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile(stringResource(R.string.day_worked), fmtDur(worked), stringResource(R.string.hist_of_month, fmtDur(targetMonth)), wt.card, wt.ink, Modifier.weight(1f).fillMaxHeight())
                    Tile(stringResource(R.string.day_difference), fmtSigned(worked - targetSoFar), stringResource(R.string.hist_against_target), wt.lav, wt.onLav, Modifier.weight(1f).fillMaxHeight())
                }
            }
            item { PlaceSplit(s, days, places) }
            item {
                WtCard {
                    Column(Modifier.padding(14.dp)) {
                        PillSelector(
                            listOf(ChartKind.DAILY, ChartKind.BALANCE), chart, { chart = it; selected = null },
                            { context.getString(if (it == ChartKind.DAILY) R.string.hist_daily else R.string.hist_balance) },
                            container = wt.card2, selectedBg = { wt.card }, selectedFg = { wt.ink },
                        )
                        Spacer(Modifier.height(10.dp))
                        val sel = selected
                        Box(Modifier.fillMaxWidth().height(36.dp), contentAlignment = Alignment.CenterStart) {
                            if (sel != null) {
                                Row(
                                    Modifier.clip(RoundedCornerShape(10.dp)).background(wt.inv).clickable { onOpenDay(sel) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(tipText(context, s, sel, chart, today, now), color = wt.onInv, fontSize = 12.sp)
                                    Text("  " + stringResource(R.string.hist_open), color = wt.onInv, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            } else Text(stringResource(R.string.hist_tap_day), color = wt.ink2, fontSize = 12.sp)
                        }
                        if (chart == ChartKind.DAILY) DailyChart(s, days, today, now, sel) { selected = if (selected == it) null else it }
                        else BalanceChart(s, days, today, now, sel) { selected = if (selected == it) null else it }
                        Spacer(Modifier.height(8.dp))
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                            if (chart == ChartKind.DAILY) {
                                places.filter { it.value > 0 }.keys.forEach { p -> Legend(p.solid(), p.label()) }
                                Legend(null, stringResource(R.string.hist_target))
                                Text(daysOffLegend(s), fontSize = 12.sp, color = wt.ink2)
                            } else Legend(wt.cLine, stringResource(R.string.hist_balance_legend))
                        }
                        if (chart == ChartKind.DAILY && days.any { s.targetOn(it) == 0L && s.workedOn(it, now) > 0 }) {
                            Spacer(Modifier.height(4.dp))
                            StripeLegend(stringResource(R.string.hist_stripe_legend))
                        }
                    }
                }
            }
            weeks.forEach { (monday, ds) ->
                item(key = "w$monday") {
                    val ww = ds.sumOf { s.workedOn(it, now) }
                    val wt0 = ds.filter { !it.isAfter(today) }.sumOf { s.targetOn(it) }
                    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 10.dp)) {
                        Text(stringResource(R.string.hist_week_from, dayFmt.format(ds.last())), fontSize = 12.sp, color = wt.ink2, modifier = Modifier.weight(1f))
                        Text("${fmtDur(ww)} h", fontSize = 12.sp, color = wt.ink2)
                        if (wt0 > 0) Text(" · ${fmtSigned(ww - wt0)}", fontSize = 12.sp, color = diffColor(ww - wt0))
                    }
                }
                items(ds, key = { it.toString() }) { d -> DayRow(s, d, now, today, dayFmt) { onOpenDay(d) } }
            }
        }
        }
    }

    if (showExport) {
        Sheet(onDismiss = { showExport = false }) {
            SheetTitle(stringResource(R.string.hist_export_title, monthFmt.format(month)))
            Text(stringResource(R.string.hist_export_text), color = wt.ink2)
            ExportKind.entries.forEach { kind ->
                PillButton(stringResource(if (kind == ExportKind.DAILY) R.string.export_daily else R.string.export_sessions), {
                    showExport = false
                    pendingKind = kind
                    launcher.launch(CsvExport.fileName(month, kind))
                }, wt.card2, wt.accentInk, Modifier.fillMaxWidth(), height = 44.dp)
            }
            PillButton(stringResource(R.string.cancel), { showExport = false }, wt.card, wt.ink2, Modifier.fillMaxWidth(), height = 44.dp)
        }
    }
}

@Composable
private fun Legend(color: Color?, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (color != null) Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
        else {
            val c = wt.ink2
            Canvas(Modifier.width(14.dp).height(2.dp)) {
                drawLine(c, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f)))
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 12.sp, color = wt.ink2)
    }
}

@Composable
private fun StripeLegend(label: String) {
    val solid = wt.ink2
    val stripe = wt.card.copy(alpha = .55f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp))) {
            drawRect(solid)
            overtimeStripes(Offset.Zero, size, stripe)
        }
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 12.sp, color = wt.ink2)
    }
}

@Composable
private fun PlaceSplit(s: Snapshot, days: List<LocalDate>, places: Map<Place, Long>) {
    val sum = places.values.sum().coerceAtLeast(1)
    val shown = s.placesFor(places)
    WtCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(stringResource(R.string.hist_where), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 10.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(wt.card2),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                places.filter { it.value > 0 }.forEach { (p, ms) ->
                    Box(Modifier.weight(ms.toFloat()).fillMaxHeight().background(p.solid()))
                }
            }
            shown.forEach { p ->
                val ms = places[p] ?: 0L
                val nDays = days.count { d -> s.placesOn(d).any { it.id == p.id } }
                Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlaceDot(p)
                    Spacer(Modifier.width(10.dp))
                    Text(p.label(), color = wt.ink, fontSize = 13.5.sp, modifier = Modifier.weight(1f), maxLines = 1)
                    Text("${fmtDur(ms)} h", color = wt.ink, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(10.dp))
                    Text(pluralStringResource(R.plurals.days_percent, nDays, nDays, (ms * 100 / sum).toInt()), color = wt.ink2, fontSize = 13.5.sp,
                        modifier = Modifier.width(100.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
            }
        }
    }
}

private fun tipText(ctx: Context, s: Snapshot, d: LocalDate, kind: ChartKind, today: LocalDate, now: Long): String {
    val date = ctx.dateFmt(R.string.fmt_weekday_day_month).format(d)
    if (kind == ChartKind.BALANCE) {
        return if (d.isAfter(today) || d.isBefore(s.settings.trackingStart)) "$date · " + ctx.getString(R.string.hist_no_data)
        else "$date · " + ctx.getString(R.string.hist_balance_at, fmtSigned(s.balanceUntil(d, now)))
    }
    val w = s.workedOn(d, now)
    val t = s.targetOn(d)
    val bp = s.byPlace(listOf(d), now).filterValues { it > 0 }
    val extra = when {
        s.dayType(d) != DayType.WORK -> " · ${ctx.typeLabel(s, d)}"
        d.isBefore(today) && t > 0 -> " · ${fmtSigned(w - t)}"
        t == 0L && w > 0 -> " · " + ctx.getString(R.string.overtime_badge, fmtDur(w))
        else -> ""
    }
    val split = if (bp.size > 1) " (" + bp.entries.joinToString(", ") { "${ctx.placeName(it.key)} ${fmtDur(it.value)}" } + ")" else ""
    return "$date · ${fmtDur(w)} h$extra$split"
}

// ---- charts ----

private const val LEFT_DP = 24
private const val BOTTOM_DP = 20

private fun DrawScope.axisText(tm: TextMeasurer, text: String, x: Float, y: Float, color: Color, bold: Boolean = false, alignEnd: Boolean = false, center: Boolean = false) {
    val layout = tm.measure(text, TextStyle(fontSize = 10.sp, color = color, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal))
    val dx = when { alignEnd -> -layout.size.width.toFloat(); center -> -layout.size.width / 2f; else -> 0f }
    drawText(layout, topLeft = Offset(x + dx, y - layout.size.height / 2f))
}

@Composable
private fun DailyChart(s: Snapshot, days: List<LocalDate>, today: LocalDate, now: Long, selected: LocalDate?, onTap: (LocalDate) -> Unit) {
    val tm = rememberTextMeasurer()
    val c = wt
    val data = days.map { d -> s.sessionsOn(d).map { s.worked(it, now) to s.placeOf(it) }.filter { it.first > 0 } }
    val stripe = c.card.copy(alpha = .55f)
    val ctx = LocalContext.current
    val maxV = maxOf(480 * 60_000L, days.maxOf { s.workedOn(it, now) }, days.maxOf { s.targetOn(it) })
    val yMaxMin = (ceil(maxV / 60_000.0 / 120) * 120).toInt()
    Canvas(
        Modifier.fillMaxWidth().height(170.dp).pointerInput(days) {
            detectTapGestures { o ->
                val left = LEFT_DP.dp.toPx()
                val slot = (size.width - left) / days.size
                val i = ((o.x - left) / slot).toInt()
                if (i in days.indices) onTap(days[i])
            }
        },
    ) {
        val left = LEFT_DP.dp.toPx()
        val bottom = size.height - BOTTOM_DP.dp.toPx()
        val top = 6.dp.toPx()
        val ph = bottom - top
        val slot = (size.width - left) / days.size
        val bw = (slot - 3.5f.dp.toPx()).coerceAtLeast(3.dp.toPx())
        fun y(min: Double) = (bottom - min / yMaxMin * ph).toFloat()
        var v = 0
        while (v <= yMaxMin) {
            drawLine(c.grid, Offset(left, y(v.toDouble())), Offset(size.width, y(v.toDouble())), 1f)
            axisText(tm, "${v / 60}", left - 5.dp.toPx(), y(v.toDouble()), c.ink2, alignEnd = true)
            v += 120
        }
        days.forEachIndexed { i, d ->
            val x0 = left + i * slot
            val x = x0 + (slot - bw) / 2
            if (d == selected) drawRoundRect(c.card2, Offset(x0, top), Size(slot, ph), CornerRadius(3.dp.toPx()))
            var acc = 0.0
            data[i].forEachIndexed { k, (w, p) ->
                val m = w / 60_000.0
                val yb = y(acc) - if (k > 0) 1.5.dp.toPx() else 0f
                val yt = y(acc + m)
                acc += m
                if (yb - yt > 0.5f) {
                    drawRoundRect(p.solid(c), Offset(x, yt), Size(bw, yb - yt), CornerRadius(2.5.dp.toPx()))
                    // No target that day: all of it is overtime.
                    if (s.targetOn(d) == 0L) overtimeStripes(Offset(x, yt), Size(bw, yb - yt), stripe)
                }
            }
            val t = s.targetOn(d)
            if (t > 0 && !d.isAfter(today)) {
                val yt = y(t / 60_000.0)
                drawLine(c.ink.copy(alpha = .55f), Offset(x0 + 1, yt), Offset(x0 + slot - 1, yt), 1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f)))
            }
            val type = s.dayType(d)
            if (type != DayType.WORK && data[i].isEmpty()) axisText(tm, ctx.dayTypeLabel(type).take(1), x0 + slot / 2, bottom - 8.dp.toPx(), c.ink2, bold = true, center = true)
            if (d.dayOfWeek == DayOfWeek.MONDAY || i == 0) {
                axisText(tm, "${d.dayOfMonth}", x0 + slot / 2, bottom + 10.dp.toPx(), if (d == today) c.accentInk else c.ink2, bold = d == today, center = true)
            }
            if (d == today) drawCircle(c.accentInk, 2.dp.toPx(), Offset(x0 + slot / 2, size.height - 1.dp.toPx()))
        }
        drawLine(c.ink2.copy(alpha = .5f), Offset(left, bottom), Offset(size.width, bottom), 1f)
    }
}

@Composable
private fun BalanceChart(s: Snapshot, days: List<LocalDate>, today: LocalDate, now: Long, selected: LocalDate?, onTap: (LocalDate) -> Unit) {
    val tm = rememberTextMeasurer()
    val c = wt
    val pts = days.mapIndexedNotNull { i, d ->
        if (d.isAfter(today) || d.isBefore(s.settings.trackingStart)) null else Triple(i, d, s.balanceUntil(d, now) / 60_000.0)
    }
    if (pts.isEmpty()) {
        Box(Modifier.fillMaxWidth().height(170.dp), contentAlignment = Alignment.Center) { Text(stringResource(R.string.hist_no_data_month), color = wt.ink2) }
        return
    }
    val maxAbs = maxOf(60.0, pts.maxOf { abs(it.third) })
    val step = listOf(30, 60, 120, 300, 600, 1200).firstOrNull { maxAbs / it <= 3 } ?: 1200
    val hi = (ceil(maxOf(0.0, pts.maxOf { it.third }) / step) * step).let { if (it == 0.0) step.toDouble() else it }
    val lo = floor(minOf(0.0, pts.minOf { it.third }) / step) * step
    Canvas(
        Modifier.fillMaxWidth().height(170.dp).pointerInput(days) {
            detectTapGestures { o ->
                val left = LEFT_DP.dp.toPx()
                val i = ((o.x - left) / ((size.width - left) / days.size)).toInt()
                if (i in days.indices) onTap(days[i])
            }
        },
    ) {
        val left = LEFT_DP.dp.toPx()
        val bottom = size.height - BOTTOM_DP.dp.toPx()
        val top = 6.dp.toPx()
        val ph = bottom - top
        val slot = (size.width - left) / days.size
        fun y(v: Double) = (top + (hi - v) / (hi - lo) * ph).toFloat()
        fun x(i: Int) = left + i * slot + slot / 2
        var v = lo
        while (v <= hi + 0.1) {
            drawLine(if (v == 0.0) c.ink2.copy(alpha = .5f) else c.grid, Offset(left, y(v)), Offset(size.width, y(v)), 1f)
            val label = if (v == 0.0) "0" else (if (v > 0) "+" else "−") + (abs(v) / 60).let { if (it % 1.0 == 0.0) it.roundToInt().toString() else "%.1f".format(Locale.ROOT, it) }
            axisText(tm, label, left - 5.dp.toPx(), y(v), c.ink2, alignEnd = true)
            v += step
        }
        val line = Path().apply { pts.forEachIndexed { k, (i, _, b) -> if (k == 0) moveTo(x(i), y(b)) else lineTo(x(i), y(b)) } }
        val area = Path().apply {
            addPath(line)
            lineTo(x(pts.last().first), y(0.0)); lineTo(x(pts.first().first), y(0.0)); close()
        }
        drawPath(area, c.cLine.copy(alpha = .14f))
        drawPath(line, c.cLine, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val last = pts.last()
        drawCircle(c.card, 6.5.dp.toPx(), Offset(x(last.first), y(last.third)))
        drawCircle(c.cLine, 4.5.dp.toPx(), Offset(x(last.first), y(last.third)))
        pts.firstOrNull { it.second == selected }?.let { (i, _, b) ->
            drawLine(c.ink2.copy(alpha = .6f), Offset(x(i), top), Offset(x(i), bottom), 1f)
            drawCircle(c.card, 6.dp.toPx(), Offset(x(i), y(b)))
            drawCircle(c.cLine, 4.dp.toPx(), Offset(x(i), y(b)))
        }
        days.forEachIndexed { i, d ->
            if (d.dayOfWeek == DayOfWeek.MONDAY || i == 0) {
                axisText(tm, "${d.dayOfMonth}", x(i), bottom + 10.dp.toPx(), if (d == today) c.accentInk else c.ink2, bold = d == today, center = true)
            }
        }
    }
}

@Composable
private fun DayRow(s: Snapshot, d: LocalDate, now: Long, today: LocalDate, dayFmt: DateTimeFormatter, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val w = s.workedOn(d, now)
    val t = s.targetOn(d)
    val type = s.dayType(d)
    val sessions = s.sessionsOn(d)
    val future = d.isAfter(today)
    val quiet = t == 0L && w == 0L && type == DayType.WORK
    WtCard(onClick = onClick, shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.padding(start = 14.dp, end = 16.dp, top = 10.dp, bottom = 10.dp).height(36.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                dayFmt.format(d),
                color = when { d == today -> wt.accentInk; quiet || future -> wt.ink2; else -> wt.ink },
                fontWeight = if (d == today) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.width(52.dp),
            )
            Row(Modifier.width(30.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) { s.placesOn(d).forEach { PlaceDot(it) } }
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (sessions.isNotEmpty()) {
                    Text("${fmtTime(sessions.first().startTime)} – ${sessions.last().endTime?.let(::fmtTime) ?: stringResource(R.string.now)}", color = wt.ink2, fontSize = 14.sp)
                    Spacer(Modifier.width(6.dp))
                }
                if (type != DayType.WORK) {
                    val (bg, fg) = dayTypeColors(type)
                    Text(ctx.typeLabel(s, d), color = fg, fontSize = if (sessions.isEmpty()) 12.5.sp else 11.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                        modifier = Modifier.clip(RoundedCornerShape(13.dp)).background(bg).padding(horizontal = 10.dp, vertical = 3.dp))
                }
            }
            // Worked time and difference side by side in fixed columns, so they line up from day to day.
            if (w > 0 || (t > 0 && !future)) {
                Text(fmtDur(w), color = wt.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                    modifier = Modifier.width(48.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                Box(Modifier.width(62.dp), contentAlignment = Alignment.CenterEnd) {
                    when {
                        d == today -> Text(stringResource(R.string.so_far), color = wt.ink2, fontSize = 12.sp, maxLines = 1)
                        future -> {}
                        t == 0L -> Text(fmtSigned(w), color = wt.pos, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        else -> Text(if (w == t) "±0:00" else fmtSigned(w - t), color = diffColor(w - t), fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** "V O S H C = days off": the first letter of each day type that can show up in the chart. */
@Composable
private fun daysOffLegend(s: Snapshot): String {
    val ctx = LocalContext.current
    val types = buildList {
        add(DayType.VACATION)
        if (s.settings.overtimeOffDays) add(DayType.OVERTIME_OFF)
        add(DayType.SICK)
        add(DayType.HOLIDAY)
        if (s.settings.companyDaysOff) add(DayType.COMPANY)
    }
    return types.joinToString(" ") { ctx.dayTypeLabel(it).take(1) } + " " + stringResource(R.string.hist_days_off_legend_suffix)
}
