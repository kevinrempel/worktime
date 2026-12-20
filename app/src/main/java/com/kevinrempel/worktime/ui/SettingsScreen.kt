package com.kevinrempel.worktime.ui

import com.kevinrempel.worktime.notify.StatusNotification.LiveUpdate
import android.app.LocaleManager
import android.content.Intent
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.pluralStringResource
import com.kevinrempel.worktime.data.GermanState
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
fun SettingsScreen(vm: MainViewModel, openPlaces: () -> Unit) {
    val snap by vm.snapshot.collectAsState()
    val context = LocalContext.current
    val dateFmt = rememberFmt(R.string.fmt_day_month_year)
    val holFmt = rememberFmt(R.string.fmt_weekday_day_month)
    var showDatePicker by remember { mutableStateOf(false) }
    var showStates by remember { mutableStateOf(false) }
    var showVacationDays by remember { mutableStateOf(false) }
    var holYear by rememberSaveable { mutableIntStateOf(LocalDate.now().year) }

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

            SectionLabel(stringResource(R.string.set_targets))
            WtCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DayOfWeek.entries.forEachIndexed { i, day ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(day.getDisplayName(TextStyle.FULL, context.locale), color = wt.ink, modifier = Modifier.weight(1f))
                            DurationField(settings.dailyTargetMinutes[i], onChange = { m ->
                                vm.updateSettings { st -> st.copy(dailyTargetMinutes = st.dailyTargetMinutes.toMutableList().also { it[i] = m.coerceIn(0, 24 * 60) }) }
                            })
                        }
                    }
                    HorizontalDivider(color = wt.line)
                    Row {
                        Text(stringResource(R.string.set_per_week), fontWeight = FontWeight.Medium, color = wt.ink, modifier = Modifier.weight(1f))
                        Text("${fmtDur(settings.weeklyTargetMinutes * 60_000L)} h", fontWeight = FontWeight.Medium, color = wt.ink)
                    }
                }
            }
            Hint(stringResource(R.string.set_targets_hint))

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
                    Modifier.fillMaxWidth().clickable { showVacationDays = true }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.set_vacation_days), color = wt.ink)
                        Text(stringResource(R.string.set_vacation_days_sub), color = wt.ink2, fontSize = 12.sp)
                    }
                    Text(pluralStringResource(R.plurals.n_days, settings.vacationDaysPerYear, settings.vacationDaysPerYear), color = wt.accentInk, fontWeight = FontWeight.Medium)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = wt.ink2)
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
                if (settings.statusNotification) {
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
                    LiveUpdateRow()
                }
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
            }
            Hint(stringResource(R.string.set_nfc_hint))
            Hint(stringResource(R.string.set_break_hint))

            SectionLabel(stringResource(R.string.set_icon))
            IconPicker()
            Hint(stringResource(R.string.set_icon_hint))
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
            var n by remember { mutableIntStateOf(settings.vacationDaysPerYear) }
            AlertDialog(
                onDismissRequest = { showVacationDays = false },
                containerColor = wt.card,
                title = { Text(stringResource(R.string.set_vacation_days), fontWeight = FontWeight.SemiBold, fontSize = 20.sp) },
                text = {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { if (n > 0) n-- }) { Icon(Icons.Filled.Remove, "−", tint = wt.ink) }
                        Text("$n", fontSize = 28.sp, fontWeight = FontWeight.Medium, color = wt.ink, textAlign = TextAlign.Center, modifier = Modifier.width(72.dp))
                        IconButton(onClick = { if (n < 100) n++ }) { Icon(Icons.Filled.Add, "+", tint = wt.ink) }
                    }
                },
                confirmButton = {
                    TextAction(stringResource(R.string.done), {
                        vm.updateSettings { it.copy(vacationDaysPerYear = n) }
                        showVacationDays = false
                    })
                },
                dismissButton = { TextAction(stringResource(R.string.cancel), { showVacationDays = false }, color = wt.ink2) },
            )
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
private fun DurationField(minutes: Int, onChange: (Int) -> Unit, signed: Boolean = false) {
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
