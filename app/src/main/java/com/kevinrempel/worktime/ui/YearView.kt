package com.kevinrempel.worktime.ui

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.MonthStats
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtSigned
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import kotlin.math.abs
import kotlin.math.ceil

/**
 * History › Year: overtime this year, balance, overtime per month, days off by type, month table.
 * [onOpenMonth] switches to the month view; [onBook] opens the booking sheet.
 */
@Composable
fun YearView(
    s: Snapshot, year: Int, now: Long, topPadding: androidx.compose.ui.unit.Dp,
    onYear: (Int) -> Unit, onPickYear: () -> Unit, onOpenMonth: (YearMonth) -> Unit, onBook: () -> Unit,
) {
    val ctx = LocalContext.current
    val today = LocalDate.now()
    val months = remember(s, year, now / 60_000) { s.yearStats(year, today, now) }
    val overtime = months.sumOf { it.overtime }
    val worked = months.sumOf { it.worked }
    val carried = remember(s, year) { s.balanceUntil(LocalDate.of(year - 1, 12, 31), now) }
    val past = year < today.year
    val balance = remember(s, year, today) { if (past) s.balanceUntil(LocalDate.of(year, 12, 31), now) else s.balanceUntil(today.minusDays(1), now) }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp, top = topPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            // Next year only up to the coming one (to see booked days).
            PeriodHeader(
                "$year", null, stringResource(R.string.prev_year), stringResource(R.string.next_year),
                { onYear(year - 1) }, { onYear(year + 1) }, onPickYear,
                if (year != today.year) stringResource(R.string.year_back_to_this) else null, { onYear(today.year) },
                nextEnabled = year <= today.year,
            )
        }
        item {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile(stringResource(R.string.year_overtime_in, year), fmtSigned(overtime), stringResource(R.string.year_worked, fmtDur(worked)),
                    wt.lav, wt.onLav, Modifier.weight(1f).fillMaxHeight())
                Tile(
                    stringResource(if (past) R.string.year_balance_end else R.string.year_balance_now), fmtSigned(balance),
                    if (year == today.year || past) stringResource(R.string.year_carried, fmtSigned(carried), year - 1) else stringResource(R.string.until_yesterday),
                    wt.card, wt.ink, Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
        item { MonthBars(months, today, onOpenMonth) }
        item { DaysOff(s, year, today, onBook) }
        val byActivity = s.byActivity(generateSequence(LocalDate.of(year, 1, 1)) { it.plusDays(1) }.takeWhile { it.year == year }.asIterable())
        if (byActivity.isNotEmpty()) item {
            WtCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.year_by_activity), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    ActivityTotals(byActivity)
                }
            }
        }
        item {
            WtCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Row(Modifier.padding(top = 8.dp, bottom = 4.dp)) {
                        Text(stringResource(R.string.year_month), color = wt.ink2, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(stringResource(R.string.day_worked), color = wt.ink2, fontSize = 12.sp, modifier = Modifier.width(76.dp), textAlign = TextAlign.End)
                        Text(stringResource(R.string.overtime), color = wt.ink2, fontSize = 12.sp, modifier = Modifier.width(76.dp), textAlign = TextAlign.End)
                    }
                    months.forEach { m ->
                        HorizontalDivider(color = wt.line)
                        val current = m.month == YearMonth.from(today)
                        Row(
                            Modifier.fillMaxWidth().height(40.dp).clickable { onOpenMonth(m.month) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val name = m.month.month.getDisplayName(TextStyle.FULL_STANDALONE, ctx.locale)
                            Text(if (current) stringResource(R.string.year_so_far, name) else name, color = wt.ink, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1)
                            Text(if (m.hasData) fmtDur(m.worked) else "–", color = wt.ink2, fontSize = 14.sp, modifier = Modifier.width(76.dp), textAlign = TextAlign.End)
                            Text(
                                if (m.hasData) fmtSigned(m.overtime) else "–", color = if (m.hasData) diffColor(m.overtime) else wt.ink2,
                                fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(76.dp), textAlign = TextAlign.End,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** One bar per month: up = overtime, down = minus hours. Tap a month to open it. */
@Composable
private fun MonthBars(months: List<MonthStats>, today: LocalDate, onOpenMonth: (YearMonth) -> Unit) {
    val ctx = LocalContext.current
    val c = wt
    val maxAbs = months.maxOf { abs(it.overtime) }.coerceAtLeast(6 * 3_600_000L)
    val scaleH = ceil(maxAbs / 3_600_000.0).toInt()
    val thisMonth = YearMonth.from(today)
    WtCard {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.padding(horizontal = 4.dp)) {
                Text(stringResource(R.string.year_per_month), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.year_scale, scaleH), color = wt.ink2, fontSize = 11.sp)
            }
            Canvas(
                Modifier.fillMaxWidth().height(124.dp).pointerInput(months) {
                    detectTapGestures { o ->
                        val i = (o.x / (size.width / 12f)).toInt()
                        if (i in months.indices) onOpenMonth(months[i].month)
                    }
                },
            ) {
                val slot = size.width / 12f
                val mid = size.height / 2
                val half = mid - 2.dp.toPx()
                val bw = 16.dp.toPx().coerceAtMost(slot - 4.dp.toPx())
                val r = CornerRadius(5.dp.toPx())
                months.forEachIndexed { i, m ->
                    if (!m.hasData || m.overtime == 0L) return@forEachIndexed
                    val h = (abs(m.overtime).toFloat() / maxAbs * half).coerceAtLeast(2.dp.toPx())
                    val x = i * slot + (slot - bw) / 2
                    val alpha = if (m.month == thisMonth) .55f else 1f
                    val color = (if (m.overtime > 0) c.cLine else c.neg).copy(alpha = alpha * if (m.overtime > 0) .75f else .6f)
                    if (m.overtime > 0) drawRoundRect(color, Offset(x, mid - h), Size(bw, h + r.x), r)
                    else drawRoundRect(color, Offset(x, mid - r.x), Size(bw, h + r.x), r)
                }
                // Cover the rounded ends at the axis, then draw the axis.
                drawRect(c.card, Offset(0f, mid - 0.75.dp.toPx()), Size(size.width, 1.5.dp.toPx()))
                drawLine(c.ink2.copy(alpha = .4f), Offset(0f, mid), Offset(size.width, mid), 1.5.dp.toPx())
            }
            Row {
                months.forEach { m ->
                    Text(
                        m.month.month.getDisplayName(TextStyle.NARROW_STANDALONE, ctx.locale), color = if (m.month == thisMonth) wt.accentInk else wt.ink2,
                        fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                        fontWeight = if (m.month == thisMonth) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
private fun DaysOff(s: Snapshot, year: Int, today: LocalDate, onBook: () -> Unit) {
    val vacation = s.daysOfType(year, DayType.VACATION)
    val taken = vacation.count { !it.isAfter(today) }
    val booked = vacation.size - taken
    val vy = remember(s, year) { s.vacationYear(year) }
    val allowance = (vy.allowance + vy.carriedIn).coerceAtLeast(0)
    val left = vy.available(today)
    val dayMonth = rememberFmt(R.string.fmt_day_month)
    val otDays = s.daysOfType(year, DayType.OVERTIME_OFF)
    val otHours = otDays.sumOf { s.targetMinutesFor(it) * 60_000L }
    val sick = s.daysOfType(year, DayType.SICK).size
    val holidays = s.holidaysOnWorkdays(year)
    val company = remember(s, year) { s.companyDaysIn(year) }
    WtCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.year_days_off), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            val tiles = buildList<@Composable (Modifier) -> Unit> {
                add { m -> CountTile("${vacation.size}", stringResource(R.string.year_of_n, allowance),
                    stringResource(R.string.year_vacation_line, taken, booked, left), wt.butter, wt.onButter, m) }
                if (s.settings.overtimeOffDays || otDays.isNotEmpty()) add { m ->
                    CountTile("${otDays.size}", "= ${fmtDur(otHours)} h", stringResource(R.string.daytype_overtime_off), wt.lav, wt.onLav, m)
                }
                add { m -> CountTile("$sick", null, stringResource(R.string.daytype_sick), wt.grey, wt.onGrey, m) }
                add { m -> CountTile("$holidays", null, stringResource(R.string.year_public_holidays), wt.rose, wt.onRose, m) }
                if (s.settings.companyDaysOff || company > 0) add { m ->
                    CountTile("$company", null, stringResource(R.string.year_company_days), wt.rose, wt.onRose, m)
                }
            }
            tiles.chunked(2).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
                    if (row.size == 1) Box(Modifier.weight(1f))
                }
            }
            if (vy.carriedIn > 0) {
                Text(pluralStringResource(R.plurals.year_carried_in, vy.carriedIn, vy.carriedIn, year - 1), color = wt.ink2, fontSize = 12.sp)
            } else if (vy.carriedIn < 0) {
                Text(pluralStringResource(R.plurals.year_overdrawn, -vy.carriedIn, -vy.carriedIn, year - 1), color = wt.ink2, fontSize = 12.sp)
            }
            if (vy.lapsing > 0 && vy.expiry != null) {
                val date = vy.expiry.format(dayMonth)
                if (vy.stillUsable(today) > 0) {
                    Text(pluralStringResource(R.plurals.year_carry_lapsing, vy.lapsing, vy.lapsing, date), color = wt.ink2, fontSize = 12.sp)
                } else {
                    Text(pluralStringResource(R.plurals.year_carry_lapsed, vy.lapsing, vy.lapsing, date), color = wt.ink2, fontSize = 12.sp)
                }
            }
            if (vy.over > 0) {
                Text(stringResource(R.string.year_over_allowance, vy.over), color = wt.neg, fontSize = 12.sp)
            }
            PillButton(stringResource(R.string.book_title), onBook, wt.bg, wt.accentInk, icon = Icons.Filled.Add, height = 40.dp, padding = 14.dp)
        }
    }
}

@Composable
private fun CountTile(value: String, unit: String?, label: String, bg: Color, fg: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(bg).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, color = fg, fontSize = 20.sp, fontWeight = FontWeight.Medium)
            if (unit != null) Text(" $unit", color = fg, fontSize = 12.sp, modifier = Modifier.padding(bottom = 3.dp))
        }
        Text(label, color = fg, fontSize = 12.sp, lineHeight = 16.sp)
    }
}
