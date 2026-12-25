package com.kevinrempel.worktime.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.backup.AutoBackup
import com.kevinrempel.worktime.backup.BackupFiles
import com.kevinrempel.worktime.data.HoursChange
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtTime
import com.kevinrempel.worktime.sync.ConflictNote
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.TextStyle

private const val BASE = "base"

/**
 * Target hours per weekday. When the hours changed at some point ("from 1 March: 8 h Mon–Thu"),
 * each period gets its own hours, so earlier days keep their target and overtime.
 * The first period's hours are the ones in the settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkingHoursSection(vm: MainViewModel, s: Snapshot, today: LocalDate) {
    val ctx = LocalContext.current
    val dateFmt = rememberFmt(R.string.fmt_day_month_year)
    val changes = s.hourChanges
    val current = changes.lastOrNull { !it.from.isAfter(today) }?.validFrom ?: BASE
    var selectedKey by remember { mutableStateOf<String?>(null) }
    val sel = selectedKey?.takeIf { k -> k == BASE || changes.any { it.validFrom == k } } ?: current
    val selChange = changes.firstOrNull { it.validFrom == sel }
    val targets = selChange?.dailyTargetMinutes ?: s.settings.dailyTargetMinutes
    var pickDate by remember { mutableStateOf(false) }
    var editVacation by remember { mutableStateOf(false) }
    val vacation = if (selChange == null) s.settings.vacationDaysPerYear else s.vacationDaysOn(selChange.from)

    fun setTarget(i: Int, m: Int) {
        val v = m.coerceIn(0, 24 * 60)
        if (selChange == null) vm.updateSettings { st -> st.copy(dailyTargetMinutes = st.dailyTargetMinutes.toMutableList().also { it[i] = v }) }
        else vm.saveHoursChange(selChange.copy(targets = HoursChange.joinTargets(targets.toMutableList().also { it[i] = v })))
    }

    SectionLabel(stringResource(R.string.set_targets))
    WtCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (changes.isNotEmpty()) {
                // One chip per period: "Until 28 Feb 2027", "From 1 Mar 2027", ...
                val keys = listOf(BASE) + changes.map { it.validFrom }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    keys.forEach { k ->
                        val selected = k == sel
                        val label = if (k == BASE) stringResource(R.string.hours_until, dateFmt.format(changes.first().from.minusDays(1)))
                        else stringResource(R.string.hours_from, dateFmt.format(LocalDate.parse(k)))
                        Text(
                            label + if (k == current) " ·" + stringResource(R.string.hours_now) else "",
                            color = if (selected) wt.onAccent else wt.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (selected) wt.accent else wt.card2)
                                .clickable { selectedKey = k }.padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }
            key(sel) {
                DayOfWeek.entries.forEachIndexed { i, day ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(day.getDisplayName(TextStyle.FULL, ctx.locale), color = wt.ink, modifier = Modifier.weight(1f))
                        DurationField(targets[i], onChange = { m -> setTarget(i, m) })
                    }
                }
            }
            HorizontalDivider(color = wt.line)
            Row {
                Text(stringResource(R.string.set_per_week), fontWeight = FontWeight.Medium, color = wt.ink, modifier = Modifier.weight(1f))
                Text("${fmtDur(targets.sum() * 60_000L)} h", fontWeight = FontWeight.Medium, color = wt.ink)
            }
            HorizontalDivider(color = wt.line)
            Row(Modifier.fillMaxWidth().clickable { editVacation = true }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.set_vacation_days), color = wt.ink)
                    if (selChange != null && selChange.vacationDays == null) {
                        Text(stringResource(R.string.hours_vacation_as_before), color = wt.ink2, fontSize = 12.sp)
                    }
                }
                Text(pluralStringResource(R.plurals.n_days, vacation, vacation), color = wt.accentInk, fontWeight = FontWeight.Medium)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextAction(stringResource(R.string.hours_add), { pickDate = true }, icon = Icons.Filled.Add, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.weight(1f))
                if (selChange != null) TextAction(stringResource(R.string.hours_remove), {
                    vm.deleteHoursChange(selChange)
                    selectedKey = null
                }, color = wt.ink2)
            }
        }
    }
    Hint(stringResource(R.string.set_targets_hint))

    if (editVacation) {
        DaysStepperDialog(
            stringResource(R.string.set_vacation_days), vacation, 0..100,
            onDone = { n -> vm.setVacationDays(selChange, n); editVacation = false },
            onDismiss = { editVacation = false },
        )
    }

    if (pickDate) {
        val initial = (if (today.dayOfMonth == 1) today else today.withDayOfMonth(1).plusMonths(1))
        val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextAction("OK", {
                    state.selectedDateMillis?.let { ms ->
                        val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        if (!d.isAfter(s.settings.trackingStart)) {
                            vm.message(ctx.getString(R.string.hours_too_early, dateFmt.format(s.settings.trackingStart)))
                        } else {
                            // Start with the hours that applied until then; the user edits them right after.
                            vm.saveHoursChange(HoursChange(validFrom = d.toString(), targets = HoursChange.joinTargets(s.dailyTargetsOn(d))))
                            selectedKey = d.toString()
                        }
                    }
                    pickDate = false
                })
            },
            dismissButton = { TextAction(stringResource(R.string.cancel), { pickDate = false }, color = wt.ink2) },
        ) {
            Text(
                stringResource(R.string.hours_pick_title), fontWeight = FontWeight.Medium, color = wt.ink,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp),
            )
            DatePicker(state = state, title = null)
        }
    }
}

/** Places and activities: the two lists you set up once. */
@Composable
fun ActivitiesRow(s: Snapshot, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    WtCard(onClick = onOpen) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s.activeActivities.joinToString(", ") { ctx.activityName(it) }, color = wt.ink, maxLines = 2)
                Text(stringResource(R.string.set_activities_sub), color = wt.ink2, fontSize = 12.sp)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = wt.ink2)
        }
    }
}

/**
 * Backup: automatic into a folder (e.g. Seafile or Nextcloud through their apps), a single file
 * saved anywhere, and restoring from a file.
 */
@Composable
fun BackupSection(vm: MainViewModel) {
    val ctx = LocalContext.current
    val status by vm.autoBackup.collectAsState()
    val sync by vm.sync.collectAsState()
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.setAutoBackupFolder(uri)
    }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.exportBackup(uri)
    }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.loadBackup(uri)
    }
    var confirmOff by remember { mutableStateOf(false) }
    var showConflicts by remember { mutableStateOf(false) }

    SectionLabel(stringResource(R.string.bk_title))
    WtCard {
        Row(
            Modifier.fillMaxWidth().clickable { pickFolder.launch(status.folder) }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIcon(Icons.Filled.Backup, if (status.enabled) wt.lav else wt.card2, if (status.enabled) wt.onLav else wt.ink2)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.bk_auto), color = wt.ink)
                Text(status.folderName ?: stringResource(R.string.bk_auto_off), color = if (status.enabled) wt.accentInk else wt.ink2, fontSize = 12.sp)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = wt.ink2)
        }
        if (status.enabled) {
            Column(Modifier.padding(start = 64.dp, end = 8.dp, bottom = 4.dp)) {
                val line = when {
                    status.running -> stringResource(R.string.bk_running)
                    status.error != null -> stringResource(R.string.bk_failed_at, whenText(ctx, status.errorAt), status.error!!)
                    status.lastSuccess > 0 -> stringResource(R.string.bk_last, whenText(ctx, status.lastSuccess))
                    else -> stringResource(R.string.bk_none_yet)
                }
                Text(line, color = if (status.error != null && !status.running) wt.neg else wt.ink2, fontSize = 12.sp, lineHeight = 16.sp)
                Row {
                    TextAction(stringResource(R.string.bk_now), { vm.autoBackupNow() }, enabled = !status.running)
                    TextAction(stringResource(R.string.bk_off), { confirmOff = true }, color = wt.ink2)
                }
            }
        }
        HorizontalDivider(color = wt.line)
        // Two-way sync with the desktop app, through the same folder.
        Row(
            Modifier.fillMaxWidth().clickable(enabled = status.enabled) { vm.setSyncEnabled(!sync.enabled) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val on = sync.enabled && status.enabled
            RoundIcon(Icons.Filled.Sync, if (on) wt.lav else wt.card2, if (on) wt.onLav else wt.ink2)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.sy_title), color = wt.ink)
                Text(
                    stringResource(if (status.enabled) R.string.sy_sub else R.string.sy_needs_folder),
                    color = wt.ink2, fontSize = 12.sp, lineHeight = 16.sp,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = on,
                onCheckedChange = { vm.setSyncEnabled(it) },
                enabled = status.enabled,
                colors = SwitchDefaults.colors(checkedTrackColor = wt.accentInk, checkedThumbColor = wt.card),
            )
        }
        if (sync.enabled && status.enabled) {
            Column(Modifier.padding(start = 64.dp, end = 8.dp, bottom = 4.dp)) {
                val devices = sync.devices.joinToString(", ").ifEmpty { stringResource(R.string.sy_no_devices) }
                val line = when {
                    sync.running -> stringResource(R.string.sy_running)
                    sync.error != null -> stringResource(R.string.sy_failed, sync.error!!)
                    sync.lastSync > 0 -> stringResource(R.string.sy_last, whenText(ctx, sync.lastSync), devices)
                    else -> stringResource(R.string.sy_none_yet)
                }
                Text(line, color = if (sync.error != null && !sync.running) wt.neg else wt.ink2, fontSize = 12.sp, lineHeight = 16.sp)
                TextAction(stringResource(R.string.sy_now), { vm.syncNow() }, enabled = !sync.running)
            }
        }
        if (sync.conflicts.isNotEmpty()) {
            // Changes that sync replaced because the same thing was changed on another device too.
            Row(
                Modifier.fillMaxWidth().clickable { showConflicts = true; vm.markConflictsSeen() }
                    .padding(start = 64.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (sync.conflicts.any { !it.seen }) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(wt.neg))
                    Spacer(Modifier.width(8.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(pluralStringResource(R.plurals.sy_conflicts, sync.conflicts.size, sync.conflicts.size), color = wt.ink)
                    Text(stringResource(R.string.sy_conflicts_sub), color = wt.ink2, fontSize = 12.sp)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = wt.ink2)
            }
        }
        HorizontalDivider(color = wt.line)
        Row(
            Modifier.fillMaxWidth().clickable { saveFile.launch(BackupFiles.fileName(System.currentTimeMillis())) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIcon(Icons.Filled.SaveAlt, wt.card2, wt.ink2)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.bk_save), color = wt.ink)
                Text(stringResource(R.string.bk_save_sub), color = wt.ink2, fontSize = 12.sp)
            }
        }
        HorizontalDivider(color = wt.line)
        Row(
            Modifier.fillMaxWidth().clickable { openFile.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIcon(Icons.Filled.Restore, wt.card2, wt.ink2)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.bk_restore), color = wt.ink)
                Text(stringResource(R.string.bk_restore_sub), color = wt.ink2, fontSize = 12.sp)
            }
        }
    }
    Hint(stringResource(R.string.bk_hint, AutoBackup.KEEP))

    if (confirmOff) {
        AlertDialog(
            onDismissRequest = { confirmOff = false },
            containerColor = wt.card,
            title = { Text(stringResource(R.string.bk_off_title), fontWeight = FontWeight.SemiBold, fontSize = 20.sp) },
            text = { Text(stringResource(R.string.bk_off_text), color = wt.ink2) },
            confirmButton = { TextAction(stringResource(R.string.bk_off), { vm.turnOffAutoBackup(); confirmOff = false }, color = wt.neg) },
            dismissButton = { TextAction(stringResource(R.string.cancel), { confirmOff = false }, color = wt.ink2) },
        )
    }

    if (showConflicts) ConflictsDialog(vm, sync.conflicts) { showConflicts = false }

    vm.pendingRestore?.let { d ->
        val fmt = rememberFmt(R.string.fmt_day_month_year)
        val created = Instant.ofEpochMilli(d.createdAt).atZone(java.time.ZoneId.systemDefault())
        val days = d.sessions.map { com.kevinrempel.worktime.data.TimeCalc.dateOf(it.startTime) }.distinct().size
        AlertDialog(
            onDismissRequest = { vm.cancelRestore() },
            containerColor = wt.card,
            title = { Text(stringResource(R.string.bk_restore_title), fontWeight = FontWeight.SemiBold, fontSize = 20.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.bk_restore_from, fmt.format(created.toLocalDate()), fmtTime(d.createdAt)) + "\n" +
                            pluralStringResource(R.plurals.bk_restore_counts, d.sessions.size, d.sessions.size, days),
                        color = wt.ink,
                    )
                    Text(stringResource(R.string.bk_restore_warning), color = wt.neg, fontSize = 13.sp)
                    if (sync.enabled && status.enabled) Text(stringResource(R.string.sy_restore_warning), color = wt.neg, fontSize = 13.sp)
                }
            },
            confirmButton = { TextAction(stringResource(R.string.bk_restore_confirm), { vm.confirmRestore() }, color = wt.neg) },
            dismissButton = { TextAction(stringResource(R.string.cancel), { vm.cancelRestore() }, color = wt.ink2) },
        )
    }
}

/** The changes sync replaced, newest first, each with "take back" and "dismiss". */
@Composable
private fun ConflictsDialog(vm: MainViewModel, notes: List<ConflictNote>, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val snapshot by vm.snapshot.collectAsState()
    LaunchedEffect(notes.isEmpty()) { if (notes.isEmpty()) onClose() }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = wt.card,
        title = { Text(stringResource(R.string.sy_conflicts_title), fontWeight = FontWeight.SemiBold, fontSize = 20.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.sy_conflicts_intro), color = wt.ink2, fontSize = 13.sp, lineHeight = 18.sp)
                notes.sortedByDescending { it.detectedAt }.forEach { n ->
                    HorizontalDivider(color = wt.line)
                    Column {
                        Text(ctx.conflictTitle(n), color = wt.ink, fontWeight = FontWeight.SemiBold)
                        val kept = runCatching { n.keptRecord }.getOrNull()
                        val lost = runCatching { n.lostRecord }.getOrNull()
                        Text(
                            stringResource(R.string.sy_kept, ctx.conflictSummary(kept, snapshot)) + "\n" + ctx.conflictWho(n.keptBy, n.keptTime),
                            color = wt.ink2, fontSize = 13.sp, lineHeight = 18.sp,
                        )
                        Text(
                            stringResource(R.string.sy_lost, ctx.conflictSummary(lost, snapshot)) + "\n" + ctx.conflictWho(n.lostBy, n.lostTime),
                            color = wt.neg, fontSize = 13.sp, lineHeight = 18.sp,
                        )
                        Row {
                            TextAction(stringResource(R.string.sy_take_back), { vm.takeBackConflict(n) })
                            TextAction(stringResource(R.string.sy_dismiss), { vm.dismissConflict(n) }, color = wt.ink2)
                        }
                    }
                }
            }
        },
        confirmButton = { TextAction(stringResource(R.string.done), onClose) },
        dismissButton = { TextAction(stringResource(R.string.sy_dismiss_all), { vm.dismissAllConflicts(); onClose() }, color = wt.ink2) },
    )
}

@Composable
private fun RoundIcon(icon: ImageVector, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color) {
    Box(Modifier.size(36.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
    }
}

/** "today 17:30", "yesterday 09:12" or "19 Dec 2026 17:30". */
private fun whenText(ctx: android.content.Context, millis: Long): String {
    val d = com.kevinrempel.worktime.data.TimeCalc.dateOf(millis)
    val today = LocalDate.now()
    val day = when (d) {
        today -> ctx.getString(R.string.today_lower)
        today.minusDays(1) -> ctx.getString(R.string.yesterday_lower)
        else -> ctx.dateFmt(R.string.fmt_day_month_year).format(d)
    }
    return "$day ${fmtTime(millis)}"
}

/** Vacation days per year of a period of hours: [change] null = the setting (before the first change). */
fun MainViewModel.setVacationDays(change: HoursChange?, days: Int) {
    if (change == null) updateSettings { it.copy(vacationDaysPerYear = days) }
    else saveHoursChange(change.copy(vacationDays = days))
}

/** A number of days with − and + in [range]. */
@Composable
fun DaysStepperDialog(title: String, initial: Int, range: IntRange, onDone: (Int) -> Unit, onDismiss: () -> Unit) {
    var n by remember { mutableIntStateOf(initial.coerceIn(range)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = wt.card,
        title = { Text(title, fontWeight = FontWeight.SemiBold, fontSize = 20.sp) },
        text = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (n > range.first) n-- }) { Icon(Icons.Filled.Remove, "−", tint = wt.ink) }
                Text("$n", fontSize = 28.sp, fontWeight = FontWeight.Medium, color = wt.ink, textAlign = TextAlign.Center, modifier = Modifier.width(72.dp))
                IconButton(onClick = { if (n < range.last) n++ }) { Icon(Icons.Filled.Add, "+", tint = wt.ink) }
            }
        },
        confirmButton = { TextAction(stringResource(R.string.done), { onDone(n) }) },
        dismissButton = { TextAction(stringResource(R.string.cancel), onDismiss, color = wt.ink2) },
    )
}
