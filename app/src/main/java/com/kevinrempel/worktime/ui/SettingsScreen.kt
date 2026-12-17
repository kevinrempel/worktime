package com.kevinrempel.worktime.ui

import com.kevinrempel.worktime.notify.StatusNotification.LiveUpdate
import android.content.Intent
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

private val dateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val holFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel) {
    val snap by vm.snapshot.collectAsState()
    val context = LocalContext.current
    var showDatePicker by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = wt.bg,
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.Medium) },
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
            SectionLabel("Target hours per day")
            WtCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DayOfWeek.entries.forEachIndexed { i, day ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(day.getDisplayName(TextStyle.FULL, Locale.ENGLISH), color = wt.ink, modifier = Modifier.weight(1f))
                            DurationField(settings.dailyTargetMinutes[i], onChange = { m ->
                                vm.updateSettings { st -> st.copy(dailyTargetMinutes = st.dailyTargetMinutes.toMutableList().also { it[i] = m.coerceIn(0, 24 * 60) }) }
                            })
                        }
                    }
                    HorizontalDivider(color = wt.line)
                    Row {
                        Text("Per week", fontWeight = FontWeight.Medium, color = wt.ink, modifier = Modifier.weight(1f))
                        Text("${fmtDur(settings.weeklyTargetMinutes * 60_000L)} h", fontWeight = FontWeight.Medium, color = wt.ink)
                    }
                }
            }
            Hint("Enter hours as 6, 6:30 or 6.5. Office and home office count the same towards the target.")

            SectionLabel("Public holidays")
            WtCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.updateSettings { it.copy(holidaysEnabled = !it.holidaysEnabled) } },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Lower Saxony (Niedersachsen)", color = wt.ink)
                            Text("Added automatically and counted as days off", color = wt.ink2, fontSize = 12.sp)
                        }
                        Switch(
                            checked = settings.holidaysEnabled,
                            onCheckedChange = { on -> vm.updateSettings { it.copy(holidaysEnabled = on) } },
                            colors = SwitchDefaults.colors(checkedTrackColor = wt.accentInk, checkedThumbColor = wt.card),
                        )
                    }
                    if (settings.holidaysEnabled) {
                        HorizontalDivider(color = wt.line)
                        Holidays.lowerSaxony(today.year).forEach { (d, name) ->
                            val past = d.isBefore(today)
                            Row {
                                Text(holFmt.format(d), color = if (past) wt.ink2 else wt.ink, fontSize = 13.sp, modifier = Modifier.width(96.dp))
                                Text(name, color = if (past) wt.ink2 else wt.ink, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
            Hint("If you work on a holiday, open that day and choose Work. The time then counts as overtime.")

            SectionLabel("Notifications")
            WtCard {
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { vm.updateSettings { it.copy(statusNotification = !it.statusNotification) } }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Show while signed in", color = wt.ink)
                        Text("No sound. Worked time, progress and a timer in the status bar", color = wt.ink2, fontSize = 12.sp)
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
                            Text("Samsung pill workaround", color = wt.ink)
                            Text("Needed for the pill on One UI. Samsung then labels it \"Gemini Intelligence\".", color = wt.ink2, fontSize = 12.sp)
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

            SectionLabel("Overtime balance")
            WtCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth().clickable { showDatePicker = true }, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Count from", color = wt.ink)
                            Text("Days before this are not counted", color = wt.ink2, fontSize = 12.sp)
                        }
                        Text(dateFmt.format(settings.trackingStart), color = wt.accentInk, fontWeight = FontWeight.Medium)
                    }
                    HorizontalDivider(color = wt.line)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Starting balance", color = wt.ink)
                            Text("Carried over, e.g. 4:30 or -2:00", color = wt.ink2, fontSize = 12.sp)
                        }
                        DurationField(settings.startingBalanceMinutes, signed = true, onChange = { m -> vm.updateSettings { it.copy(startingBalanceMinutes = m) } })
                    }
                }
            }

            SectionLabel("CSV export format")
            WtCard {
                Column(Modifier.padding(vertical = 4.dp)) {
                    listOf(true to "Excel, German settings (; and 6,50)", false to "International (, and 6.50)").forEachIndexed { i, (german, label) ->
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
            Hint("Export a month from the History tab. The file has a Place column and separate Office / Home office / Lab hours.")

            SectionLabel("NFC")
            WtCard {
                Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when (vm.nfcStatus) {
                            NfcStatus.OK -> "NFC is on"
                            NfcStatus.DISABLED -> "NFC is off"
                            NfcStatus.UNAVAILABLE -> "No NFC on this phone"
                        },
                        color = wt.ink, modifier = Modifier.weight(1f),
                    )
                    if (vm.nfcStatus != NfcStatus.UNAVAILABLE) TextAction("NFC settings", { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) })
                }
            }
            Hint("Tags also work when the app is closed: hold a tag to the unlocked phone and WorkTime signs you in or out in the background.")
            Hint("A notification reminds you when a break lasts longer than 1 hour. If it arrives late, set WorkTime to “Unrestricted” in Settings → Apps → WorkTime → Battery.")

            SectionLabel("App icon")
            IconPicker()
            Hint("After a change the launcher needs a few seconds to show the new icon. On some launchers the home-screen icon is removed; add it again from the app list.")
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
                dismissButton = { TextAction("Cancel", { showDatePicker = false }, color = wt.ink2) },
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
                            Text(icon.label, color = if (selected) wt.accentInk else wt.ink, fontSize = 12.sp,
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
        Image(painterResource(icon.foreground), contentDescription = icon.label, modifier = Modifier.requiredSize(size * 1.5f))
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
    val (title, detail) = when (state) {
        LiveUpdate.SHOWN -> "Status bar pill: on" to "Shown as a Live Update"
        LiveUpdate.WAITING -> "Status bar pill: allowed" to "Appears when you sign in"
        LiveUpdate.TURNED_OFF -> "Status bar pill: turned off" to "Live notifications are off for WorkTime. Tap to turn them on."
        LiveUpdate.NOT_PROMOTED -> "Status bar pill: not shown" to "Allowed, but the phone shows it as a normal notification"
        LiveUpdate.NEEDS_ANDROID_16 -> "Status bar pill: not available" to "Needs Android 16"
    }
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
