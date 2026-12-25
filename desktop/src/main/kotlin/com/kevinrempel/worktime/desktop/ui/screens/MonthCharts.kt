package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.ui.dayTypeLabel
import com.kevinrempel.worktime.desktop.ui.label
import com.kevinrempel.worktime.desktop.ui.overtimeStripes
import com.kevinrempel.worktime.ui.solid
import com.kevinrempel.worktime.ui.wt
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/* The phone's two month charts (hours per day, overtime balance), drawn wide; a click opens the day. */

private const val LEFT_DP = 24
private const val BOTTOM_DP = 20
private const val CHART_HEIGHT_DP = 190

private fun DrawScope.axisText(tm: TextMeasurer, text: String, x: Float, y: Float, color: Color, bold: Boolean = false, alignEnd: Boolean = false, center: Boolean = false) {
    val layout = tm.measure(text, TextStyle(fontSize = 10.sp, color = color, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal))
    val dx = when { alignEnd -> -layout.size.width.toFloat(); center -> -layout.size.width / 2f; else -> 0f }
    drawText(layout, topLeft = Offset(x + dx, y - layout.size.height / 2f))
}

/** One bar per day, stacked by entry in the colour of its place, with a dashed tick at the target. */
@Composable
fun MonthDailyChart(s: Snapshot, days: List<LocalDate>, today: LocalDate, now: Long, selected: LocalDate?, onTap: (LocalDate) -> Unit) {
    val tm = rememberTextMeasurer()
    val c = wt
    val data = days.map { d -> s.sessionsOn(d).map { s.worked(it, now) to s.placeOf(it) }.filter { it.first > 0 } }
    val stripe = c.card.copy(alpha = .55f)
    val maxV = maxOf(480 * 60_000L, days.maxOf { s.workedOn(it, now) }, days.maxOf { s.targetOn(it) })
    val yMaxMin = (ceil(maxV / 60_000.0 / 120) * 120).toInt()
    val typeLetters = days.map { d -> dayTypeLabel(s.dayType(d)).take(1) }
    Canvas(
        Modifier.fillMaxWidth().height(CHART_HEIGHT_DP.dp).pointerInput(days) {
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
                drawLine(c.ink.copy(alpha = .55f), Offset(x0 + 1, yt), Offset(x0 + slot - 1, yt), 1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f)))
            }
            if (s.dayType(d) != DayType.WORK && data[i].isEmpty()) axisText(tm, typeLetters[i], x0 + slot / 2, bottom - 8.dp.toPx(), c.ink2, bold = true, center = true)
            if (d.dayOfWeek == DayOfWeek.MONDAY || i == 0) {
                axisText(tm, "${d.dayOfMonth}", x0 + slot / 2, bottom + 10.dp.toPx(), if (d == today) c.accentInk else c.ink2, bold = d == today, center = true)
            }
            if (d == today) drawCircle(c.accentInk, 2.dp.toPx(), Offset(x0 + slot / 2, size.height - 1.dp.toPx()))
        }
        drawLine(c.ink2.copy(alpha = .5f), Offset(left, bottom), Offset(size.width, bottom), 1f)
    }
}

/** The overtime balance at the end of each day, as a line. */
@Composable
fun MonthBalanceChart(s: Snapshot, days: List<LocalDate>, today: LocalDate, now: Long, selected: LocalDate?, onTap: (LocalDate) -> Unit) {
    val tm = rememberTextMeasurer()
    val c = wt
    val pts = days.mapIndexedNotNull { i, d ->
        if (d.isAfter(today) || d.isBefore(s.settings.trackingStart)) null else Triple(i, d, s.balanceUntil(d, now) / 60_000.0)
    }
    if (pts.isEmpty()) {
        Box(Modifier.fillMaxWidth().height(CHART_HEIGHT_DP.dp), contentAlignment = Alignment.Center) { Text(tr("hist_no_data_month"), color = wt.ink2) }
        return
    }
    val maxAbs = maxOf(60.0, pts.maxOf { abs(it.third) })
    val step = listOf(30, 60, 120, 300, 600, 1200).firstOrNull { maxAbs / it <= 3 } ?: 1200
    val hi = (ceil(maxOf(0.0, pts.maxOf { it.third }) / step) * step).let { if (it == 0.0) step.toDouble() else it }
    val lo = floor(minOf(0.0, pts.minOf { it.third }) / step) * step
    Canvas(
        Modifier.fillMaxWidth().height(CHART_HEIGHT_DP.dp).pointerInput(days) {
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

/** What the daily chart shows: one entry per place with time, the dashed target, the days-off letters. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MonthChartLegend(s: Snapshot, places: Map<Place, Long>, daily: Boolean, hasOvertimeDays: Boolean) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        if (daily) {
            places.filter { it.value > 0 }.keys.forEach { p -> Legend(p.solid(), p.label) }
            Legend(null, tr("hist_target"))
            Text(daysOffLegend(s), fontSize = 12.sp, color = wt.ink2)
            if (hasOvertimeDays) StripeLegend(tr("hist_stripe_legend"))
        } else Legend(wt.cLine, tr("hist_balance_legend"))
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

/** "V O S H C = days off": the first letter of each day type that can show up in the chart. */
private fun daysOffLegend(s: Snapshot): String {
    val types = buildList {
        add(DayType.VACATION)
        if (s.settings.overtimeOffDays) add(DayType.OVERTIME_OFF)
        add(DayType.SICK)
        add(DayType.HOLIDAY)
        if (s.settings.companyDaysOff) add(DayType.COMPANY)
    }
    return types.joinToString(" ") { dayTypeLabel(it).take(1) } + " " + tr("hist_days_off_legend_suffix")
}
