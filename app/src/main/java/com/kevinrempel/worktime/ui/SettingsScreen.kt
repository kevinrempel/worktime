package com.kevinrempel.worktime.ui

import com.kevinrempel.worktime.notify.StatusNotification.LiveUpdate
import android.app.LocaleManager
import android.content.Intent
import android.os.Build
import android.os.LocaleList
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.material3.AlertDialog
import com.kevinrempel.worktime.backup.AutoBackup
import com.kevinrempel.worktime.backup.BackupFiles
import com.kevinrempel.worktime.fmtTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel, openPlaces: () -> Unit, open: (String) -> Unit = {}) {
    val snap by vm.snapshot.collectAsState()
    val context = LocalContext.current
    val dateFmt = rememberFmt(R.string.fmt_day_month_year)
    val holFmt = rememberFmt(R.string.fmt_weekday_day_month)
    var showDatePicker by remember { mutableStateOf(false) }
    var addCompanyDay by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = wt.bg,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_settings), fontWeight = FontWeight.Medium) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = wt.bg, scrolledContainerColor = wt.bg),
            )
        },
    ) { inner ->
        val settings = snap?.settings ?: return@Scaffold
        val today = LocalDate.now()
        Column(
            Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionLabel(stringResource(R.string.places_title))
            WtCard(onClick = openPlaces) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(snap?.activePlaces.orEmpty().joinToString(", ") { context.placeName(it) }, color = wt.ink, maxLines = 2)
                        Text(stringResource(R.string.set_places_sub), color = wt.ink2, fontSize = 12.sp)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = wt.ink2)
                }
            }

            SectionLabel(stringResource(R.string.set_working_time))
            WtCard {
                val current = snap?.contractOn(today)
                NavRow(
                    stringResource(R.string.contracts_title),
                    current?.let { c ->
                        stringResource(R.string.contract_summary, fmtDur(c.weeklyMinutes * 60_000L), c.workdaysPerWeek, fmtDays(c.vacationDays, context.locale))
                    } ?: stringResource(R.string.contracts_none_today),
                ) { open("contracts") }
                HorizontalDivider(color = wt.line)
                NavRow(
                    stringResource(R.string.activities_title),
                    snap?.activeActivities.orEmpty().joinToString(", ") { context.activityName(it) },
                ) { open("activities") }
            }

            SectionLabel(stringResource(R.string.company_title))
            WtCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val days = snap?.companyDays.orEmpty()
                    if (days.isEmpty()) Text(stringResource(R.string.company_none), color = wt.ink2)
                    days.forEach { md ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(companyDayLabel(md, context.dateFmt(R.string.fmt_day_month)), color = wt.ink, modifier = Modifier.weight(1f))
                            TextAction(stringResource(R.string.remove), { vm.removeCompanyDay(md) }, color = wt.ink2)
                        }
                    }
                    TextAction(stringResource(R.string.company_add), { addCompanyDay = true }, icon = Icons.Filled.Add)
                }
            }
            Hint(stringResource(R.string.company_hint))

            CalendarSection(vm)
            ProfileSection(vm)
            MailSection(vm)

            SectionLabel(stringResource(R.string.set_holidays))
            WtCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.updateSettings { it.copy(holidaysEnabled = !it.holidaysEnabled) } },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.set_lower_saxony), color = wt.ink)
                            Text(stringResource(R.string.set_holidays_sub), color = wt.ink2, fontSize = 12.sp)
                        }
                        Switch(
                            checked = settings.holidaysEnabled,
                            onCheckedChange = { on -> vm.updateSettings { it.copy(holidaysEnabled = on) } },
                            colors = SwitchDefaults.colors(checkedTrackColor = wt.accentInk, checkedThumbColor = wt.card),
                        )
                    }
                    if (settings.holidaysEnabled) {
                        HorizontalDivider(color = wt.line)
                        Holidays.lowerSaxony(today.year).forEach { (d, h) ->
                            val name = context.holidayName(h)
                            val past = d.isBefore(today)
                            Row {
                                Text(holFmt.format(d), color = if (past) wt.ink2 else wt.ink, fontSize = 13.sp, modifier = Modifier.width(110.dp))
                                Text(name, color = if (past) wt.ink2 else wt.ink, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
            Hint(stringResource(R.string.set_holidays_hint))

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

            BackupSection(vm)

            if (Build.VERSION.SDK_INT >= 33) {
                SectionLabel(stringResource(R.string.set_language))
                LanguagePicker()
            }

            SectionLabel("NFC")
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
                    if (vm.nfcStatus != NfcStatus.UNAVAILABLE) TextAction(stringResource(R.string.set_nfc_settings), { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) })
                }
                HorizontalDivider(color = wt.line)
                NavRow(stringResource(R.string.tab_tags), pluralStringResource(R.plurals.tags_count, snap?.tags.orEmpty().size, snap?.tags.orEmpty().size)) { open("tags") }
            }
            Hint(stringResource(R.string.set_nfc_hint))
            Hint(stringResource(R.string.set_break_hint))

            SectionLabel(stringResource(R.string.set_icon))
            IconPicker()
            Hint(stringResource(R.string.set_icon_hint))
        }

        if (addCompanyDay) {
            val state = rememberDatePickerState(initialSelectedDateMillis = LocalDate.of(today.year, 12, 24).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            DatePickerDialog(
                onDismissRequest = { addCompanyDay = false },
                confirmButton = {
                    TextAction("OK", {
                        state.selectedDateMillis?.let { ms ->
                            vm.addCompanyDay(com.kevinrempel.worktime.data.Snapshot.monthDay(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()))
                        }
                        addCompanyDay = false
                    })
                },
                dismissButton = { TextAction(stringResource(R.string.cancel), { addCompanyDay = false }, color = wt.ink2) },
            ) { DatePicker(state = state, title = { Text(stringResource(R.string.company_pick), modifier = Modifier.padding(start = 24.dp, top = 16.dp)) }) }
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

/** Backup file by hand, restore, and automatic backups into a chosen (e.g. Nextcloud) folder. */
@Composable
private fun BackupSection(vm: MainViewModel) {
    val status by vm.autoBackup.collectAsState()
    val dateFmt = rememberFmt(R.string.fmt_day_month_year)
    fun whenText(ms: Long) = dateFmt.format(Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault())) + ", " + fmtTime(ms)

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.exportBackup(uri)
    }
    // Any type: file managers and cloud apps often don't know that .json is JSON.
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.loadBackup(uri)
    }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.setAutoBackupFolder(uri)
    }

    SectionLabel(stringResource(R.string.bk_title))
    WtCard {
        Row(
            Modifier.fillMaxWidth()
                .clickable { saveLauncher.launch(BackupFiles.fileName(System.currentTimeMillis())) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.bk_save), color = wt.ink)
                Text(stringResource(R.string.bk_save_sub), color = wt.ink2, fontSize = 12.sp)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = wt.ink2)
        }
        HorizontalDivider(color = wt.line)
        Row(
            Modifier.fillMaxWidth()
                .clickable { openLauncher.launch(arrayOf("*/*")) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.bk_restore), color = wt.ink)
                Text(stringResource(R.string.bk_restore_sub), color = wt.ink2, fontSize = 12.sp)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = wt.ink2)
        }
    }

    SectionLabel(stringResource(R.string.bk_auto_title))
    WtCard {
        Row(
            Modifier.fillMaxWidth()
                .clickable { folderLauncher.launch(status.folder) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.bk_auto_folder), color = wt.ink)
                Text(
                    status.folderName ?: stringResource(R.string.bk_auto_off),
                    color = if (status.enabled) wt.accentInk else wt.ink2, fontSize = 12.sp,
                )
            }
            Text(
                stringResource(if (status.enabled) R.string.bk_auto_change else R.string.bk_auto_choose),
                color = wt.accentInk, fontWeight = FontWeight.Medium,
            )
        }
        if (status.enabled) {
            HorizontalDivider(color = wt.line)
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                val line = when {
                    status.running -> stringResource(R.string.bk_auto_running)
                    status.error != null -> stringResource(R.string.bk_auto_failed, whenText(status.errorAt), status.error.orEmpty())
                    status.lastSuccess > 0 -> stringResource(R.string.bk_auto_last, whenText(status.lastSuccess))
                    else -> stringResource(R.string.bk_auto_never)
                }
                Text(line, color = if (status.error != null && !status.running) wt.neg else wt.ink)
                Text(stringResource(R.string.bk_auto_rule, AutoBackup.KEEP), color = wt.ink2, fontSize = 12.sp)
            }
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 4.dp), horizontalArrangement = Arrangement.End) {
                TextAction(stringResource(R.string.bk_auto_turn_off), { vm.turnOffAutoBackup() }, color = wt.ink2)
                TextAction(stringResource(R.string.bk_auto_now), { vm.autoBackupNow() }, enabled = !status.running)
            }
        }
    }
    Hint(stringResource(R.string.bk_auto_hint))

    // ---- Sync with the desktop app and other phones ----
    val sync by vm.sync.collectAsState()
    SectionLabel(stringResource(R.string.sync_title))
    WtCard {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = status.enabled) { vm.setSyncEnabled(!sync.enabled) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.sync_switch), color = if (status.enabled) wt.ink else wt.ink2)
                Text(
                    when {
                        !status.enabled -> stringResource(R.string.sync_needs_folder)
                        !sync.enabled -> stringResource(R.string.sync_off)
                        sync.running -> stringResource(R.string.sync_running)
                        sync.error != null -> stringResource(R.string.sync_failed, sync.error.orEmpty())
                        sync.lastSync > 0 && sync.devices.isEmpty() -> stringResource(R.string.sync_alone, whenText(sync.lastSync))
                        sync.lastSync > 0 -> stringResource(R.string.sync_last, whenText(sync.lastSync), sync.devices.joinToString(", "))
                        else -> stringResource(R.string.sync_never)
                    },
                    color = if (sync.error != null && sync.enabled) wt.neg else wt.ink2, fontSize = 12.sp,
                )
            }
            Switch(
                checked = sync.enabled && status.enabled,
                enabled = status.enabled,
                onCheckedChange = { vm.setSyncEnabled(it) },
                colors = SwitchDefaults.colors(checkedTrackColor = wt.accentInk, checkedThumbColor = wt.card),
            )
        }
        if (sync.enabled && status.enabled) {
            Row(Modifier.fillMaxWidth().padding(end = 4.dp, bottom = 4.dp), horizontalArrangement = Arrangement.End) {
                TextAction(stringResource(R.string.sync_now), { vm.syncNow() }, enabled = !sync.running)
            }
        }
    }
    Hint(stringResource(R.string.sync_hint))

    vm.pendingRestore?.let { d ->
        AlertDialog(
            onDismissRequest = { vm.cancelRestore() },
            containerColor = wt.card,
            title = { Text(stringResource(R.string.bk_confirm_title), fontWeight = FontWeight.SemiBold, fontSize = 20.sp) },
            text = {
                Text(
                    stringResource(
                        R.string.bk_confirm_text,
                        if (d.createdAt > 0) whenText(d.createdAt) else "?",
                        d.sessions.size, d.tags.size, d.places.size,
                    ),
                    color = wt.ink,
                )
            },
            confirmButton = { TextAction(stringResource(R.string.bk_confirm_replace), { vm.confirmRestore() }, color = wt.neg) },
            dismissButton = { TextAction(stringResource(R.string.cancel), { vm.cancelRestore() }, color = wt.ink2) },
        )
    }
}

/** "24 December" for a stored "12-24" (in a leap year, so 29 February works too). */
private fun companyDayLabel(monthDay: String, fmt: DateTimeFormatter): String = runCatching {
    val (m, d) = monthDay.split("-").map { it.toInt() }
    fmt.format(LocalDate.of(2024, m, d))
}.getOrDefault(monthDay)

/** A settings row that opens another screen: title, one line below, arrow. */
@Composable
private fun NavRow(title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = wt.ink)
            Text(sub, color = wt.ink2, fontSize = 12.sp, maxLines = 2)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = wt.ink2)
    }
}
