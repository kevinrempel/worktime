package com.kevinrempel.worktime.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.calendar.AndroidCalendar
import com.kevinrempel.worktime.calendar.CalendarRole
import com.kevinrempel.worktime.fmtTime
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Text setting that saves itself half a second after typing stops. */
@Composable
private fun SettingField(
    label: String, value: String, onSave: (String) -> Unit,
    keyboard: KeyboardType = KeyboardType.Text, password: Boolean = false, placeholder: String? = null,
) {
    var text by remember { mutableStateOf(value) }
    LaunchedEffect(value) { if (text != value && !password) text = value }
    LaunchedEffect(text) {
        delay(500)
        if (text != value) onSave(text)
    }
    OutlinedTextField(
        value = text, onValueChange = { text = it }, singleLine = true,
        label = { Text(label) },
        placeholder = placeholder?.let { p -> { Text(p) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ChoiceRow(title: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = wt.ink2, fontSize = 12.sp)
        PillSelector(options.map { it.first }, selected, onSelect, { k -> options.first { it.first == k }.second })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSection(vm: MainViewModel) {
    val snap by vm.snapshot.collectAsState()
    val p = snap?.settings?.profile ?: return
    val dateFmt = rememberFmt(R.string.fmt_day_month_year)
    var pickBirth by remember { mutableStateOf(false) }
    SectionLabel(stringResource(R.string.profile_title))
    WtCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingField(stringResource(R.string.profile_name), p.name, { v -> vm.updateSettings { it.copy(profile = it.profile.copy(name = v.trim())) } })
            Row(Modifier.fillMaxWidth().clickable { pickBirth = true }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.profile_birth), color = wt.ink, modifier = Modifier.weight(1f))
                Text(
                    p.birthDate.takeIf { it.isNotBlank() }?.let { runCatching { dateFmt.format(LocalDate.parse(it)) }.getOrNull() } ?: stringResource(R.string.profile_choose),
                    color = wt.accentInk, fontWeight = FontWeight.Medium,
                )
            }
            SettingField(stringResource(R.string.profile_insurance), p.insuranceNumber, { v -> vm.updateSettings { it.copy(profile = it.profile.copy(insuranceNumber = v.trim())) } })
            SettingField(stringResource(R.string.profile_secretary), p.secretaryEmail, { v -> vm.updateSettings { it.copy(profile = it.profile.copy(secretaryEmail = v.trim())) } }, KeyboardType.Email)
        }
    }
    Hint(stringResource(R.string.profile_hint))

    if (pickBirth) {
        val initial = p.birthDate.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.of(1990, 1, 1)
        val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickBirth = false },
            confirmButton = {
                TextAction("OK", {
                    state.selectedDateMillis?.let { ms ->
                        val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate().toString()
                        vm.updateSettings { it.copy(profile = it.profile.copy(birthDate = d)) }
                    }
                    pickBirth = false
                })
            },
            dismissButton = { TextAction(stringResource(R.string.cancel), { pickBirth = false }, color = wt.ink2) },
        ) { DatePicker(state = state) }
    }
}

@Composable
fun MailSection(vm: MainViewModel) {
    val snap by vm.snapshot.collectAsState()
    val m = snap?.settings?.mail ?: return
    var passwordSet by remember { mutableStateOf(vm.mailPasswordSet()) }
    SectionLabel(stringResource(R.string.mail_title))
    WtCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingField(stringResource(R.string.mail_server), m.host, { v -> vm.updateSettings { it.copy(mail = it.mail.copy(host = v.trim())) } }, placeholder = "smtp.example.org")
            ChoiceRow(
                stringResource(R.string.mail_security),
                listOf("STARTTLS" to "STARTTLS (587)", "SSL" to "SSL/TLS (465)"), m.security,
            ) { sec -> vm.updateSettings { it.copy(mail = it.mail.copy(security = sec, port = if (sec == "SSL") 465 else 587)) } }
            SettingField(stringResource(R.string.mail_port), m.port.toString(), { v -> v.trim().toIntOrNull()?.let { p -> vm.updateSettings { it.copy(mail = it.mail.copy(port = p)) } } }, KeyboardType.Number)
            SettingField(stringResource(R.string.mail_user), m.user, { v -> vm.updateSettings { it.copy(mail = it.mail.copy(user = v.trim())) } }, KeyboardType.Email)
            SettingField(
                stringResource(R.string.mail_password), "", { v -> vm.setMailPassword(v); passwordSet = v.isNotEmpty() },
                KeyboardType.Password, password = true,
                placeholder = stringResource(if (passwordSet) R.string.mail_password_saved else R.string.mail_password_none),
            )
            SettingField(stringResource(R.string.mail_from), m.from, { v -> vm.updateSettings { it.copy(mail = it.mail.copy(from = v.trim())) } }, KeyboardType.Email)
            ChoiceRow(stringResource(R.string.mail_language), listOf("de" to "Deutsch", "en" to "English"), m.language) { l ->
                vm.updateSettings { it.copy(mail = it.mail.copy(language = l)) }
            }
            HorizontalDivider(color = wt.line)
            Row(Modifier.fillMaxWidth().clickable { vm.updateSettings { it.copy(mail = it.mail.copy(resumeMail = !it.mail.resumeMail)) } }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.mail_resume), color = wt.ink)
                    Text(stringResource(R.string.mail_resume_sub), color = wt.ink2, fontSize = 12.sp)
                }
                Switch(
                    checked = m.resumeMail, onCheckedChange = { on -> vm.updateSettings { it.copy(mail = it.mail.copy(resumeMail = on)) } },
                    colors = SwitchDefaults.colors(checkedTrackColor = wt.accentInk, checkedThumbColor = wt.card),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextAction(stringResource(R.string.mail_test), { vm.sendTestMail() })
            }
        }
    }
    Hint(stringResource(R.string.mail_hint))
}

@Composable
fun CalendarSection(vm: MainViewModel) {
    val status by vm.calendar.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var hasPermission by remember { mutableStateOf(AndroidCalendar.hasPermission(ctx)) }
    var calendars by remember { mutableStateOf(if (hasPermission) vm.calendars() else emptyList()) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        if (granted) { calendars = vm.calendars(); vm.setCalendarEnabled(true) }
    }
    val dateFmt = rememberFmt(R.string.fmt_day_month_year)

    SectionLabel(stringResource(R.string.cal_title))
    WtCard {
        Row(
            Modifier.fillMaxWidth().clickable { if (!status.enabled && !hasPermission) askPermission.launch(Manifest.permission.READ_CALENDAR) else vm.setCalendarEnabled(!status.enabled) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.cal_switch), color = wt.ink)
                Text(
                    when {
                        !status.enabled -> stringResource(R.string.cal_off)
                        status.running -> stringResource(R.string.cal_running)
                        status.error != null -> stringResource(R.string.cal_failed, status.error.orEmpty())
                        status.roles.isEmpty() -> stringResource(R.string.cal_none_chosen)
                        status.lastImport > 0 -> stringResource(
                            R.string.cal_last,
                            dateFmt.format(Instant.ofEpochMilli(status.lastImport).atZone(java.time.ZoneId.systemDefault())) + ", " + fmtTime(status.lastImport),
                            status.lastChanges,
                        )
                        else -> stringResource(R.string.cal_never)
                    },
                    color = if (status.error != null && status.enabled) wt.neg else wt.ink2, fontSize = 12.sp,
                )
            }
            Switch(
                checked = status.enabled,
                onCheckedChange = { on -> if (on && !hasPermission) askPermission.launch(Manifest.permission.READ_CALENDAR) else vm.setCalendarEnabled(on) },
                colors = SwitchDefaults.colors(checkedTrackColor = wt.accentInk, checkedThumbColor = wt.card),
            )
        }
        if (status.enabled && hasPermission) {
            if (calendars.isEmpty()) {
                HorizontalDivider(color = wt.line)
                Text(stringResource(R.string.cal_no_calendars), color = wt.ink2, modifier = Modifier.padding(16.dp))
            }
            calendars.forEach { cal ->
                HorizontalDivider(color = wt.line)
                CalendarRow(cal, status.roles[cal.id] ?: CalendarRole.OFF) { vm.setCalendarRole(cal.id, it) }
            }
            Row(Modifier.fillMaxWidth().padding(end = 4.dp, bottom = 4.dp), horizontalArrangement = Arrangement.End) {
                TextAction(stringResource(R.string.cal_import_now), { vm.importCalendar() }, enabled = !status.running)
            }
        }
    }
    Hint(stringResource(R.string.cal_hint))
}

@Composable
private fun roleLabel(r: CalendarRole): String = stringResource(
    when (r) {
        CalendarRole.OFF -> R.string.cal_role_off
        CalendarRole.AUTO -> R.string.cal_role_auto
        CalendarRole.MEETING -> R.string.cal_role_meeting
        CalendarRole.TRAVEL -> R.string.cal_role_travel
        CalendarRole.VACATION -> R.string.cal_role_vacation
    },
)

@Composable
private fun CalendarRow(cal: AndroidCalendar.Cal, role: CalendarRole, onRole: (CalendarRole) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable { open = true }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(Color(cal.color or 0xFF000000.toInt())))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(cal.name, color = wt.ink)
            Text(cal.account, color = wt.ink2, fontSize = 12.sp, maxLines = 1)
        }
        Box {
            Text(roleLabel(role), color = if (role == CalendarRole.OFF) wt.ink2 else wt.accentInk, fontWeight = FontWeight.Medium)
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                CalendarRole.entries.forEach { r ->
                    DropdownMenuItem(text = { Text(roleLabel(r)) }, onClick = { open = false; onRole(r) })
                }
            }
        }
    }
}
