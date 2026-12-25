package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.GermanState
import com.kevinrempel.worktime.data.Holidays
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.desktop.Strings
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.trn
import com.kevinrempel.worktime.desktop.ui.Choice
import com.kevinrempel.worktime.desktop.ui.Hint
import com.kevinrempel.worktime.desktop.ui.PaneScaffold
import com.kevinrempel.worktime.desktop.ui.PeriodNav
import com.kevinrempel.worktime.desktop.ui.SectionLabel
import com.kevinrempel.worktime.desktop.ui.Sheet
import com.kevinrempel.worktime.desktop.ui.SheetActions
import com.kevinrempel.worktime.desktop.ui.SheetTitle
import com.kevinrempel.worktime.desktop.ui.WtCard
import com.kevinrempel.worktime.desktop.ui.dateFmt
import com.kevinrempel.worktime.desktop.ui.holidayName
import com.kevinrempel.worktime.desktop.ui.stateName
import com.kevinrempel.worktime.ui.wt
import java.time.LocalDate
import java.time.Month
import java.time.MonthDay
import java.time.format.TextStyle

/**
 * Days off and holidays: overtime-off and company days, vacation days per year, carry-over with its expiry,
 * the recurring company days, and the holiday state with its public holidays of a year.
 */
@Composable
fun DaysOffPane(app: DesktopApp) {
    val snap by app.snapshot.collectAsState()
    var holYear by remember { mutableIntStateOf(LocalDate.now().year) }
    var addingCompanyDay by remember { mutableStateOf(false) }
    PaneScaffold(tr("set_days_off_page"), maxWidth = 1100.dp) {
        val s = snap ?: return@PaneScaffold
        BoxWithConstraints {
            if (maxWidth >= 760.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DaysOffCard(app, s)
                        CompanyDays(app, s) { addingCompanyDay = true }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HolidaysCard(app, s, holYear) { holYear = it }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DaysOffCard(app, s)
                    CompanyDays(app, s) { addingCompanyDay = true }
                    HolidaysCard(app, s, holYear) { holYear = it }
                }
            }
        }
    }
    if (addingCompanyDay) {
        var day by remember { mutableStateOf(MonthDay.of(12, 24)) }
        Sheet({ addingCompanyDay = false }) {
            SheetTitle(tr("set_company_add"))
            MonthDayPicker(day) { day = it }
            SheetActions(tr("done"), { app.addCompanyDay(day); addingCompanyDay = false }, { addingCompanyDay = false })
        }
    }
}

@Composable
private fun DaysOffCard(app: DesktopApp, s: Snapshot) {
    val settings = s.settings
    val today = LocalDate.now()
    SectionLabel(tr("set_days_off"))
    WtCard(Modifier.fillMaxWidth()) {
        SwitchRow(tr("set_overtime_off"), tr("set_overtime_off_sub"), settings.overtimeOffDays) { on -> app.updateSettings { it.copy(overtimeOffDays = on) } }
        HorizontalDivider(color = wt.line)
        SwitchRow(tr("set_company_days"), tr("set_company_days_sub"), settings.companyDaysOff) { on -> app.updateSettings { it.copy(companyDaysOff = on) } }
        HorizontalDivider(color = wt.line)
        // The days of the period that applies today (the setting before the first change of hours).
        val change = s.hourChanges.lastOrNull { !it.from.isAfter(today) }
        StepperRow(tr("set_vacation_days"), tr("set_vacation_days_sub"), s.vacationDaysOn(today), 0..100) { n ->
            if (change == null) app.updateSettings { it.copy(vacationDaysPerYear = n) }
            else app.saveHoursChange(change.copy(vacationDays = n))
        }
        HorizontalDivider(color = wt.line)
        SwitchRow(tr("set_carry_over"), tr("set_carry_over_sub"), settings.vacationCarryOver) { on -> app.updateSettings { it.copy(vacationCarryOver = on) } }
        if (settings.vacationCarryOver) {
            HorizontalDivider(color = wt.line)
            StepperRow(tr("set_carried_in", settings.trackingStart.year), tr("set_carried_in_sub"), settings.vacationCarriedIn, -30..100) { n ->
                app.updateSettings { it.copy(vacationCarriedIn = n) }
            }
            HorizontalDivider(color = wt.line)
            CarryExpiryRow(app, settings)
        }
    }
}

/** A setting with a switch; the whole row toggles it. */
@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = wt.ink)
            Text(sub, color = wt.ink2, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = wt.accentInk, checkedThumbColor = wt.card))
    }
}

/** A number of days in [range] with − and + (the phone's stepper dialog, inline). */
@Composable
private fun StepperRow(title: String, sub: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = wt.ink)
            Text(sub, color = wt.ink2, fontSize = 12.sp, lineHeight = 16.sp)
        }
        IconButton({ if (value > range.first) onChange(value - 1) }) { Icon(Icons.Filled.Remove, "−", tint = wt.ink) }
        Text(
            trn("n_days", value, value), color = wt.accentInk, fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center, modifier = Modifier.width(72.dp),
        )
        IconButton({ if (value < range.last) onChange(value + 1) }) { Icon(Icons.Filled.Add, "+", tint = wt.ink) }
    }
}

/** Until when carried-over days can be used: a day and month, or never. */
@Composable
private fun CarryExpiryRow(app: DesktopApp, settings: AppSettings) {
    val expiry = settings.vacationCarryExpiry
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("set_carry_expiry"), color = wt.ink)
                Text(tr("set_carry_expiry_sub"), color = wt.ink2, fontSize = 12.sp, lineHeight = 16.sp)
            }
            Spacer(Modifier.width(12.dp))
            if (expiry != null) MonthDayPicker(expiry) { d -> app.updateSettings { it.copy(vacationCarryExpiry = d) } }
            else Text(tr("set_carry_never"), color = wt.accentInk, fontWeight = FontWeight.Medium)
        }
        Row(
            Modifier.clip(CircleShape).clickable {
                app.updateSettings { it.copy(vacationCarryExpiry = if (expiry == null) AppSettings.DEFAULT_CARRY_EXPIRY else null) }
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(expiry == null, null, Modifier.padding(end = 8.dp))
            Text(tr("set_carry_never_check"), color = wt.ink, fontSize = 14.sp)
        }
    }
}

/**
 * Day and month as two drop-downs. 31 April and the like become the month's last day; 29 February becomes
 * the 28th (every year has it).
 */
@Composable
private fun MonthDayPicker(value: MonthDay, onChange: (MonthDay) -> Unit) {
    val months = remember { Month.entries }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Choice((1..31).toList(), value.dayOfMonth, { "$it" }, { d -> onChange(MonthDay.of(value.month, d.coerceAtMost(value.month.minLength()))) })
        Choice(
            months, value.month, { it.getDisplayName(TextStyle.FULL_STANDALONE, Strings.locale) },
            { m -> onChange(MonthDay.of(m, value.dayOfMonth.coerceAtMost(m.minLength()))) },
        )
    }
}

@Composable
private fun CompanyDays(app: DesktopApp, s: Snapshot, onAdd: () -> Unit) {
    if (!s.settings.companyDaysOff) return
    SectionLabel(tr("set_company_list"))
    WtCard(Modifier.fillMaxWidth()) {
        val dayMonth = dateFmt("fmt_day_month")
        s.companyDays.forEach { d ->
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                // A leap year, so that 29 February can be shown too.
                Text(d.atYear(2000).format(dayMonth), color = wt.ink, modifier = Modifier.weight(1f))
                IconButton({ app.deleteCompanyDay(d) }) { Icon(Icons.Filled.Delete, tr("set_company_delete"), tint = wt.ink2) }
            }
            HorizontalDivider(color = wt.line)
        }
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onAdd).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Add, null, tint = wt.accentInk)
            Spacer(Modifier.width(12.dp))
            Text(tr("set_company_add"), color = wt.accentInk, fontWeight = FontWeight.Medium)
        }
    }
    Hint(tr("set_company_hint"))
}

@Composable
private fun HolidaysCard(app: DesktopApp, s: Snapshot, year: Int, onYear: (Int) -> Unit) {
    val settings = s.settings
    val today = LocalDate.now()
    val holFmt = dateFmt("fmt_weekday_day_month")
    SectionLabel(tr("set_holidays"))
    WtCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(wt.rose), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Place, null, tint = wt.onRose, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(tr("set_state"), color = wt.ink)
                Text(tr("set_state_sub"), color = wt.ink2, fontSize = 12.sp)
            }
            val states = remember { listOf<GermanState?>(null) + GermanState.entries.sortedBy { stateName(it) } }
            Choice(states, settings.holidayState, ::stateName, { st -> app.updateSettings { it.copy(holidayState = st) } })
        }
        val state = settings.holidayState
        if (state != null) {
            HorizontalDivider(color = wt.line)
            Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                PeriodNav(tr("set_holidays_year", year), { onYear(year - 1) }, { onYear(year + 1) }, null)
            }
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Holidays.of(state, year).forEach { (d, h) ->
                    val weekend = settings.targetMinutesFor(d) == 0
                    val faded = weekend || d.isBefore(today)
                    Row {
                        Text(holFmt.format(d), color = if (faded) wt.ink2 else wt.ink, fontSize = 13.sp, modifier = Modifier.width(120.dp))
                        Text(holidayName(h), color = if (faded) wt.ink2 else wt.ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        if (weekend) Text(tr("set_holiday_weekend"), color = wt.ink2, fontSize = 12.sp)
                    }
                }
            }
        }
    }
    settings.holidayState?.let { st ->
        val all = Holidays.of(st, year).keys
        Hint(tr("set_holidays_count", all.count { settings.targetMinutesFor(it) > 0 }, all.size) + " " + tr("set_holidays_hint"))
    } ?: Hint(tr("set_holidays_none_hint"))
    Hint(tr("set_state_hint"))
}
