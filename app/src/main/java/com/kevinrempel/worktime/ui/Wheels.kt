package com.kevinrempel.worktime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.R
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.IsoFields
import java.util.Locale
import kotlin.math.abs

private val WHEEL_ITEM = 40.dp
private const val WHEEL_VISIBLE = 5
private const val WHEEL_LOOPS = 2000

/** Index of the item closest to the middle of the wheel. */
private fun centerIndex(state: LazyListState): Int {
    val info = state.layoutInfo
    val c = (info.viewportStartOffset + info.viewportEndOffset) / 2
    return info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - c) }?.index ?: state.firstVisibleItemIndex
}

/**
 * One drum of an iOS-style scroll wheel. [loop] = endless (hours, minutes).
 * Calls [onSelected] with the index in [labels] whenever another item reaches the middle.
 */
@Composable
fun WheelColumn(
    labels: List<String>, selected: Int, onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier, loop: Boolean = false,
) {
    val n = labels.size
    val total = if (loop) n * WHEEL_LOOPS else n
    val start = if (loop) total / 2 - (total / 2) % n + selected else selected.coerceIn(0, n - 1)
    val state = rememberLazyListState(start)
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val report by rememberUpdatedState(onSelected)
    LaunchedEffect(state) {
        snapshotFlow { centerIndex(state) }.distinctUntilChanged().drop(1).collect {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            report(it % n)
        }
    }
    LazyColumn(
        modifier.height(WHEEL_ITEM * WHEEL_VISIBLE),
        state = state,
        flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Center),
        contentPadding = PaddingValues(vertical = WHEEL_ITEM * (WHEEL_VISIBLE / 2)),
    ) {
        items(total) { i ->
            Box(
                Modifier.fillMaxWidth().height(WHEEL_ITEM)
                    .graphicsLayer {
                        // Tilt and fade items away from the middle, like a drum.
                        val info = state.layoutInfo
                        val item = info.visibleItemsInfo.firstOrNull { it.index == i } ?: return@graphicsLayer
                        val c = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                        val d = ((item.offset + item.size / 2f - c) / item.size).coerceIn(-3f, 3f)
                        rotationX = -d * 20f
                        alpha = (1f - abs(d) * 0.3f).coerceAtLeast(0.15f)
                        val sc = 1f - abs(d) * 0.07f
                        scaleX = sc; scaleY = sc
                    }
                    .clickable(remember { MutableInteractionSource() }, indication = null) {
                        scope.launch { state.animateScrollToItem(i) }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(labels[i % n], fontSize = 22.sp, fontWeight = FontWeight.Medium, color = wt.ink, maxLines = 1)
            }
        }
    }
}

/** Wheels side by side over a band that marks the chosen row. */
@Composable
fun WheelFrame(content: @Composable RowScope.() -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(WHEEL_ITEM).clip(RoundedCornerShape(12.dp)).background(wt.card2))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

/** Dialog with wheels: [content] holds the [WheelFrame] and anything below it. */
@Composable
fun WheelDialog(title: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = wt.card,
        title = { Text(title, fontWeight = FontWeight.SemiBold, fontSize = 20.sp) },
        text = { Column { content() } },
        confirmButton = { TextAction(confirm, onConfirm) },
        dismissButton = { TextAction(stringResource(R.string.cancel), onDismiss, color = wt.ink2) },
    )
}

private val HOURS = (0..23).map { "%02d".format(it) }
private val MINUTES = (0..59).map { "%02d".format(it) }

/** A pending time pick: shows a wheel dialog, then calls [onPicked]. */
data class TimePick(val title: String, val initial: LocalTime, val onPicked: (LocalTime) -> Unit)

@Composable
fun TimePickHost(pick: TimePick?, onClose: () -> Unit) {
    if (pick == null) return
    key(pick) {
        var h by remember { mutableIntStateOf(pick.initial.hour) }
        var m by remember { mutableIntStateOf(pick.initial.minute) }
        WheelDialog(pick.title, stringResource(R.string.done), {
            onClose()
            pick.onPicked(LocalTime.of(h, m))
        }, onClose) {
            WheelFrame {
                WheelColumn(HOURS, h, { h = it }, Modifier.width(72.dp), loop = true)
                Text(":", fontSize = 22.sp, fontWeight = FontWeight.Medium, color = wt.ink)
                WheelColumn(MINUTES, m, { m = it }, Modifier.width(72.dp), loop = true)
            }
        }
    }
}

/** Years offered in the jump dialogs. */
private fun jumpYears(): List<Int> { val y = LocalDate.now().year; return (y - 10..y + 1).toList() }

/** Monday of ISO week [week] in week-based year [year] (week clamped to the year's last week). */
fun mondayOfWeek(year: Int, week: Int): LocalDate {
    val last = LocalDate.of(year, 12, 28).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
    return LocalDate.of(year, 1, 4).with(IsoFields.WEEK_OF_WEEK_BASED_YEAR, week.coerceIn(1, last).toLong()).with(DayOfWeek.MONDAY)
}

/** Pick a calendar week and year; shows the chosen week's dates below the wheels. */
@Composable
fun WeekJumpDialog(current: LocalDate, onGo: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val years = remember { jumpYears() }
    var w by remember { mutableIntStateOf(current.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) - 1) }
    var y by remember { mutableIntStateOf(years.indexOf(current.get(IsoFields.WEEK_BASED_YEAR)).coerceAtLeast(0)) }
    val monday = mondayOfWeek(years[y], w + 1)
    WheelDialog(stringResource(R.string.jump_week), stringResource(R.string.jump_go), { onGo(monday) }, onDismiss) {
        WheelFrame {
            WheelColumn((1..53).map { ctx.getString(R.string.week_n, it) }, w, { w = it }, Modifier.width(120.dp), loop = true)
            WheelColumn(years.map { "$it" }, y, { y = it }, Modifier.width(90.dp))
        }
        Text(
            rangeText(ctx, monday, monday.plusDays(6)), color = wt.ink2, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp), textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun MonthJumpDialog(current: YearMonth, onGo: (YearMonth) -> Unit, onDismiss: () -> Unit) {
    val years = remember { jumpYears() }
    val months = remember { Month.entries.map { it.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()).replaceFirstChar(Char::titlecase) } }
    var m by remember { mutableIntStateOf(current.monthValue - 1) }
    var y by remember { mutableIntStateOf(years.indexOf(current.year).coerceAtLeast(0)) }
    WheelDialog(stringResource(R.string.jump_month), stringResource(R.string.jump_go), { onGo(YearMonth.of(years[y], m + 1)) }, onDismiss) {
        WheelFrame {
            WheelColumn(months, m, { m = it }, Modifier.width(140.dp), loop = true)
            WheelColumn(years.map { "$it" }, y, { y = it }, Modifier.width(90.dp))
        }
    }
}

@Composable
fun YearJumpDialog(current: Int, onGo: (Int) -> Unit, onDismiss: () -> Unit) {
    val years = remember { jumpYears() }
    var y by remember { mutableIntStateOf(years.indexOf(current).coerceAtLeast(0)) }
    WheelDialog(stringResource(R.string.jump_year), stringResource(R.string.jump_go), { onGo(years[y]) }, onDismiss) {
        WheelFrame { WheelColumn(years.map { "$it" }, y, { y = it }, Modifier.width(110.dp)) }
    }
}

/** Week/month/year title that opens a jump dialog when tapped; the small arrow hints at that. */
@Composable
fun PeriodTitle(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = stringResource(R.string.jump_hint), onClick = onClick)
            .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
        Icon(Icons.Filled.ArrowDropDown, null, tint = wt.ink2)
    }
}

/**
 * The one header style of the Week, Month and Year tabs: arrows at the edges, the tappable
 * [title] (plus optional [subtitle]) in the middle, and "Back to this …" when [backText] is given.
 */
@Composable
fun PeriodHeader(
    title: String, subtitle: String?, prevLabel: String, nextLabel: String,
    onPrev: () -> Unit, onNext: () -> Unit, onPick: () -> Unit,
    backText: String?, onBack: () -> Unit, nextEnabled: Boolean = true,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = onPrev) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, prevLabel, tint = wt.ink2) }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                PeriodTitle(onPick) {
                    Text(title, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = wt.ink)
                    if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = wt.ink2)
                }
            }
            IconButton(onClick = onNext, enabled = nextEnabled) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, nextLabel, tint = if (nextEnabled) wt.ink2 else wt.line)
            }
        }
        if (backText != null) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TextAction(backText, onBack) }
    }
}
