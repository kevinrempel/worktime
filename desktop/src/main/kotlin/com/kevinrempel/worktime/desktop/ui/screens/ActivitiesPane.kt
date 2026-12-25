package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.ui.Hint
import com.kevinrempel.worktime.desktop.ui.PaneScaffold
import com.kevinrempel.worktime.desktop.ui.PillButton
import com.kevinrempel.worktime.desktop.ui.SectionLabel
import com.kevinrempel.worktime.desktop.ui.Sheet
import com.kevinrempel.worktime.desktop.ui.SheetActions
import com.kevinrempel.worktime.desktop.ui.SheetTitle
import com.kevinrempel.worktime.desktop.ui.TextAction
import com.kevinrempel.worktime.desktop.ui.WtCard
import com.kevinrempel.worktime.desktop.ui.label
import com.kevinrempel.worktime.ui.PlaceColor
import com.kevinrempel.worktime.ui.PlaceIcon
import com.kevinrempel.worktime.ui.iconVector
import com.kevinrempel.worktime.ui.wt

/** The kinds of work for "What I did" points: the list and the editor of the selected activity beside it. */
@Composable
fun ActivitiesPane(app: DesktopApp) {
    val snap by app.snapshot.collectAsState()
    // null = the first activity, 0 = a new one.
    var selected by remember { mutableStateOf<Long?>(null) }
    PaneScaffold(tr("activities_title")) {
        val s = snap ?: return@PaneScaffold
        val current = selected ?: s.activeActivities.firstOrNull()?.id
        Hint(tr("activities_intro"))
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ActivityList(app, s.activities, current) { selected = it }
            }
            Column(Modifier.width(440.dp)) {
                if (current != null) key(current) {
                    ActivityEditor(app, s.activities.firstOrNull { it.id == current }, canArchive = s.activeActivities.size > 1, onDone = { selected = null })
                }
            }
        }
    }
}

@Composable
private fun ActivityList(app: DesktopApp, all: List<Activity>, current: Long?, onSelect: (Long) -> Unit) {
    listOf(false, true).forEach { archivedGroup ->
        val list = all.filter { it.archived == archivedGroup }
        if (list.isEmpty()) return@forEach
        if (archivedGroup) SectionLabel(tr("places_archived"))
        WtCard {
            list.forEachIndexed { i, a ->
                if (i > 0) HorizontalDivider(color = wt.line, modifier = Modifier.padding(horizontal = 16.dp))
                Row(
                    Modifier.fillMaxWidth().let { if (a.id == current) it.background(wt.card2) else it }
                        .clickable { onSelect(a.id) }.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StyleBadge(a.iconVector, a.color, size = 36)
                    Spacer(Modifier.width(12.dp))
                    Text(a.label, color = if (a.archived) wt.ink2 else wt.ink, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    if (a.archived) TextAction(tr("places_restore"), { app.saveActivity(a.copy(archived = false)) })
                }
            }
        }
        if (!archivedGroup) AddCard { onSelect(0L) }
    }
    if (all.none { !it.archived }) AddCard { onSelect(0L) }
}

@Composable
private fun AddCard(onClick: () -> Unit) {
    WtCard(onClick = onClick) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Add, null, tint = wt.accentInk)
            Spacer(Modifier.width(12.dp))
            Text(tr("activities_add"), color = wt.accentInk, fontWeight = FontWeight.Medium)
        }
    }
}

/** The editor of one activity: [existing], or a new activity when null. */
@Composable
private fun ActivityEditor(app: DesktopApp, existing: Activity?, canArchive: Boolean, onDone: () -> Unit) {
    val a = existing ?: Activity(name = "", icon = PlaceIcon.WORK.key, color = PlaceColor.SAND.key)
    val startName = if (existing == null) "" else a.label
    var name by remember { mutableStateOf(startName) }
    var icon by remember { mutableStateOf(a.icon) }
    var color by remember { mutableStateOf(a.color) }
    var confirmArchive by remember { mutableStateOf(false) }

    fun result(archived: Boolean = a.archived): Activity {
        // A built-in activity whose (translated) name wasn't touched keeps its stored name, so it stays translated.
        val stored = if (a.hasDefaultName && name.trim() == startName) a.name else name.trim()
        return a.copy(name = stored, icon = icon, color = color, archived = archived)
    }

    WtCard {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr(if (existing == null) "activities_new" else "activities_edit"), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = wt.ink)
            OutlinedTextField(
                value = name, onValueChange = { name = it }, singleLine = true,
                label = { Text(tr("name")) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
            )
            SectionLabel(tr("places_icon"))
            IconPicker(icon, color) { icon = it }
            SectionLabel(tr("places_colour"))
            ColourPicker(color) { color = it }
            Spacer(Modifier.height(4.dp))
            val ok = name.isNotBlank()
            PillButton(tr("save"), { app.saveActivity(result()); if (existing == null) onDone() }, if (ok) wt.accent else wt.card2, if (ok) wt.onAccent else wt.ink2, Modifier.fillMaxWidth(), height = 48.dp)
            if (existing != null && !existing.archived && canArchive) {
                PillButton(tr("activities_archive"), { confirmArchive = true }, wt.card2, wt.ink, Modifier.fillMaxWidth(), height = 48.dp)
            }
        }
    }

    if (confirmArchive) {
        Sheet(onDismiss = { confirmArchive = false }) {
            SheetTitle(tr("activities_archive"))
            Text(tr("places_archive_hint"), color = wt.ink2)
            SheetActions(tr("activities_archive"), { confirmArchive = false; app.saveActivity(result(archived = true)); onDone() }, { confirmArchive = false })
        }
    }
}
