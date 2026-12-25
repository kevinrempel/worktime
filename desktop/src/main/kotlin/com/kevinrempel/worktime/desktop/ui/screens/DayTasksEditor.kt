package com.kevinrempel.worktime.desktop.ui.screens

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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.ui.Sheet
import com.kevinrempel.worktime.desktop.ui.SheetActions
import com.kevinrempel.worktime.desktop.ui.SheetTitle
import com.kevinrempel.worktime.desktop.ui.TextAction
import com.kevinrempel.worktime.desktop.ui.label
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.parseDuration
import com.kevinrempel.worktime.ui.iconVector
import com.kevinrempel.worktime.ui.onTint
import com.kevinrempel.worktime.ui.solid
import com.kevinrempel.worktime.ui.tint
import com.kevinrempel.worktime.ui.wt
import kotlinx.coroutines.delay
import java.time.LocalDate

/** One point while it is being edited. [key] keeps the row's identity while the list changes. */
private data class TaskDraft(val key: Long, val text: String, val minutes: Int?, val activityId: Long)

private var nextDraftKey = -1L

private fun List<DayTask>.toDrafts() = map { TaskDraft(it.id, it.text, it.minutes, it.activityId) }

/** What is stored for a day, without ids and positions, to see whether anything changed. */
private fun List<DayTask>.storedContent() = map { Triple(it.text.trim(), it.minutes, it.activityId) }
private fun List<TaskDraft>.content() = filter { it.text.isNotBlank() }.map { Triple(it.text.trim(), it.minutes, it.activityId) }

/**
 * "What I did": one point per row, each with an optional time and a kind of work (activity), the
 * phone's TasksEditor for the mouse. Enter starts the next point, the arrows move a point. Saves
 * itself shortly after a change. Below the list it shows how much of the day's worked time is given to points.
 */
@Composable
fun DayTasksEditor(date: LocalDate, s: Snapshot, now: Long, onSave: (List<DayTask>) -> Unit, modifier: Modifier = Modifier) {
    val stored = s.tasksOn(date)
    var rows by remember(date) { mutableStateOf(stored.toDrafts()) }
    var focusedKey by remember { mutableStateOf<Long?>(null) }
    var focusKey by remember { mutableStateOf<Long?>(null) } // row that should get the cursor
    var timeFor by remember { mutableStateOf<TaskDraft?>(null) }
    val save by rememberUpdatedState(onSave)

    // Take over changes from elsewhere (phone sync, restore) while not typing here.
    LaunchedEffect(stored) { if (focusedKey == null) rows = stored.toDrafts() }
    val latestRows by rememberUpdatedState(rows)
    val latestStored by rememberUpdatedState(stored)
    fun saveIfChanged() {
        val r = latestRows
        if (r.content() != latestStored.storedContent()) {
            save(r.filter { it.text.isNotBlank() }.map { DayTask(date = date.toString(), position = 0, text = it.text, minutes = it.minutes, activityId = it.activityId) })
        }
    }
    LaunchedEffect(rows) {
        delay(600)
        saveIfChanged()
    }
    // Closing the panel or changing the day within the delay must not lose the last change.
    DisposableEffect(date) { onDispose { saveIfChanged() } }

    val activities = s.activeActivities
    fun newRow(activityId: Long) = TaskDraft(nextDraftKey--, "", null, activityId)
    fun update(key: Long, f: (TaskDraft) -> TaskDraft) { rows = rows.map { if (it.key == key) f(it) else it } }
    fun move(i: Int, by: Int) {
        rows = rows.toMutableList().also { val r = it.removeAt(i); it.add(i + by, r) }
    }

    val worked = s.workedOn(date, now)
    val assigned = rows.sumOf { (it.minutes ?: 0) * 60_000L }
    val open = (worked - assigned).coerceAtLeast(0)

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        rows.forEachIndexed { i, r ->
            key(r.key) {
                val fr = remember { FocusRequester() }
                LaunchedEffect(focusKey) { if (focusKey == r.key) { fr.requestFocus(); focusKey = null } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ActivityPicker(s.activity(r.activityId), activities) { a -> update(r.key) { it.copy(activityId = a.id) } }
                    Spacer(Modifier.width(8.dp))
                    BasicTextField(
                        value = r.text,
                        onValueChange = { t -> update(r.key) { it.copy(text = t.replace('\n', ' ')) } },
                        singleLine = true,
                        textStyle = TextStyle(color = wt.ink, fontSize = 14.5.sp, lineHeight = 22.sp),
                        cursorBrush = SolidColor(wt.accentInk),
                        modifier = Modifier.weight(1f).padding(vertical = 6.dp).focusRequester(fr)
                            .onFocusChanged { if (it.isFocused) focusedKey = r.key else if (focusedKey == r.key) focusedKey = null }
                            .onPreviewKeyEvent { e ->
                                if (e.key == Key.Enter && e.type == KeyEventType.KeyDown) {
                                    val n = newRow(r.activityId)
                                    rows = rows.toMutableList().also { it.add(i + 1, n) }
                                    focusKey = n.key
                                    true
                                } else false
                            },
                        decorationBox = { inner ->
                            Box {
                                if (r.text.isEmpty()) Text(tr("notes_add_point"), color = wt.ink2, fontSize = 14.5.sp)
                                inner()
                            }
                        },
                    )
                    Text(
                        r.minutes?.let { fmtDur(it * 60_000L) } ?: tr("task_time_add"),
                        color = if (r.minutes != null) wt.ink else wt.accentInk, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(wt.card2).clickable { timeFor = r }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                    IconButton({ move(i, -1) }, enabled = i > 0, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Filled.KeyboardArrowUp, tr("dt_move_up"), tint = if (i > 0) wt.ink2 else wt.line, modifier = Modifier.size(18.dp))
                    }
                    IconButton({ move(i, 1) }, enabled = i < rows.lastIndex, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Filled.KeyboardArrowDown, tr("dt_move_down"), tint = if (i < rows.lastIndex) wt.ink2 else wt.line, modifier = Modifier.size(18.dp))
                    }
                    IconButton({ rows = rows.filter { it.key != r.key } }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Filled.Close, tr("task_remove"), tint = wt.ink2, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        TextAction(tr("notes_add_point"), {
            val n = newRow(rows.lastOrNull()?.activityId ?: Activity.WORK)
            rows = rows + n
            focusKey = n.key
        }, icon = Icons.Filled.Add)
        if (worked > 0 || assigned > 0) Text(
            tr("task_assigned", fmtDur(assigned), fmtDur(worked)) + if (open >= 60_000) " · " + tr("task_open", fmtDur(open)) else "",
            color = if (open >= 60_000) wt.ink2 else wt.pos, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp),
        )
    }

    timeFor?.let { r ->
        val openForRow = (worked - assigned + (r.minutes ?: 0) * 60_000L).coerceAtLeast(0)
        TaskTimeDialog(
            initial = r.minutes,
            rest = (openForRow / 60_000).toInt().takeIf { it > 0 },
            onDone = { m -> update(r.key) { it.copy(minutes = m) }; timeFor = null },
            onDismiss = { timeFor = null },
        )
    }
}

/** Coloured dot with the activity's icon; click to choose another activity. */
@Composable
private fun ActivityPicker(current: Activity, activities: List<Activity>, onPick: (Activity) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier.size(28.dp).clip(CircleShape).background(current.tint()).clickable { open = true },
            contentAlignment = Alignment.Center,
        ) { Icon(current.iconVector, current.label, tint = current.onTint(), modifier = Modifier.size(15.dp)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            activities.forEach { a ->
                DropdownMenuItem(
                    text = { Text(a.label) },
                    leadingIcon = { Icon(a.iconVector, null, tint = a.solid()) },
                    onClick = { open = false; onPick(a) },
                )
            }
        }
    }
}

/** Time for one point: typed as 1:30 or 1.5, the open rest of the day, or none. */
@Composable
private fun TaskTimeDialog(initial: Int?, rest: Int?, onDone: (Int?) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial?.let { fmtDur(it * 60_000L) } ?: "") }
    val parsed = parseDuration(text)?.takeIf { it in 0..24 * 60 }
    val valid = parsed != null || text.isBlank()
    Sheet(onDismiss) {
        SheetTitle(tr("task_time_title"))
        OutlinedTextField(
            value = text, onValueChange = { text = it }, singleLine = true,
            isError = !valid, placeholder = { Text("1:30") },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().onPreviewKeyEvent { e ->
                if (e.key == Key.Enter && e.type == KeyEventType.KeyDown && valid) { onDone(parsed); true } else false
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (rest != null) TextAction(tr("task_time_rest", fmtDur(rest * 60_000L)), { onDone(rest) })
            if (initial != null) TextAction(tr("task_time_none"), { onDone(null) }, color = wt.ink2)
        }
        SheetActions(tr("done"), { onDone(parsed) }, onDismiss, confirmEnabled = valid)
    }
}
