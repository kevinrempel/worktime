package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.BeachAccess
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kevinrempel.worktime.data.NextDayOff
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.trn
import com.kevinrempel.worktime.desktop.ui.Tile
import com.kevinrempel.worktime.desktop.ui.dateFmt
import com.kevinrempel.worktime.desktop.ui.dayTypeColors
import com.kevinrempel.worktime.desktop.ui.dayTypeLabel
import com.kevinrempel.worktime.desktop.ui.holidayName
import com.kevinrempel.worktime.fmtSigned
import com.kevinrempel.worktime.ui.wt
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** "14 – 20 December", "28 December – 3 January", "21 Dec 2026 – 2 Jan 2027". */
fun rangeText(a: LocalDate, b: LocalDate): String = when {
    a.year != b.year -> dateFmt("fmt_day_month_year").format(a) + " – " + dateFmt("fmt_day_month_year").format(b)
    a.month != b.month -> dateFmt("fmt_day_month").format(a) + " – " + dateFmt("fmt_day_month").format(b)
    else -> dateFmt("fmt_day_only").format(a) + " – " + dateFmt("fmt_day_month").format(b)
}

/** The overtime balance until yesterday and the next day off, side by side (Today and Week show the same two tiles; [stacked] puts them one above the other). */
@Composable
fun WeekTiles(s: Snapshot, today: LocalDate, modifier: Modifier = Modifier, stacked: Boolean = false) {
    val balance = remember(s, today) { s.balanceUntil(today.minusDays(1), System.currentTimeMillis()) }
    val next = s.nextDayOff(today)
    val inDays = next?.let { ChronoUnit.DAYS.between(today, it.first).toInt() }
    val inText = inDays?.let { trn("in_days", it, it) }
    val balanceTile: @Composable (Modifier) -> Unit = { m ->
        Tile(tr("overtime"), fmtSigned(balance), tr("until_yesterday"), wt.lav, wt.onLav, m, Icons.AutoMirrored.Filled.TrendingUp)
    }
    val nextTile: @Composable (Modifier) -> Unit = { m ->
        when (next) {
            is NextDayOff.Booked -> {
                val (bg, fg) = dayTypeColors(next.type)
                Tile(
                    tr("next_day_off"), dayTypeLabel(next.type),
                    (if (next.last == next.first) dateFmt("fmt_day_month").format(next.first) else rangeText(next.first, next.last)) + " · " + inText,
                    bg, fg, m, Icons.Filled.BeachAccess, valueSize = 18,
                )
            }
            is NextDayOff.PublicHoliday -> Tile(
                tr("next_day_off"), holidayName(next.holiday),
                dateFmt("fmt_weekday_day").format(next.first) + " · " + inText,
                wt.rose, wt.onRose, m, Icons.Filled.Celebration, valueSize = 18,
            )
            null -> Tile(tr("next_day_off"), "–", null, wt.rose, wt.onRose, m, Icons.Filled.Celebration, valueSize = 18)
        }
    }
    if (stacked) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            balanceTile(Modifier.fillMaxWidth())
            nextTile(Modifier.fillMaxWidth())
        }
    } else {
        Row(modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            balanceTile(Modifier.weight(1f).fillMaxHeight())
            nextTile(Modifier.weight(1f).fillMaxHeight())
        }
    }
}
