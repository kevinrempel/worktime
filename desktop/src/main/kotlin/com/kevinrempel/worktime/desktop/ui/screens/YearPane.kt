package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.MonthStats
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.desktop.Strings
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.trn
import com.kevinrempel.worktime.desktop.ui.ActivityTotals
import com.kevinrempel.worktime.desktop.ui.Hint
import com.kevinrempel.worktime.desktop.ui.Navigator
import com.kevinrempel.worktime.desktop.ui.PaneScaffold
import com.kevinrempel.worktime.desktop.ui.PeriodNav
import com.kevinrempel.worktime.desktop.ui.PillButton
import com.kevinrempel.worktime.desktop.ui.TextAction
import com.kevinrempel.worktime.desktop.ui.Tile
import com.kevinrempel.worktime.desktop.ui.WtCard
import com.kevinrempel.worktime.desktop.ui.dateFmt
import com.kevinrempel.worktime.desktop.ui.dayTypeColors
import com.kevinrempel.worktime.desktop.ui.diffColor
import com.kevinrempel.worktime.desktop.ui.label
import com.kevinrempel.worktime.desktop.ui.weekdayShort
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtSigned
import com.kevinrempel.worktime.ui.wt
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import kotlin.math.abs
import kotlin.math.ceil

/** Below this width the calendar shows 3 months per row (else 4), and the two lower cards stack. */
private val WIDE = 780.dp

/**
 * Year: overtime and balance, overtime per month, a calendar with every day coloured by its type,
 * days off and vacation, and the month table. Click a day to open it, a month to open the Month view.
 * "Book days off" opens the booking dialog; "Select in calendar" picks the range by clicking its first
 * and last day.
 */
@Composable
fun YearPane(app: DesktopApp, nav: Navigator) {
    val snap by app.snapshot.collectAsState()
    val now by app.now.collectAsState()
    val today = LocalDate.now()
    var year by remember { mutableIntStateOf(today.year) }
    var booking by remember { mutableStateOf<Pair<LocalDate, LocalDate>?>(null) }
    var picking by remember { mutableStateOf(false) }
    var pickStart by remember { mutableStateOf<LocalDate?>(null) }
    val s = snap
    PaneScaffold(
        tr("tab_year"),
        actions = {
            if (s != null) {
                TextAction(
                    if (picking) tr("cancel") else tr("dt_book_pick"),
                    { picking = !picking; pickStart = null }, icon = Icons.Filled.DateRange,
                )
                PillButton(
                    tr("book_title"),
                    { picking = false; pickStart = null; booking = s.defaultRange(year, today) },
                    wt.accent, wt.onAccent, icon = Icons.Filled.Add, height = 40.dp, padding = 14.dp,
                )
            }
        },
        maxWidth = 1200.dp,
    ) {
        if (s == null) return@PaneScaffold
        // Next year only up to the coming one (to see booked days).
        PeriodNav(
            "$year", { year-- }, { year++ }, if (year != today.year) ({ year = today.year }) else null,
            nextEnabled = year <= today.year,
        )
        val months = remember(s, year, now / 60_000) { s.yearStats(year, today, now) }
        val past = year < today.year
        val carried = remember(s, year) { s.balanceUntil(LocalDate.of(year - 1, 12, 31), now) }
        val balance = remember(s, year, today) {
            if (past) s.balanceUntil(LocalDate.of(year, 12, 31), now) else s.balanceUntil(today.minusDays(1), now)
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(
                tr("year_overtime_in", year), fmtSigned(months.sumOf { it.overtime }), tr("year_worked", fmtDur(months.sumOf { it.worked })),
                wt.lav, wt.onLav, Modifier.weight(1f).fillMaxHeight(),
            )
            Tile(
                tr(if (past) "year_balance_end" else "year_balance_now"), fmtSigned(balance),
                if (year == today.year || past) tr("year_carried", fmtSigned(carried), year - 1) else tr("until_yesterday"),
                wt.card, wt.ink, Modifier.weight(1f).fillMaxHeight(),
            )
        }
        MonthBars(months, today) { nav.openMonth(it) }
        if (picking) {
            Hint(if (pickStart == null) tr("dt_book_pick_first") else tr("dt_book_pick_last"))
        }
        YearCalendar(s, year, today, picking, pickStart, nav) { d ->
            val first = pickStart
            if (first == null) pickStart = d
            else {
                booking = minOf(first, d) to maxOf(first, d)
                picking = false
                pickStart = null
            }
        }
        BoxWithConstraints {
            if (maxWidth >= WIDE) {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DaysOff(s, year, today, Modifier.weight(1f).fillMaxHeight())
                    MonthTable(months, today, Modifier.weight(1f).fillMaxHeight()) { nav.openMonth(it) }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    DaysOff(s, year, today, Modifier.fillMaxWidth())
                    MonthTable(months, today, Modifier.fillMaxWidth()) { nav.openMonth(it) }
                }
            }
        }
        val byActivity = s.byActivity(generateSequence(LocalDate.of(year, 1, 1)) { it.plusDays(1) }.takeWhile { it.year == year }.asIterable())
        if (byActivity.isNotEmpty()) {
            WtCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(tr("year_by_activity"), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    ActivityTotals(byActivity)
                }
            }
        }
    }
    booking?.let { (from, to) -> snap?.let { BookDaysDialog(app, it, from, to) { booking = null } } }
}

/** The booking dialog's first day: the next free workday (after the year's start when it lies ahead). */
private fun Snapshot.defaultRange(year: Int, today: LocalDate): Pair<LocalDate, LocalDate> {
    val d = firstBookableDay(if (year > today.year) LocalDate.of(year, 1, 1).minusDays(1) else today)
    return d to d
}

/** One bar per month: up = overtime, down = minus hours. Click a month to open it. */
@Composable
private fun MonthBars(months: List<MonthStats>, today: LocalDate, onOpenMonth: (YearMonth) -> Unit) {
    val c = wt
    val maxAbs = months.maxOf { abs(it.overtime) }.coerceAtLeast(6 * 3_600_000L)
    val scaleH = ceil(maxAbs / 3_600_000.0).toInt()
    val thisMonth = YearMonth.from(today)
    WtCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row {
                Text(tr("year_per_month"), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text(tr("year_scale", scaleH), color = wt.ink2, fontSize = 11.sp)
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
                val bw = 28.dp.toPx().coerceAtMost(slot - 4.dp.toPx())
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
                        monthName(m.month, TextStyle.SHORT_STANDALONE), color = if (m.month == thisMonth) wt.accentInk else wt.ink2,
                        fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                        fontWeight = if (m.month == thisMonth) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

private fun monthName(m: YearMonth, style: TextStyle): String =
    m.month.getDisplayName(style, Strings.locale).trimEnd('.')

/** Twelve small months, each day coloured by its type like on the phone; today ringed. */
@Composable
private fun YearCalendar(
    s: Snapshot, year: Int, today: LocalDate, picking: Boolean, pickStart: LocalDate?, nav: Navigator, onPick: (LocalDate) -> Unit,
) {
    WtCard(Modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.padding(16.dp)) {
            val cols = if (maxWidth >= WIDE) 4 else 3
            val gap = 18.dp
            val monthWidth = (maxWidth - gap * (cols - 1)) / cols
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                (1..12).chunked(cols).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        row.forEach { m ->
                            MiniMonth(s, YearMonth.of(year, m), today, picking, pickStart, monthWidth, nav, onPick)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniMonth(
    s: Snapshot, month: YearMonth, today: LocalDate, picking: Boolean, pickStart: LocalDate?, width: Dp, nav: Navigator,
    onPick: (LocalDate) -> Unit,
) {
    val cell = width / 7
    val lead = month.atDay(1).dayOfWeek.value - 1
    val weeks = (lead + month.lengthOfMonth() + 6) / 7
    val current = month == YearMonth.from(today)
    Column(Modifier.width(width)) {
        Text(
            monthName(month, TextStyle.FULL_STANDALONE), fontSize = 14.sp, fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
            color = if (current) wt.accentInk else wt.ink,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { nav.openMonth(month) }.padding(horizontal = 4.dp, vertical = 2.dp),
        )
        Row(Modifier.padding(top = 4.dp)) {
            DayOfWeek.entries.forEach { dow ->
                Text(
                    weekdayShort(LocalDate.of(2024, 1, 1).plusDays(dow.ordinal.toLong())), color = wt.ink2, fontSize = 10.sp,
                    textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.width(cell),
                )
            }
        }
        repeat(weeks) { w ->
            Row {
                repeat(7) { i ->
                    val day = w * 7 + i - lead + 1
                    if (day !in 1..month.lengthOfMonth()) Box(Modifier.width(cell).height(cell))
                    else DayCell(s, month.atDay(day), today, picking, pickStart, cell, nav, onPick)
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    s: Snapshot, d: LocalDate, today: LocalDate, picking: Boolean, pickStart: LocalDate?, size: Dp, nav: Navigator,
    onPick: (LocalDate) -> Unit,
) {
    val type = s.dayType(d)
    val off = type != DayType.WORK
    val (bg, fg) = if (off) dayTypeColors(type) else Color.Transparent to (if (s.isWorkday(d)) wt.ink else wt.ink2)
    val shape = RoundedCornerShape(8.dp)
    val ring = when {
        d == pickStart -> Modifier.border(2.dp, wt.accentInk, shape)
        d == today -> Modifier.border(1.5.dp, wt.accentInk, shape)
        else -> Modifier
    }
    Box(
        Modifier.padding(1.dp).width(size - 2.dp).height(size - 2.dp).clip(shape).background(bg).then(ring)
            .clickable { if (picking) onPick(d) else nav.openDay(d) },
        contentAlignment = Alignment.Center,
    ) {
        Text("${d.dayOfMonth}", color = fg, fontSize = 11.sp, fontWeight = if (off || d == today) FontWeight.Medium else FontWeight.Normal)
    }
}

@Composable
private fun DaysOff(s: Snapshot, year: Int, today: LocalDate, modifier: Modifier) {
    val vacation = s.daysOfType(year, DayType.VACATION)
    val taken = vacation.count { !it.isAfter(today) }
    val booked = vacation.size - taken
    val vy = remember(s, year) { s.vacationYear(year) }
    val allowance = (vy.allowance + vy.carriedIn).coerceAtLeast(0)
    val left = vy.available(today)
    val dayMonth = dateFmt("fmt_day_month")
    val otDays = s.daysOfType(year, DayType.OVERTIME_OFF)
    val otHours = otDays.sumOf { s.targetMinutesFor(it) * 60_000L }
    val sick = s.daysOfType(year, DayType.SICK).size
    val holidays = s.holidaysOnWorkdays(year)
    val company = remember(s, year) { s.companyDaysIn(year) }
    WtCard(modifier) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("year_days_off"), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            val tiles = buildList<@Composable (Modifier) -> Unit> {
                add { m -> CountTile("$taken", tr("year_of_n", allowance), tr("year_vacation_line", booked, left.coerceAtLeast(0)), wt.butter, wt.onButter, m) }
                if (s.settings.overtimeOffDays || otDays.isNotEmpty()) add { m ->
                    CountTile("${otDays.size}", "= ${fmtDur(otHours)} h", tr("daytype_overtime_off"), wt.lav, wt.onLav, m)
                }
                add { m -> CountTile("$sick", null, tr("daytype_sick"), wt.grey, wt.onGrey, m) }
                add { m -> CountTile("$holidays", null, tr("year_public_holidays"), wt.rose, wt.onRose, m) }
                if (s.settings.companyDaysOff || company > 0) add { m ->
                    CountTile("$company", null, tr("year_company_days"), wt.rose, wt.onRose, m)
                }
            }
            tiles.chunked(2).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
                    if (row.size == 1) Box(Modifier.weight(1f))
                }
            }
            if (vy.carriedIn > 0) {
                Text(trn("year_carried_in", vy.carriedIn, vy.carriedIn, year - 1), color = wt.ink2, fontSize = 12.sp)
            } else if (vy.carriedIn < 0) {
                Text(trn("year_overdrawn", -vy.carriedIn, -vy.carriedIn, year - 1), color = wt.ink2, fontSize = 12.sp)
            }
            if (vy.lapsing > 0 && vy.expiry != null) {
                val date = vy.expiry.format(dayMonth)
                if (vy.stillUsable(today) > 0) {
                    Text(trn("year_carry_lapsing", vy.lapsing, vy.lapsing, date), color = wt.ink2, fontSize = 12.sp)
                } else {
                    Text(trn("year_carry_lapsed", vy.lapsing, vy.lapsing, date), color = wt.ink2, fontSize = 12.sp)
                }
            }
            if (left < 0) {
                Text(tr("year_over_allowance", -left), color = wt.neg, fontSize = 12.sp)
            }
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

@Composable
private fun MonthTable(months: List<MonthStats>, today: LocalDate, modifier: Modifier, onOpenMonth: (YearMonth) -> Unit) {
    WtCard(modifier) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Row(Modifier.padding(top = 8.dp, bottom = 4.dp)) {
                Text(tr("year_month"), color = wt.ink2, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text(tr("day_worked"), color = wt.ink2, fontSize = 12.sp, modifier = Modifier.width(100.dp), textAlign = TextAlign.End)
                Text(tr("overtime"), color = wt.ink2, fontSize = 12.sp, modifier = Modifier.width(100.dp), textAlign = TextAlign.End)
            }
            months.forEach { m ->
                HorizontalDivider(color = wt.line)
                val current = m.month == YearMonth.from(today)
                Row(
                    Modifier.fillMaxWidth().height(34.dp).clickable { onOpenMonth(m.month) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val name = monthName(m.month, TextStyle.FULL_STANDALONE)
                    Text(if (current) tr("year_so_far", name) else name, color = wt.ink, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1)
                    Text(if (m.hasData) fmtDur(m.worked) else "–", color = wt.ink2, fontSize = 14.sp, modifier = Modifier.width(100.dp), textAlign = TextAlign.End)
                    Text(
                        if (m.hasData) fmtSigned(m.overtime) else "–", color = if (m.hasData) diffColor(m.overtime) else wt.ink2,
                        fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(100.dp), textAlign = TextAlign.End,
                    )
                }
            }
        }
    }
}
