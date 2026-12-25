package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Sick
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.SickLeave
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.ui.Choice
import com.kevinrempel.worktime.desktop.ui.DateField
import com.kevinrempel.worktime.desktop.ui.Hint
import com.kevinrempel.worktime.desktop.ui.PaneScaffold
import com.kevinrempel.worktime.desktop.ui.PillButton
import com.kevinrempel.worktime.desktop.ui.SectionLabel
import com.kevinrempel.worktime.desktop.ui.Sheet
import com.kevinrempel.worktime.desktop.ui.SheetTitle
import com.kevinrempel.worktime.desktop.ui.TextAction
import com.kevinrempel.worktime.desktop.ui.WidthAware
import com.kevinrempel.worktime.desktop.ui.WtCard
import com.kevinrempel.worktime.desktop.ui.dateFmt
import com.kevinrempel.worktime.desktop.ui.parseDate
import com.kevinrempel.worktime.mail.Mail
import com.kevinrempel.worktime.mail.SecretStore
import com.kevinrempel.worktime.ui.wt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Sick leave: report sick (the mail opens filled in, you send it; the working days are marked),
 * the running sick leave with "back at work today", and your details for the mails.
 */
@Composable
fun SickPane(app: DesktopApp) {
    val settings by app.settings.state.collectAsState()
    val profile = settings.sickProfile
    val today = LocalDate.now()
    var from by remember { mutableStateOf(today) }
    var until by remember { mutableStateOf(today) }
    var opening by remember { mutableStateOf(false) }
    // The mail as it will look; reading the keyring takes a moment, so off the UI thread.
    var mail by remember { mutableStateOf<Mail?>(null) }
    LaunchedEffect(from, until, profile) { mail = withContext(Dispatchers.IO) { app.sickMail(from, until) } }

    PaneScaffold(tr("sick_title")) {
        settings.sickLeave?.let { LeaveBanner(app, it) }
        WidthAware { wide ->
            val report = @Composable { m: Modifier ->
                WtCard(m) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(tr("sick_report"), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = wt.ink)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            DateField(from, { from = it; if (until.isBefore(it)) until = it }, tr("sick_from"))
                            DateField(until, { until = it; if (from.isAfter(it)) from = it }, tr("sick_until"))
                        }
                        if (!profile.ready) Text(tr("sick_setup_first"), color = wt.neg, fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            PillButton(
                                tr("sick_open_mail"), { if (profile.ready && !opening) { opening = true; app.reportSick(from, until) { opening = false } } },
                                if (profile.ready) wt.accent else wt.card2, if (profile.ready) wt.onAccent else wt.ink2, icon = Icons.Filled.Mail,
                            )
                            mail?.let { CopyAction(it) }
                        }
                        Hint(tr("sick_marks_days"))
                    }
                }
            }
            val preview = @Composable { m: Modifier -> mail?.let { MailPreview(it, m) } }
            if (wide) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { report(Modifier.weight(1f)); preview(Modifier.weight(1f)) }
            else Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { report(Modifier.fillMaxWidth()); preview(Modifier.fillMaxWidth()) }
        }
        SectionLabel(tr("sick_details"))
        Details(app)
        Hint(tr("sick_details_hint"))
    }
}

@Composable
private fun LeaveBanner(app: DesktopApp, leave: SickLeave) {
    val fmt = dateFmt("fmt_day_month")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(wt.grey).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Sick, null, tint = wt.onGrey, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            tr("sick_banner", fmt.format(LocalDate.parse(leave.from)), fmt.format(LocalDate.parse(leave.until))),
            color = wt.onGrey, fontSize = 14.sp, modifier = Modifier.weight(1f),
        )
        TextAction(tr("sick_back_now"), app::endSickLeaveNow)
    }
}

@Composable
private fun CopyAction(mail: Mail) {
    val clipboard = LocalClipboardManager.current
    TextAction(tr("dt_sick_copy"), { clipboard.setText(AnnotatedString("${mail.to}\n${mail.subject}\n\n${mail.body}")) }, icon = Icons.Filled.ContentCopy)
}

@Composable
private fun MailPreview(mail: Mail, modifier: Modifier) {
    WtCard(modifier) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("sick_preview", mail.to.ifBlank { "?" }), color = wt.ink2, fontSize = 13.sp)
            Text(mail.subject, color = wt.ink, fontWeight = FontWeight.Medium)
            SelectionContainer {
                Text(mail.body, color = wt.ink, fontSize = 13.sp, lineHeight = 19.sp, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

private val birthFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")

@Composable
private fun Details(app: DesktopApp) {
    val settings by app.settings.state.collectAsState()
    val p = settings.sickProfile
    WtCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                CommitField(p.name, tr("sick_name"), Modifier.weight(1f)) { v -> app.updateSettings { it.copy(sickProfile = it.sickProfile.copy(name = v.trim())) } }
                CommitField(p.secretaryEmail, tr("sick_secretary"), Modifier.weight(1f)) { v ->
                    app.updateSettings { it.copy(sickProfile = it.sickProfile.copy(secretaryEmail = v.trim())) }
                }
                Choice(listOf("de", "en"), p.language, { tr("sick_lang_$it") }, { l -> app.updateSettings { it.copy(sickProfile = it.sickProfile.copy(language = l)) } })
            }
            if (!app.secrets.available) {
                Text(tr("dt_sick_no_keyring"), color = wt.neg, fontSize = 13.sp)
            } else {
                var birth by remember { mutableStateOf<String?>(null) }
                var insurance by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(Unit) {
                    withContext(Dispatchers.IO) {
                        birth = app.secrets.get(SecretStore.BIRTH_DATE)?.let { runCatching { birthFmt.format(LocalDate.parse(it)) }.getOrNull() }.orEmpty()
                        insurance = app.secrets.get(SecretStore.INSURANCE).orEmpty()
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    birth?.let { b ->
                        CommitField(b, tr("sick_birth") + " (dd.mm.yyyy)", Modifier.weight(1f), valid = { it.isBlank() || parseDate(it) != null }) { v ->
                            app.saveSecret(SecretStore.BIRTH_DATE, if (v.isBlank()) null else parseDate(v).toString())
                        }
                    }
                    insurance?.let { i ->
                        CommitField(i, tr("sick_insurance"), Modifier.weight(1f)) { v -> app.saveSecret(SecretStore.INSURANCE, v.trim().ifEmpty { null }) }
                    }
                }
            }
        }
    }
}

/** A text field that hands its text on when it loses focus (or Enter), if [valid]. */
@Composable
private fun CommitField(value: String, label: String, modifier: Modifier, valid: (String) -> Boolean = { true }, onCommit: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    var focused by remember { mutableStateOf(false) }
    OutlinedTextField(
        text, { text = it }, label = { Text(label) }, singleLine = true, isError = !valid(text),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { if (valid(text) && text != value) onCommit(text) }),
        modifier = modifier.onFocusChanged {
            if (focused && !it.isFocused && valid(text) && text != value) onCommit(text)
            focused = it.isFocused
        },
    )
}

/** After a sick leave: offers the "back at work" mail (shown by the window, from any view). */
@Composable
fun BackAtWorkDialog(app: DesktopApp) {
    val day by app.backAtWork.collectAsState()
    val d = day ?: return
    Sheet({ app.backAtWork.value = null }) {
        SheetTitle(tr("sick_back_title"))
        Text(tr("sick_back_text"), color = wt.ink)
        MailPreview(app.backAtWorkMail(d), Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(tr("sick_not_now"), { app.backAtWork.value = null }, wt.card2, wt.ink, Modifier.weight(1f), height = 44.dp)
            PillButton(tr("sick_open_mail"), { app.openBackAtWorkMail(d) }, wt.accent, wt.onAccent, Modifier.weight(1f), height = 44.dp)
        }
    }
}

/** On Today: the running sick leave, or a link to report one. */
@Composable
fun SickRow(app: DesktopApp, nav: com.kevinrempel.worktime.desktop.ui.Navigator) {
    val settings by app.settings.state.collectAsState()
    val leave = settings.sickLeave
    if (leave != null) LeaveBanner(app, leave)
    else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        TextAction(tr("sick_report"), { nav.pane = com.kevinrempel.worktime.desktop.ui.Pane.SICK }, color = wt.ink2, icon = Icons.Filled.Sick)
    }
}
