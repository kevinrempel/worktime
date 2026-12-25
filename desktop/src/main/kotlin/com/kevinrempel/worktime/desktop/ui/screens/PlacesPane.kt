package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.trn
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
import com.kevinrempel.worktime.ui.onTint
import com.kevinrempel.worktime.ui.tint
import com.kevinrempel.worktime.ui.wt

/** Places: the list with its order and the editor of the selected place (or a new one) beside it. */
@Composable
fun PlacesPane(app: DesktopApp) {
    val snap by app.snapshot.collectAsState()
    // null = the first place, 0 = a new place.
    var selected by remember { mutableStateOf<Long?>(null) }
    PaneScaffold(tr("places_title")) {
        val s = snap ?: return@PaneScaffold
        val current = selected ?: s.activePlaces.firstOrNull()?.id
        Hint(tr("dt_places_intro"))
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PlaceList(app, s, current, onSelect = { selected = it })
            }
            Column(Modifier.width(440.dp)) {
                if (current != null) key(current) {
                    PlaceEditor(app, s, s.places.firstOrNull { it.id == current }, onDone = { selected = null })
                }
            }
        }
    }
}

@Composable
private fun PlaceList(app: DesktopApp, s: Snapshot, current: Long?, onSelect: (Long) -> Unit) {
    val active = s.activePlaces
    WtCard {
        active.forEachIndexed { i, p ->
            if (i > 0) HorizontalDivider(color = wt.line, modifier = Modifier.padding(horizontal = 16.dp))
            fun move(by: Int) = app.reorderPlaces(active.toMutableList().also { it.add(i + by, it.removeAt(i)) })
            Row(
                Modifier.fillMaxWidth().highlight(p.id == current).clickable { onSelect(p.id) }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StyleBadge(p.iconVector, p.color)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.label, color = wt.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    Text(placeSub(s, p), color = wt.ink2, fontSize = 12.sp, maxLines = 1)
                }
                IconButton({ move(-1) }, enabled = i > 0) { Icon(Icons.Filled.KeyboardArrowUp, null, tint = if (i > 0) wt.ink2 else wt.line) }
                IconButton({ move(1) }, enabled = i < active.lastIndex) { Icon(Icons.Filled.KeyboardArrowDown, null, tint = if (i < active.lastIndex) wt.ink2 else wt.line) }
            }
        }
    }
    WtCard(onClick = { onSelect(0L) }) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Add, null, tint = wt.accentInk)
            Spacer(Modifier.width(12.dp))
            Text(tr("places_add"), color = wt.accentInk, fontWeight = FontWeight.Medium)
        }
    }
    val archived = s.places.filter { it.archived }
    if (archived.isNotEmpty()) {
        SectionLabel(tr("places_archived"))
        WtCard {
            archived.forEachIndexed { i, p ->
                if (i > 0) HorizontalDivider(color = wt.line, modifier = Modifier.padding(horizontal = 16.dp))
                val entries = s.sessions.count { it.placeId == p.id }
                Row(
                    Modifier.fillMaxWidth().highlight(p.id == current).clickable { onSelect(p.id) }.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StyleBadge(p.iconVector, p.color)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.label, color = wt.ink2, fontSize = 15.sp)
                        Text(trn("places_archived_sub", entries, entries), color = wt.ink2, fontSize = 12.sp)
                    }
                    TextAction(tr("places_restore"), { app.savePlace(restored(p)) })
                }
            }
        }
    }
}

/** A restored place goes to the end of the order. */
private fun restored(p: Place) = p.copy(archived = false, sortOrder = Int.MAX_VALUE / 2)

private fun placeSub(s: Snapshot, p: Place): String {
    val tags = s.tags.count { it.placeId == p.id }
    val t = if (tags == 0) tr("places_no_tag") else trn("tags_count", tags, tags)
    return if (p.sideTrip) t + " · " + tr("places_side_trip_sub") else t
}

/** The editor of one place: [existing], or a new place when null. */
@Composable
private fun PlaceEditor(app: DesktopApp, s: Snapshot, existing: Place?, onDone: () -> Unit) {
    val isNew = existing == null
    val usedColors = s.activePlaces.map { it.color }.toSet()
    val startName = existing?.label ?: ""
    var name by remember { mutableStateOf(startName) }
    var icon by remember { mutableStateOf(existing?.icon ?: PlaceIcon.WORK.key) }
    var color by remember { mutableStateOf(existing?.color ?: (PlaceColor.entries.firstOrNull { it.key !in usedColors } ?: PlaceColor.SLATE).key) }
    var sideTrip by remember { mutableStateOf(existing?.sideTrip ?: false) }
    var inUse by remember { mutableStateOf(true) }
    LaunchedEffect(existing?.id) { inUse = existing != null && app.placeInUse(existing.id) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmArchive by remember { mutableStateOf(false) }

    fun save() {
        // A built-in place whose (translated) name wasn't touched keeps its stored name, so it stays translated.
        val stored = if (existing != null && existing.hasDefaultName && name.trim() == startName) existing.name else name.trim()
        app.savePlace((existing ?: Place(name = "", icon = "", color = "")).copy(name = stored, icon = icon, color = color, sideTrip = sideTrip))
        if (isNew) onDone()
    }

    val preview = Place(id = -1, name = name.ifBlank { "…" }, icon = icon, color = color, sideTrip = sideTrip)
    WtCard {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr(if (isNew) "places_new" else "places_edit"), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = wt.ink)
            // Preview: how the switch button will look.
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(wt.card2).padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                PillButton(preview.name, {}, preview.tint(), preview.onTint(), icon = preview.iconVector, height = 44.dp, padding = 16.dp)
            }
            OutlinedTextField(
                value = name, onValueChange = { name = it }, singleLine = true,
                label = { Text(tr("name")) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
            )
            SectionLabel(tr("places_icon"))
            IconPicker(icon, color) { icon = it }
            SectionLabel(tr("places_colour"))
            ColourPicker(color) { color = it }
            SectionLabel(tr("places_mode_title"))
            ModeOption(!sideTrip, tr("places_mode_switch"), tr("places_mode_switch_sub")) { sideTrip = false }
            ModeOption(sideTrip, tr("places_mode_side"), tr("places_mode_side_sub")) { sideTrip = true }
            Spacer(Modifier.height(4.dp))
            PillButton(tr("save"), ::save, if (name.isNotBlank()) wt.accent else wt.card2, if (name.isNotBlank()) wt.onAccent else wt.ink2, Modifier.fillMaxWidth(), height = 48.dp)
            if (existing != null) {
                val lastActive = !existing.archived && s.activePlaces.size <= 1
                if (existing.archived) {
                    PillButton(tr("places_restore"), { app.savePlace(restored(existing)) }, wt.card2, wt.accentInk, Modifier.fillMaxWidth(), height = 48.dp)
                } else if (!lastActive) {
                    PillButton(tr("places_archive"), { confirmArchive = true }, wt.card2, wt.ink, Modifier.fillMaxWidth(), height = 48.dp)
                }
                Hint(tr(if (existing.archived) "places_archived_hint" else "places_archive_hint"), Modifier.padding(horizontal = 0.dp))
                if (!inUse && !lastActive) {
                    PillButton(tr("delete"), { confirmDelete = true }, wt.errBg, wt.onErr, Modifier.fillMaxWidth(), height = 48.dp)
                }
            }
        }
    }

    if (confirmArchive && existing != null) {
        Sheet(onDismiss = { confirmArchive = false }) {
            SheetTitle(tr("places_archive"))
            Text(tr("places_archive_hint"), color = wt.ink2)
            SheetActions(tr("places_archive"), { confirmArchive = false; app.savePlace(existing.copy(archived = true)); onDone() }, { confirmArchive = false })
        }
    }
    if (confirmDelete && existing != null) {
        Sheet(onDismiss = { confirmDelete = false }) {
            SheetTitle(tr("places_delete_title", existing.label))
            Text(tr("places_delete_text"), color = wt.ink2)
            SheetActions(tr("delete"), {
                confirmDelete = false
                app.deletePlace(existing) { ok -> if (ok) onDone() else app.message(tr("places_in_use")) }
            }, { confirmDelete = false })
        }
    }
}

@Composable
private fun ModeOption(selected: Boolean, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).selectable(selected, onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(8.dp))
        Column {
            Text(title, color = wt.ink, fontWeight = FontWeight.Medium)
            Text(sub, color = wt.ink2, fontSize = 12.5.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun Modifier.highlight(selected: Boolean): Modifier = if (selected) background(wt.card2) else this
