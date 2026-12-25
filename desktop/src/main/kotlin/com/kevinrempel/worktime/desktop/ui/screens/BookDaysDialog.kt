package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.trn
import com.kevinrempel.worktime.desktop.ui.DateField
import com.kevinrempel.worktime.desktop.ui.PillSelector
import com.kevinrempel.worktime.desktop.ui.Sheet
import com.kevinrempel.worktime.desktop.ui.SheetActions
import com.kevinrempel.worktime.desktop.ui.SheetTitle
import com.kevinrempel.worktime.desktop.ui.dateFmt
import com.kevinrempel.worktime.desktop.ui.dayTypeColors
import com.kevinrempel.worktime.desktop.ui.diffColor
import com.kevinrempel.worktime.desktop.ui.label
import com.kevinrempel.worktime.desktop.ui.weekdayShort
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtSigned
import com.kevinrempel.worktime.ui.wt
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Chips for each day are shown up to this many days; longer ranges get only the summary. */
private const val MAX_CHIP_DAYS = 21

/**
 * "Book days off": a date range as vacation, overtime off or company days. Weekends and public holidays
 * in the range are skipped. Overtime off and company days are only offered with their setting on.
 * Starts with [start]..[end]; booking goes to [DesktopApp.bookDays] and closes the dialog.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookDaysDialog(app: DesktopApp, s: Snapshot, start: LocalDate, end: LocalDate, onDismiss: () -> Unit) {
    val today = LocalDate.now()
    var from by remember { mutableStateOf(start) }
    var to by remember { mutableStateOf(end) }
    var type by remember { mutableStateOf(DayType.VACATION) }
    val types = buildList {
        add(DayType.VACATION)
        if (s.settings.overtimeOffDays) add(DayType.OVERTIME_OFF)
        if (s.settings.companyDaysOff) add(DayType.COMPANY)
    }
    if (type !in types) type = DayType.VACATION
    val chipFmt = dateFmt("fmt_day_only")

    val days = s.bookableDays(from, to)
    val span = ChronoUnit.DAYS.between(from, to).toInt() + 1
    val skipped = span - days.size
    val (typeBg, typeFg) = dayTypeColors(type)

    Sheet(onDismiss) {
        SheetTitle(tr("book_title"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DateField(from, { from = it; if (to.isBefore(it)) to = it }, tr("book_from"), Modifier.weight(1f))
            DateField(to, { to = it; if (from.isAfter(it)) from = it }, tr("book_to"), Modifier.weight(1f))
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
                        Text(weekdayShort(d), color = fg, fontSize = 12.sp)
                        Text(chipFmt.format(d), color = fg, fontSize = 15.sp, fontWeight = if (booked) FontWeight.Medium else FontWeight.Normal)
                    }
                    d = d.plusDays(1)
                }
            }
        }
        if (types.size > 1) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(tr("book_take_as"), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                PillSelector(
                    types, type, { type = it }, { it.label },
                    container = wt.bg, selectedBg = { dayTypeColors(it).first }, selectedFg = { dayTypeColors(it).second },
                )
            }
        }

        val skippedText = if (skipped > 0) " " + tr("book_skipped") else ""
        if (type == DayType.OVERTIME_OFF) {
            val delta = s.bookingDelta(days, type, today)
            val before = remember(s, today) { s.balanceUntil(today.minusDays(1), app.now.value) }
            val after = before + delta
            InfoBox {
                InfoLine(trn("book_workdays", days.size, days.size) + skippedText, fmtSigned(delta), bold = false)
                InfoLine(tr("book_balance_now"), fmtSigned(before), bold = false)
                HorizontalDivider(color = wt.line)
                InfoLine(tr("book_balance_after"), fmtSigned(after), bold = true, color = diffColor(after))
            }
            if (after < 0 && delta < 0) Warning(tr("book_short", fmtDur(-after)))
        } else if (type == DayType.COMPANY) {
            InfoBox {
                Text(trn("book_company_days", days.size, days.size) + skippedText, color = wt.ink2, fontSize = 14.sp, lineHeight = 20.sp)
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
                Text(trn("book_vacation_days", days.size, days.size) + skippedText, color = wt.ink2, fontSize = 14.sp, lineHeight = 20.sp)
                left.forEach { (year, v) ->
                    Text(tr("book_left", v.first.coerceAtLeast(0), v.second, year), color = wt.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
            left.firstOrNull { it.second.first < 0 }?.let { (year, v) -> val n = -v.first; Warning(trn("book_over_allowance", n, n, year)) }
        }

        SheetActions(
            trn("book_n_days", days.size, days.size),
            { app.bookDays(days, type); onDismiss() }, onDismiss, confirmEnabled = days.isNotEmpty(),
        )
    }
}

/** Where the dialog starts: the first workday after [after] that isn't off yet. */
fun Snapshot.firstBookableDay(after: LocalDate): LocalDate {
    var d = after.plusDays(1)
    repeat(60) {
        if (isWorkday(d) && dayType(d) == DayType.WORK) return d
        d = d.plusDays(1)
    }
    return after.plusDays(1)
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
