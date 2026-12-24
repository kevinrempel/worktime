package com.kevinrempel.worktime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Sick
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.SickLeave
import com.kevinrempel.worktime.mail.Mail
import com.kevinrempel.worktime.mail.SecretStore
import java.time.LocalDate

/* Sick leave on the phone: the row on Today, the report sheet, "back at work" and the settings page. */

/** On Today: the running sick leave (with "back today"), or the button to report one. */
@Composable
fun SickLeaveRow(vm: MainViewModel, leave: SickLeave?, onReport: () -> Unit) {
    val fmt = rememberFmt(R.string.fmt_day_month)
    if (leave != null) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(wt.grey).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Sick, null, tint = wt.onGrey, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(R.string.sick_banner, fmt.format(LocalDate.parse(leave.from)), fmt.format(LocalDate.parse(leave.until))),
                color = wt.onGrey, fontSize = 13.5.sp, modifier = Modifier.weight(1f),
            )
            TextAction(stringResource(R.string.sick_back_now), { vm.endSickLeaveNow() })
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            TextAction(stringResource(R.string.sick_report), onReport, color = wt.ink2, icon = Icons.Filled.Sick)
        }
    }
}

/** Report sick: first day and expected last one, the mail as it will look, then the mail app. */
@Composable
fun SickLeaveSheet(vm: MainViewModel, settings: AppSettings, onDismiss: () -> Unit) {
    val today = LocalDate.now()
    var from by remember { mutableStateOf(today) }
    var until by remember { mutableStateOf(today) }
    var picking by remember { mutableStateOf<Int?>(null) } // 0 = from, 1 = until
    val fmt = rememberFmt(R.string.fmt_day_month_year)
    val ready = settings.sickProfile.ready
    Sheet(onDismiss) {
        SheetTitle(stringResource(R.string.sick_report))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DateBox(stringResource(R.string.sick_from), fmt.format(from), Modifier.weight(1f)) { picking = 0 }
            DateBox(stringResource(R.string.sick_until), fmt.format(until), Modifier.weight(1f)) { picking = 1 }
        }
        if (ready) MailPreview(vm.sickMail(from, until))
        else Text(stringResource(R.string.sick_setup_first_phone), color = wt.neg, fontSize = 13.sp)
        Hint(stringResource(R.string.sick_marks_days))
        SheetActions(stringResource(R.string.sick_open_mail), { vm.reportSick(from, until); onDismiss() }, onDismiss, confirmEnabled = ready)
    }
    picking?.let { which ->
        DateDialog(if (which == 0) from else until, { picking = null }) { d ->
            if (which == 0) { from = d; if (until.isBefore(d)) until = d } else { until = d; if (from.isAfter(d)) from = d }
            picking = null
        }
    }
}

@Composable
private fun MailPreview(mail: Mail) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(wt.bg).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.sick_preview, mail.to), color = wt.ink2, fontSize = 12.sp)
        Text(mail.subject, color = wt.ink, fontWeight = FontWeight.Medium, fontSize = 14.sp)
        Text(mail.body, color = wt.ink, fontSize = 12.5.sp, lineHeight = 17.sp, fontFamily = FontFamily.Monospace)
    }
}

/** The sick leave ended (first entry, or "back today"): offer the mail. */
@Composable
fun BackAtWorkDialog(vm: MainViewModel) {
    val day by vm.backAtWork.collectAsState()
    val d = day ?: return
    Sheet(vm::dismissBackAtWork) {
        SheetTitle(stringResource(R.string.sick_back_title))
        Text(stringResource(R.string.sick_back_text), color = wt.ink)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(stringResource(R.string.sick_not_now), vm::dismissBackAtWork, wt.card2, wt.ink, Modifier.weight(1f), height = 44.dp)
            PillButton(stringResource(R.string.sick_open_mail), { vm.openBackAtWorkMail(d) }, wt.accent, wt.onAccent, Modifier.weight(1f), height = 44.dp)
        }
    }
}

/** Settings › Sick leave: name, secretary and language (synced), birth date and insurance number (this phone only). */
@Composable
fun SickLeaveSettings(vm: MainViewModel, settings: AppSettings) {
    val p = settings.sickProfile
    val fmt = rememberFmt(R.string.fmt_day_month_year)
    var editing by remember { mutableStateOf<String?>(null) } // which text is being edited
    var pickBirth by remember { mutableStateOf(false) }
    var birth by remember { mutableStateOf(vm.secrets.get(SecretStore.BIRTH_DATE)) }
    var insurance by remember { mutableStateOf(vm.secrets.get(SecretStore.INSURANCE)) }
    val none = stringResource(R.string.sick_not_set)
    val langDe = stringResource(R.string.sick_lang_de)
    val langEn = stringResource(R.string.sick_lang_en)

    SectionLabel(stringResource(R.string.sick_details))
    WtCard {
        Column {
            SettingRow(stringResource(R.string.sick_name), p.name.ifBlank { none }) { editing = "name" }
            HorizontalDivider(color = wt.line)
            SettingRow(stringResource(R.string.sick_secretary), p.secretaryEmail.ifBlank { none }) { editing = "secretary" }
            HorizontalDivider(color = wt.line)
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                PillSelector(listOf("de", "en"), p.language, { l -> vm.updateSettings { it.copy(sickProfile = it.sickProfile.copy(language = l)) } }, {
                    if (it == "de") langDe else langEn
                })
            }
        }
    }
    SectionLabel(stringResource(R.string.sick_private))
    WtCard {
        Column {
            SettingRow(stringResource(R.string.sick_birth), birth?.let { runCatching { fmt.format(LocalDate.parse(it)) }.getOrNull() } ?: none) { pickBirth = true }
            HorizontalDivider(color = wt.line)
            SettingRow(stringResource(R.string.sick_insurance), insurance ?: none) { editing = "insurance" }
        }
    }
    Hint(stringResource(R.string.sick_details_hint))

    if (pickBirth) {
        DateDialog(birth?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.of(1990, 1, 1), { pickBirth = false }) { d ->
            vm.secrets.set(SecretStore.BIRTH_DATE, d.toString())
            birth = d.toString()
            pickBirth = false
        }
    }
    editing?.let { what ->
        val (title, initial) = when (what) {
            "name" -> stringResource(R.string.sick_name) to p.name
            "secretary" -> stringResource(R.string.sick_secretary) to p.secretaryEmail
            else -> stringResource(R.string.sick_insurance) to insurance.orEmpty()
        }
        TextSheet(title, initial, onDismiss = { editing = null }) { v ->
            when (what) {
                "name" -> vm.updateSettings { it.copy(sickProfile = it.sickProfile.copy(name = v.trim())) }
                "secretary" -> vm.updateSettings { it.copy(sickProfile = it.sickProfile.copy(secretaryEmail = v.trim())) }
                else -> { vm.secrets.set(SecretStore.INSURANCE, v.trim().ifEmpty { null }); insurance = v.trim().ifEmpty { null } }
            }
            editing = null
        }
    }
}

@Composable
private fun SettingRow(title: String, value: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = wt.ink, modifier = Modifier.weight(1f))
        Text(value, color = wt.accentInk, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** One text in a sheet (the sheet closes on leaving the app, so no focus is left behind). */
@Composable
private fun TextSheet(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    Sheet(onDismiss) {
        SheetTitle(title)
        OutlinedTextField(text, { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
        SheetActions(stringResource(R.string.save), { onSave(text) }, onDismiss)
    }
}
