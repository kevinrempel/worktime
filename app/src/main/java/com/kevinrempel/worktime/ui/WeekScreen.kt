package com.kevinrempel.worktime.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BeachAccess
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.ContentCopy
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.NextDayOff
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtSigned
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun WeekScreen(vm: MainViewModel, onOpenDay: (LocalDate) -> Unit) {
    val snap by vm.snapshot.collectAsState()
    val now by vm.now.collectAsState()
    val ctx = LocalContext.current
    val today = LocalDate.now()
    val thisMonday = today.with(DayOfWeek.MONDAY)
    // Swipe left/right for other weeks; the pager keeps the shown week.
    val pager = rememberPeriodPager()
    val scope = rememberCoroutineScope()
    fun go(page: Int) { scope.launch { pager.animateScrollToPage(page) } }
    val s = snap ?: return
    val dayMonth = rememberFmt(R.string.fmt_day_month)
    val dayShort = rememberFmt(R.string.fmt_weekday_day)
    var booking by rememberSaveable { mutableStateOf(false) }
    if (booking) {
        // Start on the shown week when it lies ahead, else on the next free workday.
        val shown = thisMonday.plusWeeks((pager.currentPage - PAGER_NOW).toLong())
        val start = s.firstBookableDay(maxOf(today, shown.minusDays(1)))
        BookDaysSheet(s, start, { ds, t -> vm.bookDays(ds, t); booking = false }, { booking = false })
    }

    var jumping by rememberSaveable { mutableStateOf(false) }
    if (jumping) {
        val shown = thisMonday.plusWeeks((pager.currentPage - PAGER_NOW).toLong())
        WeekJumpDialog(s, shown, { m ->
            jumping = false
            scope.launch { pager.scrollToPage(PAGER_NOW + ChronoUnit.WEEKS.between(thisMonday, m).toInt()) }
        }, { jumping = false })
    }

    Scaffold(
        containerColor = wt.bg,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_week), fontWeight = FontWeight.Medium) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = wt.bg, scrolledContainerColor = wt.bg),
            )
        },
    ) { inner ->
    HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { it }) { page ->
    val monday = thisMonday.plusWeeks((page - PAGER_NOW).toLong())
    val days = (0L..6L).map { monday.plusDays(it) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp, top = inner.calculateTopPadding()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ---- Week navigation ----
        item {
            PeriodHeader(
                stringResource(R.string.week_n_year, monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR), monday.get(IsoFields.WEEK_BASED_YEAR)),
                rangeText(ctx, monday, monday.plusDays(6)), stringResource(R.string.week_prev), stringResource(R.string.week_next),
                { go(page - 1) }, { go(page + 1) }, { jumping = true },
                if (monday != thisMonday) stringResource(R.string.week_back_to_this) else null, { go(PAGER_NOW) },
            )
        }

        // ---- Total, bars, places ----
        item {
            val worked = days.sumOf { s.workedOn(it, now) }
            val target = days.sumOf { s.targetOn(it) }
            val targetSoFar = days.filter { !it.isAfter(today) }.sumOf { s.targetOn(it) }
            val byPlace = s.byPlace(days, now)
            WtCard {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.week_worked), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(fmtDur(worked), fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold, color = wt.ink)
                        Text("  " + stringResource(R.string.of_h, fmtDur(target)), fontSize = 14.sp, color = wt.ink2, modifier = Modifier.padding(bottom = 5.dp).weight(1f))
                        // Past weeks: against the whole target. This week: against the target up to today.
                        val diff = worked - targetSoFar
                        Text(fmtSigned(diff), color = diffColor(diff), fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 5.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    WeekBars(s, days, today, now, onOpenDay, height = 100.dp)
                    Spacer(Modifier.height(12.dp))
                    PlaceTotals(s.placesFor(byPlace).filter { (byPlace[it] ?: 0L) > 0 || !it.archived }, byPlace)
                    val byActivity = s.byActivity(days)
                    if (byActivity.isNotEmpty()) {
                        HorizontalDivider(color = wt.line, modifier = Modifier.padding(vertical = 10.dp))
                        ActivityTotals(byActivity)
                    }
                }
            }
        }

        // ---- Overtime and next day off ----
        item {
            val balance = remember(s, today) { s.balanceUntil(today.minusDays(1), System.currentTimeMillis()) }
            val next = s.nextDayOff(today)
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile(
                    stringResource(R.string.overtime), fmtSigned(balance), stringResource(R.string.until_yesterday),
                    wt.lav, wt.onLav, Modifier.weight(1f).fillMaxHeight(), Icons.AutoMirrored.Filled.TrendingUp,
                )
                val inDays = next?.let { ChronoUnit.DAYS.between(today, it.first).toInt() }
                val inText = inDays?.let { pluralStringResource(R.plurals.in_days, it, it) }
                when (next) {
                    is NextDayOff.Booked -> {
                        val (bg, fg) = dayTypeColors(next.type)
                        Tile(
                            stringResource(R.string.next_day_off), ctx.dayTypeLabel(next.type),
                            (if (next.last == next.first) dayMonth.format(next.first) else rangeText(ctx, next.first, next.last)) + " · " + inText,
                            bg, fg, Modifier.weight(1f).fillMaxHeight(), Icons.Filled.BeachAccess, valueSize = 18,
                        )
                    }
                    is NextDayOff.PublicHoliday -> Tile(
                        stringResource(R.string.next_day_off), ctx.holidayName(next.holiday),
                        dayShort.format(next.first) + " · " + inText,
                        wt.rose, wt.onRose, Modifier.weight(1f).fillMaxHeight(), Icons.Filled.Celebration, valueSize = 18,
                    )
                    null -> Tile(
                        stringResource(R.string.next_day_off), "–", null,
                        wt.rose, wt.onRose, Modifier.weight(1f).fillMaxHeight(), Icons.Filled.Celebration, valueSize = 18,
                    )
                }
            }
        }

        item {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                TextAction(stringResource(R.string.book_title), { booking = true }, icon = Icons.Filled.Add)
            }
        }

        // ---- What I did this week ----
        item {
            WtCard {
                Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.what_i_did_week), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        TextAction(stringResource(R.string.copy), {
                            copyToClipboard(ctx, weekText(ctx, s, monday, now))
                            // Android 13+ confirms copies itself.
                            if (Build.VERSION.SDK_INT < 33) vm.message(ctx.getString(R.string.copied))
                        }, icon = Icons.Filled.ContentCopy)
                    }
                    groupDays(s, days, now).forEachIndexed { i, group ->
                        if (i > 0) HorizontalDivider(color = wt.line, modifier = Modifier.padding(end = 8.dp))
                        WeekDayRow(s, group, today, now, onOpenDay)
                    }
                }
            }
        }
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
private fun WeekDayRow(s: Snapshot, group: List<LocalDate>, today: LocalDate, now: Long, onOpenDay: (LocalDate) -> Unit) {
    val ctx = LocalContext.current
    val dayFmt = rememberFmt(R.string.fmt_weekday_day)
    val d = group.first()
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpenDay(d) }
            .padding(end = 8.dp, top = 10.dp, bottom = 10.dp),
    ) {
        if (group.size > 1) {
            Text(
                dayFmt.format(group.first()) + " – " + dayFmt.format(group.last()) + " · " + stringResource(R.string.weekend),
                color = wt.ink2, fontSize = 13.5.sp,
            )
            return@Column
        }
        val w = s.workedOn(d, now)
        val t = s.targetOn(d)
        val type = s.dayType(d)
        val future = d.isAfter(today)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                dayFmt.format(d) + if (d == today) " · " + stringResource(R.string.today_lc) else "",
                color = if (d == today) wt.accentInk else wt.ink, fontWeight = FontWeight.Medium, fontSize = 14.sp, modifier = Modifier.weight(1f),
            )
            if (type != DayType.WORK) {
                val (bg, fg) = dayTypeColors(type)
                Text(ctx.typeLabel(s, d), color = fg, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                    modifier = Modifier.padding(end = 8.dp).clip(RoundedCornerShape(10.dp)).background(bg).padding(horizontal = 8.dp, vertical = 2.dp))
            }
            if (w > 0 || (t > 0 && !future)) {
                Text(fmtDur(w), color = wt.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.padding(start = 8.dp))
                when {
                    d == today -> Text(stringResource(R.string.so_far), color = wt.ink2, fontSize = 12.sp)
                    t == 0L -> Text(stringResource(R.string.overtime_badge, fmtDur(w)), color = wt.pos, fontSize = 12.sp)
                    else -> Text(if (w == t) "±0:00" else fmtSigned(w - t), color = diffColor(w - t), fontSize = 12.sp)
                }
            }
        }
        val points = s.tasksOn(d)
        if (points.isNotEmpty()) TaskPoints(points, s, Modifier.padding(top = 4.dp))
        else if (!future && (w > 0 || t > 0)) Text(stringResource(R.string.no_notes), color = wt.ink2, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

/** "14 – 20 December", "28 December – 3 January", "21 Dec 2026 – 2 Jan 2027". */
fun rangeText(ctx: Context, a: LocalDate, b: LocalDate): String = when {
    a.year != b.year -> ctx.dateFmt(R.string.fmt_day_month_year).format(a) + " – " + ctx.dateFmt(R.string.fmt_day_month_year).format(b)
    a.month != b.month -> ctx.dateFmt(R.string.fmt_day_month).format(a) + " – " + ctx.dateFmt(R.string.fmt_day_month).format(b)
    else -> ctx.dateFmt(R.string.fmt_day_only).format(a) + " – " + ctx.dateFmt(R.string.fmt_day_month).format(b)
}

/** The week as plain text for a weekly report. */
fun weekText(ctx: Context, s: Snapshot, monday: LocalDate, now: Long): String {
    val dayFmt = ctx.dateFmt(R.string.fmt_weekday_day)
    val days = (0L..6L).map { monday.plusDays(it) }
    val sb = StringBuilder()
    sb.append(ctx.getString(R.string.week_n, monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)))
        .append(" (").append(rangeText(ctx, monday, monday.plusDays(6))).append(")\n")
    sb.append(ctx.getString(R.string.week_copy_total, fmtDur(days.sumOf { s.workedOn(it, now) }))).append('\n')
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

fun copyToClipboard(ctx: Context, text: String) {
    val cm = ctx.getSystemService(ClipboardManager::class.java)
    cm.setPrimaryClip(ClipData.newPlainText("WorkTime", text))
}
