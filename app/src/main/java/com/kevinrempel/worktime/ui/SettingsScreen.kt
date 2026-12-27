package com.kevinrempel.worktime.ui

import com.kevinrempel.worktime.notify.StatusNotification.LiveUpdate
import android.app.LocaleManager
import android.content.Intent
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.BeachAccess
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.pluralStringResource
import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.GermanState
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Snapshot
import androidx.compose.material3.Icon
import androidx.compose.ui.res.stringResource
import com.kevinrempel.worktime.R
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.AppIcon
import com.kevinrempel.worktime.AppIcons
import com.kevinrempel.worktime.data.Holidays
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtSigned
import com.kevinrempel.worktime.nfc.NfcStatus
import com.kevinrempel.worktime.parseDuration
import java.time.DayOfWeek
import java.time.Instant
import java.time.Month
import java.time.MonthDay
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/** Settings sub-pages. [route] is the navigation route. */
enum class SettingsPage(val route: String) {
    PLACES("places"), ACTIVITIES("activities"), TAGS("tags"),
    HOURS("settings/hours"), DAYS_OFF("settings/daysoff"), NOTIFICATIONS("settings/notifications"),
    BACKUP("settings/backup"), EXPORT("settings/export"), APPEARANCE("settings/appearance"),
}

/** The Settings tab: a menu of sub-pages, each with a short summary of what is set. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel, open: (SettingsPage) -> Unit) {
    val snap by vm.snapshot.collectAsState()
    val backup by vm.autoBackup.collectAsState()
    val context = LocalContext.current
    Scaffold(
        containerColor = wt.bg,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_settings), fontWeight = FontWeight.Medium) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = wt.bg, scrolledContainerColor = wt.bg),
            )
        },
    ) { inner ->
        val s = snap ?: return@Scaffold
        val settings = s.settings
        val today = LocalDate.now()
        Column(
            Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionLabel(stringResource(R.string.set_group_setup))
            MenuCard(
                listOf(
                    MenuItem(SettingsPage.PLACES, Icons.Filled.Place, wt.lav, wt.onLav, stringResource(R.string.places_title),
                        s.activePlaces.joinToString(", ") { context.placeName(it) }),
                    MenuItem(SettingsPage.TAGS, Icons.Filled.Nfc, wt.lav, wt.onLav, stringResource(R.string.tab_tags),
                        pluralStringResource(R.plurals.set_n_tags, s.tags.size, s.tags.size)),
                    MenuItem(SettingsPage.ACTIVITIES, Icons.Filled.Checklist, wt.lav, wt.onLav, stringResource(R.string.activities_title),
                        s.activeActivities.joinToString(", ") { context.activityName(it) }),
                ),
                open,
            )
            SectionLabel(stringResource(R.string.set_group_time))
            MenuCard(
                listOf(
                    MenuItem(SettingsPage.HOURS, Icons.Filled.Schedule, wt.butter, wt.onButter, stringResource(R.string.set_hours_page),
                        stringResource(R.string.set_hours_summary, fmtDur(s.dailyTargetsOn(today).sum() * 60_000L))),
                    MenuItem(SettingsPage.DAYS_OFF, Icons.Filled.BeachAccess, wt.butter, wt.onButter, stringResource(R.string.set_days_off_page),
                        context.stateName(settings.holidayState) + " · " +
                            s.vacationDaysOn(today).let { n -> pluralStringResource(R.plurals.n_days, n, n) }),
                ),
                open,
            )
            SectionLabel(stringResource(R.string.set_group_app))
            MenuCard(
                listOf(
                    MenuItem(SettingsPage.NOTIFICATIONS, Icons.Filled.Notifications, wt.rose, wt.onRose, stringResource(R.string.set_notifications),
                        stringResource(if (settings.statusNotification) R.string.set_on else R.string.set_off)),
                    MenuItem(SettingsPage.BACKUP, Icons.Filled.Backup, wt.rose, wt.onRose, stringResource(R.string.bk_title),
                        backup.folderName ?: stringResource(R.string.set_off)),
                    MenuItem(SettingsPage.EXPORT, Icons.Filled.Download, wt.rose, wt.onRose, stringResource(R.string.set_csv),
                        stringResource(if (settings.csvGermanFormat) R.string.set_csv_de else R.string.set_csv_intl)),
                    MenuItem(SettingsPage.APPEARANCE, Icons.Filled.Palette, wt.rose, wt.onRose, stringResource(R.string.set_appearance_page),
                        stringResource(R.string.set_appearance_sub)),
                ),
                open,
            )
        }
    }
}

private class MenuItem(
    val page: SettingsPage, val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val bg: Color, val fg: Color, val title: String, val summary: String,
)

@Composable
private fun MenuCard(items: List<MenuItem>, open: (SettingsPage) -> Unit) {
    WtCard {
        items.forEachIndexed { i, it ->
            if (i > 0) HorizontalDivider(color = wt.line, modifier = Modifier.padding(start = 64.dp))
            Row(
                Modifier.fillMaxWidth().clickable { open(it.page) }.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(it.bg), contentAlignment = Alignment.Center) {
                    Icon(it.icon, null, tint = it.fg, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(it.title, color = wt.ink)
                    Text(it.summary, color = wt.ink2, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = wt.ink2)
            }
        }
    }
}

/** One settings sub-page (all but places, activities and tags, which have screens of their own). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPageScreen(vm: MainViewModel, page: SettingsPage, onBack: () -> Unit) {
    val snap by vm.snapshot.collectAsState()
    val context = LocalContext.current
    val dateFmt = rememberFmt(R.string.fmt_day_month_year)
    val holFmt = rememberFmt(R.string.fmt_weekday_day_month)
    var showDatePicker by remember { mutableStateOf(false) }
    var showStates by remember { mutableStateOf(false) }
    var showVacationDays by remember { mutableStateOf(false) }
    var showJobStart by remember { mutableStateOf(false) }
    var showCarriedIn by remember { mutableStateOf(false) }
    var showCarryExpiry by remember { mutableStateOf(false) }
    var showAddCompanyDay by remember { mutableStateOf(false) }
    var holYear by rememberSaveable { mutableIntStateOf(LocalDate.now().year) }
    val title = stringResource(when (page) {
        SettingsPage.HOURS -> R.string.set_hours_page
        SettingsPage.DAYS_OFF -> R.string.set_days_off_page
        SettingsPage.NOTIFICATIONS -> R.string.set_notifications
        SettingsPage.BACKUP -> R.string.bk_title
        SettingsPage.EXPORT -> R.string.set_csv
        else -> R.string.set_appearance_page
    })

    Scaffold(
        containerColor = wt.bg,
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.Medium) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = wt.bg, scrolledContainerColor = wt.bg),
            )
        },
    ) { inner ->
        val settings = snap?.settings ?: return@Scaffold
        val today = LocalDate.now()
        Column(
            Modifier.padding(inner).imePadding().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (page) {
                SettingsPage.HOURS -> {
            snap?.let { WorkingHoursSection(vm, it, today) }

            SectionLabel(stringResource(R.string.set_overtime))
            WtCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth().clickable { showDatePicker = true }, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.set_count_from), color = wt.ink)
                            Text(stringResource(R.string.set_count_from_sub), color = wt.ink2, fontSize = 12.sp)
                        }
                        Text(dateFmt.format(settings.trackingStart), color = wt.accentInk, fontWeight = FontWeight.Medium)
                    }
                    HorizontalDivider(color = wt.line)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.set_start_balance), color = wt.ink)
                            Text(stringResource(R.string.set_start_balance_sub), color = wt.ink2, fontSize = 12.sp)
                        }
                        DurationField(settings.startingBalanceMinutes, signed = true, onChange = { m -> vm.updateSettings { it.copy(startingBalanceMinutes = m) } })
                    }
                }
            }

                }
                SettingsPage.DAYS_OFF -> {
            SectionLabel(stringResource(R.string.set_days_off))
            WtCard {
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { vm.updateSettings { it.copy(overtimeOffDays = !it.overtimeOffDays) } }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.set_overtime_off), color = wt.ink)
                        Text(stringResource(R.string.set_overtime_off_sub), color = wt.ink2, fontSize = 12.sp, lineHeight = 16.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = settings.overtimeOffDays,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(overtimeOffDays = on) } },
                        colors = SwitchDefaults.colors(checkedTrackColor = wt.accentInk, checkedThumbColor = wt.card),
                    )
                }
                HorizontalDivider(color = wt.line)
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { vm.updateSettings { it.copy(companyDaysOff = !it.companyDaysOff) } }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.set_company_days), color = wt.ink)
                        Text(stringResource(R.string.set_company_days_sub), color = wt.ink2, fontSize = 12.sp, lineHeight = 16.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = settings.companyDaysOff,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(companyDaysOff = on) } },
                        colors = SwitchDefaults.colors(checkedTrackColor = wt.accentInk, checkedThumbColor = wt.card),
                    )
                }
                if (settings.companyDaysOff) {
                    snap?.let { sn -> sn.companyDays.forEach { d -> CompanyDayRow(vm, sn, d, today.year) } }
                    TextAction(stringResource(R.string.set_company_add), { showAddCompanyDay = true }, Modifier.padding(start = 4.dp), icon = Icons.Filled.Add)
                    Text(
                        stringResource(R.string.set_company_hint), color = wt.ink2, fontSize = 12.sp, lineHeight = 16.sp,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    )
                }
                HorizontalDivider(color = wt.line)
                Row(
                    Modifier.fillMaxWidth().clickable { showVacationDays = true }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.set_vacation_days), color = wt.ink)
                        Text(stringResource(R.string.set_vacation_days_sub), color = wt.ink2, fontSize = 12.sp)
                    }
                    val vacNow = snap?.vacationDaysOn(today) ?: settings.vacationDaysPerYear
                    Text(pluralStringResource(R.plurals.n_days, vacNow, vacNow), color = wt.accentInk, fontWeight = FontWeight.Medium)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = wt.ink2)
                }
                HorizontalDivider(color = wt.line)
                Row(
                    Modifier.fillMaxWidth().clickable { showJobStart = true }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val job = settings.jobStart
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.set_job_start), color = wt.ink)
                        val days = if (job == null) null else snap?.vacationAllowance(job.year)
                        Text(
                            if (job == null || days == null) stringResource(R.string.set_job_start_sub)
                            else pluralStringResource(R.plurals.set_job_start_days, days, days, job.year),
                            color = wt.ink2, fontSize = 12.sp, lineHeight = 16.sp,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(job?.let { dateFmt.format(it) } ?: stringResource(R.string.set_job_start_none), color = wt.accentInk, fontWeight = FontWeight.Medium)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = wt.ink2)
                }
                HorizontalDivider(color = wt.line)
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { vm.updateSettings { it.copy(vacationCarryOver = !it.vacationCarryOver) } }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.set_carry_over), color = wt.ink)
                        Text(stringResource(R.string.set_carry_over_sub), color = wt.ink2, fontSize = 12.sp, lineHeight = 16.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = settings.vacationCarryOver,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(vacationCarryOver = on) } },
                        colors = SwitchDefaults.colors(checkedTrackColor = wt.accentInk, checkedThumbColor = wt.card),
                    )
                }
                if (settings.vacationCarryOver) {
                    HorizontalDivider(color = wt.line)
                    Row(
                        Modifier.fillMaxWidth().clickable { showCarriedIn = true }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.set_carried_in, settings.trackingStart.year), color = wt.ink)
                            Text(stringResource(R.string.set_carried_in_sub), color = wt.ink2, fontSize = 12.sp, lineHeight = 16.sp)
                        }
                        Text(pluralStringResource(R.plurals.n_days, abs(settings.vacationCarriedIn), settings.vacationCarriedIn), color = wt.accentInk, fontWeight = FontWeight.Medium)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = wt.ink2)
                    }
                    HorizontalDivider(color = wt.line)
                    Row(
                        Modifier.fillMaxWidth().clickable { showCarryExpiry = true }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.set_carry_expiry), color = wt.ink)
                            Text(stringResource(R.string.set_carry_expiry_sub), color = wt.ink2, fontSize = 12.sp, lineHeight = 16.sp)
                        }
                        val dayMonth = rememberFmt(R.string.fmt_day_month)
                        Text(
                            settings.vacationCarryExpiry?.atYear(2001)?.format(dayMonth) ?: stringResource(R.string.set_carry_never),
                            color = wt.accentInk, fontWeight = FontWeight.Medium,
                        )
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = wt.ink2)
                    }
                }
            }

            SectionLabel(stringResource(R.string.set_holidays))
            WtCard {
                Row(
                    Modifier.fillMaxWidth().clickable { showStates = true }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(wt.rose), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Place, null, tint = wt.onRose, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.set_state), color = wt.ink)
                        Text(stringResource(R.string.set_state_sub), color = wt.ink2, fontSize = 12.sp)
                    }
                    Text(context.stateName(settings.holidayState), color = wt.accentInk, fontWeight = FontWeight.Medium,
                        maxLines = 2, textAlign = TextAlign.End, modifier = Modifier.widthIn(max = 130.dp))
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = wt.ink2)
                }
                val state = settings.holidayState
                if (state != null) {
                    HorizontalDivider(color = wt.line)
                    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.set_holidays_year, holYear), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { holYear-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.prev_year), tint = wt.ink) }
                        IconButton(onClick = { holYear++ }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_year), tint = wt.ink) }
                    }
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Holidays.of(state, holYear).forEach { (d, h) ->
                            val weekend = settings.targetMinutesFor(d) == 0
                            val faded = weekend || d.isBefore(today)
                            Row {
                                Text(holFmt.format(d), color = if (faded) wt.ink2 else wt.ink, fontSize = 13.sp, modifier = Modifier.width(100.dp))
                                Text(context.holidayName(h), color = if (faded) wt.ink2 else wt.ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                if (weekend) Text(stringResource(R.string.set_holiday_weekend), color = wt.ink2, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            settings.holidayState?.let { st ->
                val all = Holidays.of(st, holYear).keys
                Hint(stringResource(R.string.set_holidays_count, all.count { settings.targetMinutesFor(it) > 0 }, all.size) + " " + stringResource(R.string.set_holidays_hint))
            } ?: Hint(stringResource(R.string.set_holidays_none_hint))

                }
                SettingsPage.NOTIFICATIONS -> {
            SectionLabel(stringResource(R.string.set_notifications))
            WtCard {
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { vm.updateSettings { it.copy(statusNotification = !it.statusNotification) } }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.set_show_signed_in), color = wt.ink)
                        Text(stringResource(R.string.set_show_signed_in_sub), color = wt.ink2, fontSize = 12.sp)
                    }
                    Switch(
                        checked = settings.statusNotification,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(statusNotification = on) } },
                        colors = SwitchDefaults.colors(checkedTrackColor = wt.accentInk, checkedThumbColor = wt.card),
                    )
                }
                if (settings.statusNotification && com.kevinrempel.worktime.notify.StatusNotification.isSamsung) {
                    HorizontalDivider(color = wt.line)
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable { vm.updateSettings { it.copy(samsungPill = !it.samsungPill) } }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.set_samsung), color = wt.ink)
                            Text(stringResource(R.string.set_samsung_sub), color = wt.ink2, fontSize = 12.sp)
                        }
                        Switch(
                            checked = settings.samsungPill,
                            onCheckedChange = { on -> vm.updateSettings { it.copy(samsungPill = on) } },
                            colors = SwitchDefaults.colors(checkedTrackColor = wt.accentInk, checkedThumbColor = wt.card),
                        )
                    }
                }
                if (settings.statusNotification) LiveUpdateRow()
            }

            Hint(stringResource(R.string.set_break_hint))
                }
                SettingsPage.BACKUP -> BackupSection(vm)
                SettingsPage.EXPORT -> {
            SectionLabel(stringResource(R.string.set_csv))
            WtCard {
                Column(Modifier.padding(vertical = 4.dp)) {
                    listOf(true to stringResource(R.string.set_csv_de), false to stringResource(R.string.set_csv_intl)).forEachIndexed { i, (german, label) ->
                        if (i > 0) HorizontalDivider(color = wt.line, modifier = Modifier.padding(horizontal = 16.dp))
                        Row(
                            Modifier.fillMaxWidth()
                                .selectable(selected = settings.csvGermanFormat == german) { vm.updateSettings { it.copy(csvGermanFormat = german) } }
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = settings.csvGermanFormat == german, onClick = null, modifier = Modifier.padding(8.dp))
                            Text(label, color = wt.ink)
                        }
                    }
                }
            }
            Hint(stringResource(R.string.set_csv_hint))

                }
                else -> {
            if (Build.VERSION.SDK_INT >= 33) {
                SectionLabel(stringResource(R.string.set_language))
                LanguagePicker()
            }

            SectionLabel(stringResource(R.string.set_icon))
            IconPicker()
            Hint(stringResource(R.string.set_icon_hint))
                }
            }
        }

        if (showStates) {
            Sheet(onDismiss = { showStates = false }) {
                SheetTitle(stringResource(R.string.set_pick_state))
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    (listOf<GermanState?>(null) + GermanState.entries.sortedBy { context.stateName(it) }).forEach { st ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .selectable(selected = settings.holidayState == st) {
                                    vm.updateSettings { it.copy(holidayState = st) }
                                    showStates = false
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = settings.holidayState == st, onClick = null, modifier = Modifier.padding(8.dp))
                            Text(context.stateName(st), color = wt.ink)
                        }
                    }
                }
                Hint(stringResource(R.string.set_state_hint))
            }
        }

        if (showVacationDays) {
            // The days of the period that applies today (the setting before the first change of hours).
            val now = snap?.let { sn -> sn.hourChanges.lastOrNull { !it.from.isAfter(today) } }
            DaysStepperDialog(
                stringResource(R.string.set_vacation_days), snap?.vacationDaysOn(today) ?: settings.vacationDaysPerYear, 0..100,
                onDone = { n -> vm.setVacationDays(now, n); showVacationDays = false },
                onDismiss = { showVacationDays = false },
            )
        }

        if (showCarriedIn) {
            DaysStepperDialog(
                stringResource(R.string.set_carried_in, settings.trackingStart.year), settings.vacationCarriedIn, -30..100,
                onDone = { n -> vm.updateSettings { it.copy(vacationCarriedIn = n) }; showCarriedIn = false },
                onDismiss = { showCarriedIn = false },
            )
        }

        if (showAddCompanyDay) {
            MonthDayDialog(
                stringResource(R.string.set_company_add), null, MonthDay.of(12, 24), null,
                onPicked = { d -> if (d != null) vm.addCompanyDay(d); showAddCompanyDay = false },
                onDismiss = { showAddCompanyDay = false },
            )
        }

        if (showCarryExpiry) {
            MonthDayDialog(
                stringResource(R.string.set_carry_expiry), settings.vacationCarryExpiry, AppSettings.DEFAULT_CARRY_EXPIRY,
                stringResource(R.string.set_carry_never_check),
                onPicked = { d -> vm.updateSettings { it.copy(vacationCarryExpiry = d) }; showCarryExpiry = false },
                onDismiss = { showCarryExpiry = false },
            )
        }

        if (showJobStart) {
            val state = rememberDatePickerState(
                initialSelectedDateMillis = (settings.jobStart ?: settings.trackingStart).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            )
            DatePickerDialog(
                onDismissRequest = { showJobStart = false },
                confirmButton = {
                    TextAction("OK", {
                        state.selectedDateMillis?.let { ms ->
                            val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                            vm.updateSettings { it.copy(jobStart = d) }
                        }
                        showJobStart = false
                    })
                },
                dismissButton = {
                    Row {
                        if (settings.jobStart != null) {
                            TextAction(stringResource(R.string.remove), { vm.updateSettings { it.copy(jobStart = null) }; showJobStart = false }, color = wt.ink2)
                        }
                        TextAction(stringResource(R.string.cancel), { showJobStart = false }, color = wt.ink2)
                    }
                },
            ) { DatePicker(state = state) }
        }

        if (showDatePicker) {
            val state = rememberDatePickerState(
                initialSelectedDateMillis = settings.trackingStart.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            )
            DatePickerDialog(
                onDismissRequest = { showDatePicker = false },
                confirmButton = {
                    TextAction("OK", {
                        state.selectedDateMillis?.let { ms ->
                            val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                            vm.updateSettings { it.copy(trackingStart = d) }
                        }
                        showDatePicker = false
                    })
                },
                dismissButton = { TextAction(stringResource(R.string.cancel), { showDatePicker = false }, color = wt.ink2) },
            ) { DatePicker(state = state) }
        }
    }
}

/** Whether NFC is on, with a shortcut to the phone's NFC settings. Shown on the Tags page. */
@Composable
fun NfcStatusCard(vm: MainViewModel) {
    val ctx = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WtCard {
                Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(when (vm.nfcStatus) {
                            NfcStatus.OK -> R.string.set_nfc_on
                            NfcStatus.DISABLED -> R.string.set_nfc_off
                            NfcStatus.UNAVAILABLE -> R.string.set_nfc_none
                        }),
                        color = wt.ink, modifier = Modifier.weight(1f),
                    )
                    if (vm.nfcStatus != NfcStatus.UNAVAILABLE) TextAction(stringResource(R.string.set_nfc_settings), { ctx.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) })
                }
            }
            Hint(stringResource(R.string.set_nfc_hint))

    }
}

@Composable
private fun IconPicker() {
    val context = LocalContext.current
    var current by remember { mutableStateOf(AppIcons.current(context)) }
    WtCard {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AppIcon.entries.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { icon ->
                        val selected = icon == current
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                                .border(2.dp, if (selected) wt.accentInk else Color.Transparent, RoundedCornerShape(16.dp))
                                .selectable(selected = selected) {
                                    if (!selected) { AppIcons.set(context, icon); current = icon }
                                }
                                .padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            IconPreview(icon, 56.dp)
                            Text(stringResource(icon.label), color = if (selected) wt.accentInk else wt.ink, fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** Adaptive icon as the launcher shows it: background color plus the inner 72 of 108 dp of the foreground, in a squircle. */
@Composable
private fun IconPreview(icon: AppIcon, size: Dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(30)).background(colorResource(icon.background)),
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(icon.foreground), contentDescription = stringResource(icon.label), modifier = Modifier.requiredSize(size * 1.5f))
    }
}

/** Text field for h:mm values. Saves as soon as the input is valid. */
@Composable
internal fun DurationField(minutes: Int, onChange: (Int) -> Unit, signed: Boolean = false) {
    val formatted = if (signed) fmtSigned(minutes * 60_000L) else fmtDur(minutes * 60_000L)
    var text by remember { mutableStateOf(formatted) }
    // Only replace the text when the stored value changed from elsewhere, not while typing.
    LaunchedEffect(minutes) { if (parseDuration(text) != minutes) text = formatted }
    val parsed = parseDuration(text)
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            parseDuration(it)?.let { m -> if (m != minutes && (signed || m >= 0)) onChange(m) }
        },
        isError = parsed == null || (!signed && parsed < 0),
        singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(textAlign = TextAlign.End, fontSize = 15.sp, color = wt.ink),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.width(100.dp),
    )
}

/** Shows whether the status bar pill (Live Update) is working, and why not. Rechecked on resume. */
@Composable
private fun LiveUpdateRow() {
    val context = LocalContext.current
    var state by remember { mutableStateOf(com.kevinrempel.worktime.notify.StatusNotification.liveUpdateState(context)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        state = com.kevinrempel.worktime.notify.StatusNotification.liveUpdateState(context)
        onPauseOrDispose { }
    }
    val (titleRes, detailRes) = when (state) {
        LiveUpdate.SHOWN -> R.string.pill_on to R.string.pill_on_sub
        LiveUpdate.WAITING -> R.string.pill_allowed to R.string.pill_allowed_sub
        LiveUpdate.TURNED_OFF -> R.string.pill_off to R.string.pill_off_sub
        LiveUpdate.NOT_PROMOTED -> R.string.pill_not_shown to R.string.pill_not_shown_sub
        LiveUpdate.NEEDS_ANDROID_16 -> R.string.pill_na to R.string.pill_na_sub
    }
    val title = stringResource(titleRes)
    val detail = stringResource(detailRes)
    HorizontalDivider(color = wt.line)
    Column(
        Modifier.fillMaxWidth()
            .then(if (state == LiveUpdate.TURNED_OFF || state == LiveUpdate.NOT_PROMOTED) Modifier.clickable {
                runCatching { context.startActivity(com.kevinrempel.worktime.notify.StatusNotification.promotionSettingsIntent(context)) }
            } else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(title, color = wt.ink)
        Text(detail, color = wt.ink2, fontSize = 12.sp)
    }
}

/** App language: follows the phone, or English / German just for WorkTime (Android 13+ per-app language). */
@RequiresApi(33)
@Composable
private fun LanguagePicker() {
    val context = LocalContext.current
    val lm = context.getSystemService(LocaleManager::class.java)
    val current = lm.applicationLocales.takeIf { !it.isEmpty }?.get(0)?.language ?: ""
    val options = listOf("" to stringResource(R.string.lang_system), "en" to "English", "de" to "Deutsch")
    WtCard {
        Column(Modifier.padding(vertical = 4.dp)) {
            options.forEachIndexed { i, (tag, label) ->
                if (i > 0) HorizontalDivider(color = wt.line, modifier = Modifier.padding(horizontal = 16.dp))
                Row(
                    Modifier.fillMaxWidth()
                        .selectable(selected = current == tag) {
                            lm.applicationLocales = if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
                        }
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = current == tag, onClick = null, modifier = Modifier.padding(8.dp))
                    Text(label, color = wt.ink)
                }
            }
        }
    }
    Hint(stringResource(R.string.set_language_hint))
}

/**
 * Day and month on wheels. With [neverLabel], a checkbox below offers "no date" ([onPicked] gets null);
 * [initial] null starts with it ticked.
 */
@Composable
private fun MonthDayDialog(
    title: String, initial: MonthDay?, fallback: MonthDay, neverLabel: String?,
    onPicked: (MonthDay?) -> Unit, onDismiss: () -> Unit,
) {
    val start = initial ?: fallback
    val months = remember { Month.entries.map { it.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()).replaceFirstChar(Char::titlecase) } }
    val days = remember { (1..31).map { "$it" } }
    var d by remember { mutableIntStateOf(start.dayOfMonth - 1) }
    var m by remember { mutableIntStateOf(start.monthValue - 1) }
    // "No date" means "never" only where the dialog offers that (carry-over expiry), not when adding a company day.
    var never by remember { mutableStateOf(neverLabel != null && initial == null) }
    WheelDialog(
        title, stringResource(R.string.done),
        onConfirm = {
            // 31 April and the like become the month's last day; 29 February becomes the 28th (every year has it).
            val month = Month.of(m + 1)
            onPicked(if (never) null else MonthDay.of(month, (d + 1).coerceAtMost(month.minLength())))
        },
        onDismiss = onDismiss,
    ) {
        WheelFrame {
            WheelColumn(days, d, { d = it }, Modifier.width(70.dp), loop = true)
            WheelColumn(months, m, { m = it }, Modifier.width(140.dp), loop = true)
        }
        if (neverLabel != null) Row(
            Modifier.fillMaxWidth().clickable { never = !never }.padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = never, onCheckedChange = { never = it })
            Text(neverLabel, color = wt.ink)
        }
    }
}

/** One yearly company day with what it does in [year]; a day booked as something else can be switched over. */
@Composable
private fun CompanyDayRow(vm: MainViewModel, s: Snapshot, day: MonthDay, year: Int) {
    val ctx = LocalContext.current
    val date = day.atYear(year)
    val type = s.dayType(date)
    val weekday = rememberFmt(R.string.fmt_weekday_day_month).format(date)
    val marked = s.isCompanyDay(date) && type != DayType.COMPANY
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            // A leap year, so that 29 February can be shown too.
            Text(day.atYear(2000).format(rememberFmt(R.string.fmt_day_month)), color = wt.ink)
            Text(
                when {
                    marked -> stringResource(R.string.set_company_marked, weekday, ctx.dayTypeLabel(type))
                    type == DayType.COMPANY -> stringResource(R.string.set_company_counts, weekday)
                    s.holiday(date) != null -> stringResource(R.string.set_company_holiday, weekday)
                    else -> stringResource(R.string.set_company_no_workday, weekday)
                },
                color = wt.ink2, fontSize = 12.sp, lineHeight = 16.sp,
            )
        }
        if (marked) TextAction(stringResource(R.string.set_company_use), { vm.setDayType(date, DayType.COMPANY) })
        IconButton(onClick = { vm.deleteCompanyDay(day) }) {
            Icon(Icons.Filled.Delete, stringResource(R.string.set_company_delete), tint = wt.ink2)
        }
    }
}
