package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.HoursChange
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.desktop.Strings
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.trn
import com.kevinrempel.worktime.desktop.ui.parseDate
import com.kevinrempel.worktime.desktop.ui.Hint
import com.kevinrempel.worktime.desktop.ui.PaneScaffold
import com.kevinrempel.worktime.desktop.ui.DateField
import com.kevinrempel.worktime.desktop.ui.ParsedField
import com.kevinrempel.worktime.desktop.ui.SectionLabel
import com.kevinrempel.worktime.desktop.ui.Sheet
import com.kevinrempel.worktime.desktop.ui.SheetActions
import com.kevinrempel.worktime.desktop.ui.SheetTitle
import com.kevinrempel.worktime.desktop.ui.TextAction
import com.kevinrempel.worktime.desktop.ui.WtCard
import com.kevinrempel.worktime.desktop.ui.dateFmt
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.parseDuration
import com.kevinrempel.worktime.ui.wt
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

private const val BASE = "base"

/**
 * Working hours: target hours per weekday, the changes of hours from a date (each period has its
 * own targets and optionally its own vacation days), and where the overtime balance starts.
 */
@Composable
fun HoursPane(app: DesktopApp) {
    val snap by app.snapshot.collectAsState()
    val s = snap
    PaneScaffold(tr("set_hours_page")) {
        if (s != null) {
            HoursTargets(app, s)
            HoursOvertime(app, s)
        }
    }
}

/** Minutes as "8:00"; negative with a minus sign. */
private fun minutesText(m: Int) = (if (m < 0) "-" else "") + fmtDur(m * 60_000L)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HoursTargets(app: DesktopApp, s: Snapshot) {
    val today = LocalDate.now()
    val dateFmt = dateFmt("fmt_day_month_year")
    val changes = s.hourChanges
    val current = changes.lastOrNull { !it.from.isAfter(today) }?.validFrom ?: BASE
    var selectedKey by remember { mutableStateOf<String?>(null) }
    val sel = selectedKey?.takeIf { k -> k == BASE || changes.any { it.validFrom == k } } ?: current
    val selChange = changes.firstOrNull { it.validFrom == sel }
    val targets = selChange?.dailyTargetMinutes ?: s.settings.dailyTargetMinutes
    val vacation = if (selChange == null) s.settings.vacationDaysPerYear else s.vacationDaysOn(selChange.from)
    var adding by remember { mutableStateOf(false) }

    fun setTarget(i: Int, m: Int) {
        if (selChange == null) app.updateSettings { st -> st.copy(dailyTargetMinutes = st.dailyTargetMinutes.toMutableList().also { it[i] = m }) }
        else app.saveHoursChange(selChange.copy(targets = HoursChange.joinTargets(targets.toMutableList().also { it[i] = m })))
    }

    fun setVacation(days: Int) {
        if (selChange == null) app.updateSettings { it.copy(vacationDaysPerYear = days) }
        else app.saveHoursChange(selChange.copy(vacationDays = days))
    }

    SectionLabel(tr("set_targets"))
    WtCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (changes.isNotEmpty()) {
                // One chip per period: "Until 28 Feb 2027", "From 1 Mar 2027", ...
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf(BASE) + changes.map { it.validFrom }).forEach { k ->
                        val selected = k == sel
                        val label = if (k == BASE) tr("hours_until", dateFmt.format(changes.first().from.minusDays(1)))
                        else tr("hours_from", dateFmt.format(LocalDate.parse(k)))
                        Text(
                            label + if (k == current) " ·" + tr("hours_now") else "",
                            color = if (selected) wt.onAccent else wt.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (selected) wt.accent else wt.card2)
                                .clickable { selectedKey = k }.padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }
            key(sel) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DayOfWeek.entries.forEachIndexed { i, day ->
                        DurationField(targets[i], { setTarget(i, it) }, day.getDisplayName(TextStyle.FULL, Strings.locale), Modifier.weight(1f))
                    }
                }
            }
            Row {
                Text(tr("set_per_week"), fontWeight = FontWeight.Medium, color = wt.ink, modifier = Modifier.weight(1f))
                Text("${fmtDur(targets.sum() * 60_000L)} h", fontWeight = FontWeight.Medium, color = wt.ink)
            }
            HorizontalDivider(color = wt.line)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("set_vacation_days"), color = wt.ink)
                    if (selChange != null && selChange.vacationDays == null) {
                        Text(tr("hours_vacation_as_before"), color = wt.ink2, fontSize = 12.sp)
                    }
                }
                Text(trn("n_days", vacation, vacation), color = wt.accentInk, fontWeight = FontWeight.Medium)
                Spacer(Modifier.width(12.dp))
                ParsedField(vacation, { it.toString() }, { it.trim().toIntOrNull()?.takeIf { n -> n in 0..366 } }, ::setVacation, modifier = Modifier.width(90.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextAction(tr("hours_add"), { adding = true }, icon = Icons.Filled.Add)
                Spacer(Modifier.weight(1f))
                if (selChange != null) TextAction(tr("hours_remove"), {
                    app.deleteHoursChange(selChange)
                    selectedKey = null
                }, color = wt.ink2)
            }
        }
    }
    Hint(tr("set_targets_hint"))

    if (adding) {
        AddChangeSheet(
            initial = if (today.dayOfMonth == 1) today else today.withDayOfMonth(1).plusMonths(1),
            onDismiss = { adding = false },
            onDone = { d ->
                if (!d.isAfter(s.settings.trackingStart)) {
                    app.message(tr("hours_too_early", dateFmt.format(s.settings.trackingStart)))
                } else {
                    // Start with the hours that applied until then; the user edits them right after.
                    app.saveHoursChange(HoursChange(validFrom = d.toString(), targets = HoursChange.joinTargets(s.dailyTargetsOn(d))))
                    selectedKey = d.toString()
                    adding = false
                }
            },
        )
    }
}

/** Asks from which day the new hours apply. */
@Composable
private fun AddChangeSheet(initial: LocalDate, onDismiss: () -> Unit, onDone: (LocalDate) -> Unit) {
    var date by remember { mutableStateOf(initial) }
    Sheet(onDismiss) {
        SheetTitle(tr("hours_pick_title"))
        DateField(date, { date = it })
        SheetActions(tr("done"), { onDone(date) }, onDismiss)
    }
}

@Composable
private fun HoursOvertime(app: DesktopApp, s: Snapshot) {
    val settings = s.settings
    SectionLabel(tr("set_overtime"))
    WtCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("set_count_from"), color = wt.ink)
                    Text(tr("set_count_from_sub"), color = wt.ink2, fontSize = 12.sp)
                }
                DateField(settings.trackingStart, { d -> app.updateSettings { it.copy(trackingStart = d) } })
            }
            HorizontalDivider(color = wt.line)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("set_start_balance"), color = wt.ink)
                    Text(tr("set_start_balance_sub"), color = wt.ink2, fontSize = 12.sp)
                }
                DurationField(settings.startingBalanceMinutes, { m -> app.updateSettings { it.copy(startingBalanceMinutes = m) } }, signed = true, modifier = Modifier.width(120.dp))
            }
        }
    }
}

/** A typed duration ("8", "7:30", "7.5"; with [signed] also "-2:00"), in minutes. */
@Composable
private fun DurationField(minutes: Int, onValue: (Int) -> Unit, label: String? = null, modifier: Modifier, signed: Boolean = false) =
    ParsedField(
        minutes, ::minutesText,
        { text -> parseDuration(text)?.takeIf { if (signed) it in -24 * 600..24 * 600 else it in 0..24 * 60 } },
        onValue, label, modifier,
    )
