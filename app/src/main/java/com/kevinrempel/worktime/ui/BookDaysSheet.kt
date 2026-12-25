package com.kevinrempel.worktime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtSigned
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/** Chips for each day are shown up to this many days; longer ranges get only the summary. */
private const val MAX_CHIP_DAYS = 21

/**
 * "Book days off": a date range as vacation or overtime off. Weekends and public holidays in the
 * range are skipped. Overtime off is only offered with the setting on.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookDaysSheet(s: Snapshot, start: LocalDate, onBook: (List<LocalDate>, DayType) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val today = LocalDate.now()
    var from by remember { mutableStateOf(start) }
    var to by remember { mutableStateOf(start) }
    var type by remember { mutableStateOf(DayType.VACATION) }
    var picking by remember { mutableStateOf<Boolean?>(null) } // true = From, false = To
    val types = buildList {
        add(DayType.VACATION)
        if (s.settings.overtimeOffDays) add(DayType.OVERTIME_OFF)
        if (s.settings.companyDaysOff) add(DayType.COMPANY)
    }
    if (type !in types) type = DayType.VACATION
    val dateFmt = rememberFmt(R.string.fmt_day_title)
    val chipFmt = rememberFmt(R.string.fmt_day_only)

    val days = s.bookableDays(from, to)
    val span = ChronoUnit.DAYS.between(from, to).toInt() + 1
    val skipped = span - days.size
    val (typeBg, typeFg) = dayTypeColors(type)

    Sheet(onDismiss) {
        SheetTitle(stringResource(R.string.book_title))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DateBox(stringResource(R.string.book_from), dateFmt.format(from), Modifier.weight(1f)) { picking = true }
            DateBox(stringResource(R.string.book_to), dateFmt.format(to), Modifier.weight(1f)) { picking = false }
        }
        if (span <= MAX_CHIP_DAYS) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                var d = from
                while (!d.isAfter(to)) {
                    val booked = d in days
                    Column(
                        Modifier.width(44.dp).height(52.dp).clip(RoundedCornerShape(12.dp)).background(if (booked) typeBg else wt.bg),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        val fg = if (booked) typeFg else wt.ink2
                        Text(ctx.weekdayShort(d), color = fg, fontSize = 12.sp)
                        Text(chipFmt.format(d), color = fg, fontSize = 15.sp, fontWeight = if (booked) FontWeight.Medium else FontWeight.Normal)
                    }
                    d = d.plusDays(1)
                }
            }
        }
        if (types.size > 1) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.book_take_as), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                PillSelector(
                    types, type, { type = it }, { ctx.dayTypeLabel(it) },
                    container = wt.bg, selectedBg = { dayTypeColors(it).first }, selectedFg = { dayTypeColors(it).second },
                )
            }
        }

        val skippedText = if (skipped > 0) " " + stringResource(R.string.book_skipped) else ""
        if (type == DayType.OVERTIME_OFF) {
            val delta = s.bookingDelta(days, type, today)
            val now = System.currentTimeMillis()
            val before = remember(s, today) { s.balanceUntil(today.minusDays(1), now) }
            val after = before + delta
            InfoBox {
                InfoLine(pluralStringResource(R.plurals.book_workdays, days.size, days.size) + skippedText, fmtSigned(delta), bold = false)
                InfoLine(stringResource(R.string.book_balance_now), fmtSigned(before), bold = false)
                HorizontalDivider(color = wt.line)
                InfoLine(stringResource(R.string.book_balance_after), fmtSigned(after), bold = true, color = diffColor(after))
            }
            if (after < 0 && delta < 0) Warning(stringResource(R.string.book_short, fmtDur(-after)))
        } else if (type == DayType.COMPANY) {
            InfoBox {
                Text(pluralStringResource(R.plurals.book_company_days, days.size, days.size) + skippedText, color = wt.ink2, fontSize = 14.sp, lineHeight = 20.sp)
            }
        } else {
            // Per calendar year, counting this booking as booked (it also changes what carries into later years).
            val left = remember(s, days, today) {
                days.map { it.year }.distinct().sorted().map { year ->
                    val v = s.vacationYear(year, days)
                    year to (v.available(today) to (v.allowance + v.carriedIn).coerceAtLeast(0))
                }
            }
            InfoBox {
                Text(pluralStringResource(R.plurals.book_vacation_days, days.size, days.size) + skippedText, color = wt.ink2, fontSize = 14.sp, lineHeight = 20.sp)
                left.forEach { (year, v) ->
                    Text(stringResource(R.string.book_left, v.first.coerceAtLeast(0), v.second, year), color = wt.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
            left.firstOrNull { it.second.first < 0 }?.let { (year, v) -> val n = -v.first; Warning(pluralStringResource(R.plurals.book_over_allowance, n, n, year)) }
        }

        SheetActions(
            pluralStringResource(R.plurals.book_n_days, days.size, days.size),
            { onBook(days, type) }, onDismiss, confirmEnabled = days.isNotEmpty(),
        )
    }

    picking?.let { isFrom ->
        DateDialog(if (isFrom) from else to, onDismiss = { picking = null }) { d ->
            if (isFrom) { from = d; if (to.isBefore(d)) to = d } else { to = d; if (from.isAfter(d)) from = d }
            picking = null
        }
    }
}

@Composable
internal fun DateBox(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).border(1.dp, wt.line, RoundedCornerShape(14.dp)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(label, color = wt.ink2, fontSize = 12.sp)
        Text(value, color = wt.ink, fontSize = 15.sp, maxLines = 1)
    }
}

@Composable
private fun InfoBox(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(wt.bg).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}

@Composable
private fun InfoLine(label: String, value: String, bold: Boolean, color: Color = wt.ink) {
    Row {
        Text(label, color = if (bold) wt.ink else wt.ink2, fontSize = 14.sp, fontWeight = if (bold) FontWeight.Medium else FontWeight.Normal, modifier = Modifier.weight(1f))
        Text(value, color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Warning(text: String) {
    Text(
        text, color = wt.onHome, fontSize = 13.sp, lineHeight = 18.sp,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(wt.home).padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

/** Material date picker for one date (the picker works in UTC millis). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateDialog(initial: LocalDate, onDismiss: () -> Unit, onPicked: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextAction("OK", {
                state.selectedDateMillis?.let { onPicked(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } ?: onDismiss()
            })
        },
        dismissButton = { TextAction(stringResource(R.string.cancel), onDismiss, color = wt.ink2) },
    ) { DatePicker(state = state) }
}

/** Where the booking sheet starts: the first workday after today that isn't off yet. */
fun Snapshot.firstBookableDay(after: LocalDate): LocalDate {
    var d = after.plusDays(1)
    repeat(60) {
        if (isWorkday(d) && dayType(d) == DayType.WORK) return d
        d = d.plusDays(1)
    }
    return after.plusDays(1)
}
