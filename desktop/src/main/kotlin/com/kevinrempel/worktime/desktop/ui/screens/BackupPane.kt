package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.BackupData
import com.kevinrempel.worktime.data.BackupFolder
import com.kevinrempel.worktime.data.TimeCalc
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.trn
import com.kevinrempel.worktime.desktop.ui.Hint
import com.kevinrempel.worktime.desktop.ui.PaneScaffold
import com.kevinrempel.worktime.desktop.ui.SectionLabel
import com.kevinrempel.worktime.desktop.ui.Sheet
import com.kevinrempel.worktime.desktop.ui.SheetTitle
import com.kevinrempel.worktime.desktop.ui.TextAction
import com.kevinrempel.worktime.desktop.ui.WtCard
import com.kevinrempel.worktime.desktop.ui.chooseFolder
import com.kevinrempel.worktime.desktop.ui.chooseOpenFile
import com.kevinrempel.worktime.desktop.ui.chooseSaveFile
import com.kevinrempel.worktime.desktop.ui.dateFmt
import com.kevinrempel.worktime.fmtTime
import com.kevinrempel.worktime.sync.ConflictNote
import com.kevinrempel.worktime.ui.wt
import java.time.Instant
import java.time.ZoneId

/**
 * Backup: automatic into a folder (typically the one the Nextcloud or Seafile client keeps in step),
 * two-way sync with the phone through that folder, a single file saved anywhere, and restoring
 * from a file.
 */
@Composable
fun BackupPane(app: DesktopApp) {
    val status by app.backup.status.collectAsState()
    val sync by app.sync.status.collectAsState()
    var confirmOff by remember { mutableStateOf(false) }
    var showConflicts by remember { mutableStateOf(false) }
    val syncOn = sync.enabled && status.enabled

    PaneScaffold(tr("bk_title")) {
        WtCard {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(Icons.Filled.Backup, if (status.enabled) wt.lav else wt.card2, if (status.enabled) wt.onLav else wt.ink2)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("bk_auto"), color = wt.ink)
                    Text(
                        status.folder?.path ?: tr("dt_bk_auto_off"),
                        color = if (status.enabled) wt.accentInk else wt.ink2, fontSize = 12.sp, lineHeight = 16.sp,
                    )
                }
                TextAction(tr(if (status.enabled) "dt_bk_change_folder" else "dt_bk_choose_folder"), {
                    chooseFolder(tr("bk_auto"), status.folder)?.let(app::setBackupFolder)
                })
            }
            if (status.enabled) {
                Row(Modifier.padding(start = 64.dp, end = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    val line = when {
                        status.running -> tr("bk_running")
                        status.error != null -> tr("bk_failed_at", whenText(status.errorAt), status.error!!)
                        status.lastSuccess > 0 -> tr("bk_last", whenText(status.lastSuccess)) + (status.lastFile?.let { " · $it" } ?: "")
                        else -> tr("bk_none_yet")
                    }
                    Text(
                        line, color = if (status.error != null && !status.running) wt.neg else wt.ink2, fontSize = 12.sp, lineHeight = 16.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextAction(tr("bk_now"), app::backupNow, enabled = !status.running)
                    TextAction(tr("bk_off"), { confirmOff = true }, color = wt.ink2)
                }
            }
            HorizontalDivider(color = wt.line)
            // Two-way sync with the phone, through the same folder.
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(Icons.Filled.Sync, if (syncOn) wt.lav else wt.card2, if (syncOn) wt.onLav else wt.ink2)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("sy_title"), color = wt.ink)
                    Text(tr(if (status.enabled) "dt_sy_sub" else "sy_needs_folder"), color = wt.ink2, fontSize = 12.sp, lineHeight = 16.sp)
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = syncOn, onCheckedChange = app::setSyncEnabled, enabled = status.enabled,
                    colors = SwitchDefaults.colors(checkedTrackColor = wt.accentInk, checkedThumbColor = wt.card),
                )
            }
            if (syncOn) {
                Row(Modifier.padding(start = 64.dp, end = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    val devices = sync.devices.joinToString(", ").ifEmpty { tr("sy_no_devices") }
                    val line = when {
                        sync.running -> tr("sy_running")
                        sync.error != null -> tr("sy_failed", sync.error!!)
                        sync.lastSync > 0 -> tr("sy_last", whenText(sync.lastSync), devices)
                        else -> tr("sy_none_yet")
                    }
                    Text(
                        line, color = if (sync.error != null && !sync.running) wt.neg else wt.ink2, fontSize = 12.sp, lineHeight = 16.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextAction(tr("sy_now"), app::syncNow, enabled = !sync.running)
                }
            }
            if (sync.conflicts.isNotEmpty()) {
                // Changes that sync replaced because the same thing was changed on another device too.
                Row(
                    Modifier.fillMaxWidth().clickable { showConflicts = true; app.markConflictsSeen() }
                        .padding(start = 64.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (sync.conflicts.any { !it.seen }) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(wt.neg))
                        Spacer(Modifier.width(8.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(trn("sy_conflicts", sync.conflicts.size, sync.conflicts.size), color = wt.ink)
                        Text(tr("dt_sy_conflicts_sub"), color = wt.ink2, fontSize = 12.sp)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = wt.ink2)
                }
            }
            HorizontalDivider(color = wt.line)
            FileRow(Icons.Filled.SaveAlt, tr("bk_save"), tr("dt_bk_save_sub")) {
                chooseSaveFile(tr("bk_save"), BackupFolder.fileName(System.currentTimeMillis()))?.let(app::saveBackup)
            }
            HorizontalDivider(color = wt.line)
            FileRow(Icons.Filled.Restore, tr("bk_restore"), tr("dt_bk_restore_sub")) {
                chooseOpenFile(tr("bk_restore"), "json")?.let(app::loadBackup)
            }
        }
        Hint(tr("dt_bk_hint", BackupFolder.KEEP))
    }

    if (confirmOff) {
        Sheet({ confirmOff = false }) {
            SheetTitle(tr("bk_off_title"))
            Text(tr("bk_off_text"), color = wt.ink2)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextAction(tr("cancel"), { confirmOff = false }, color = wt.ink2)
                TextAction(tr("bk_off"), { app.turnOffBackup(); confirmOff = false }, color = wt.neg)
            }
        }
    }

    if (showConflicts) ConflictsDialog(app, sync.conflicts) { showConflicts = false }

    val pending by app.pendingRestore.collectAsState()
    pending?.let { RestoreDialog(app, it, syncOn) }
}

/** The confirmation before a restore: what the backup holds, and what gets replaced. */
@Composable
private fun RestoreDialog(app: DesktopApp, d: BackupData, syncOn: Boolean) {
    val created = Instant.ofEpochMilli(d.createdAt).atZone(ZoneId.systemDefault())
    val days = d.sessions.map { TimeCalc.dateOf(it.startTime) }.distinct().size
    Sheet(app::cancelRestore) {
        SheetTitle(tr("bk_restore_title"))
        Text(
            tr("bk_restore_from", dateFmt("fmt_day_month_year").format(created.toLocalDate()), fmtTime(d.createdAt)) + "\n" +
                trn("bk_restore_counts", d.sessions.size, d.sessions.size, days),
            color = wt.ink,
        )
        Text(tr("dt_bk_restore_warning"), color = wt.neg, fontSize = 13.sp)
        if (syncOn) Text(tr("sy_restore_warning"), color = wt.neg, fontSize = 13.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextAction(tr("cancel"), app::cancelRestore, color = wt.ink2)
            TextAction(tr("bk_restore_confirm"), { app.confirmRestore() }, color = wt.neg)
        }
    }
}

/** The changes sync replaced, newest first, each with "take back" and "dismiss". */
@Composable
private fun ConflictsDialog(app: DesktopApp, notes: List<ConflictNote>, onClose: () -> Unit) {
    val snapshot by app.snapshot.collectAsState()
    LaunchedEffect(notes.isEmpty()) { if (notes.isEmpty()) onClose() }
    Sheet(onClose) {
        SheetTitle(tr("sy_conflicts_title"))
        Text(tr("sy_conflicts_intro"), color = wt.ink2, fontSize = 13.sp, lineHeight = 18.sp)
        Column(
            Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            notes.sortedByDescending { it.detectedAt }.forEach { n ->
                HorizontalDivider(color = wt.line)
                Column {
                    Text(conflictTitle(n), color = wt.ink, fontWeight = FontWeight.SemiBold)
                    val kept = runCatching { n.keptRecord }.getOrNull()
                    val lost = runCatching { n.lostRecord }.getOrNull()
                    Text(
                        tr("sy_kept", conflictSummary(kept, snapshot)) + "\n" + conflictWho(n.keptBy, n.keptTime),
                        color = wt.ink2, fontSize = 13.sp, lineHeight = 18.sp,
                    )
                    Text(
                        tr("sy_lost", conflictSummary(lost, snapshot)) + "\n" + conflictWho(n.lostBy, n.lostTime),
                        color = wt.neg, fontSize = 13.sp, lineHeight = 18.sp,
                    )
                    Row {
                        TextAction(tr("sy_take_back"), { app.takeBackConflict(n) })
                        TextAction(tr("sy_dismiss"), { app.dismissConflict(n) }, color = wt.ink2)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextAction(tr("sy_dismiss_all"), { app.dismissAllConflicts(); onClose() }, color = wt.ink2)
            TextAction(tr("done"), onClose)
        }
    }
}

@Composable
private fun FileRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundIcon(icon, wt.card2, wt.ink2)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = wt.ink)
            Text(sub, color = wt.ink2, fontSize = 12.sp)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = wt.ink2)
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, bg: Color, fg: Color) {
    Box(Modifier.size(36.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
    }
}
