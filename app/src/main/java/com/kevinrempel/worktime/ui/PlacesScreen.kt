package com.kevinrempel.worktime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.Snapshot

private val ROW_HEIGHT = 68.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlacesScreen(vm: MainViewModel, onBack: () -> Unit, onEdit: (Long) -> Unit) {
    val snap by vm.snapshot.collectAsState()
    Scaffold(
        containerColor = wt.bg,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.places_title), fontWeight = FontWeight.Medium) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = wt.bg, scrolledContainerColor = wt.bg),
            )
        },
    ) { inner ->
        val s = snap ?: return@Scaffold
        Column(
            Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Hint(stringResource(R.string.places_intro))
            ReorderablePlaces(s, s.activePlaces, onReorder = vm::reorderPlaces, onEdit = onEdit)
            WtCard(onClick = { onEdit(0L) }) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Add, null, tint = wt.accentInk)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.places_add), color = wt.accentInk, fontWeight = FontWeight.Medium)
                }
            }
            val archived = s.places.filter { it.archived }
            if (archived.isNotEmpty()) {
                SectionLabel(stringResource(R.string.places_archived))
                WtCard {
                    archived.forEachIndexed { i, p ->
                        if (i > 0) HorizontalDivider(color = wt.line, modifier = Modifier.padding(horizontal = 16.dp))
                        val entries = s.sessions.count { it.placeId == p.id }
                        Row(
                            Modifier.fillMaxWidth().clickable { onEdit(p.id) }.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlaceBadge(p)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.label(), color = wt.ink2, fontSize = 15.sp)
                                Text(pluralStringResource(R.plurals.places_archived_sub, entries, entries), color = wt.ink2, fontSize = 12.sp)
                            }
                            TextAction(stringResource(R.string.places_restore), { vm.savePlace(p.copy(archived = false, sortOrder = Int.MAX_VALUE / 2)) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaceBadge(p: Place, size: Int = 40) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(p.tint()), contentAlignment = Alignment.Center) {
        Icon(p.iconVector, null, tint = p.onTint(), modifier = Modifier.size((size * 0.5f).dp))
    }
}

@Composable
private fun placeSub(s: Snapshot, p: Place): String {
    val tags = s.tags.count { it.placeId == p.id }
    val t = if (tags == 0) stringResource(R.string.places_no_tag) else pluralStringResource(R.plurals.tags_count, tags, tags)
    return if (p.sideTrip) t + " · " + stringResource(R.string.places_side_trip_sub) else t
}

/** The active places; drag the handle to change their order. Saved when you let go. */
@Composable
private fun ReorderablePlaces(s: Snapshot, places: List<Place>, onReorder: (List<Place>) -> Unit, onEdit: (Long) -> Unit) {
    val order = remember { mutableStateListOf<Place>() }
    var draggingId by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    // Follow the stored order, except while dragging.
    LaunchedEffect(places) { if (draggingId == null) { order.clear(); order.addAll(places) } }
    val rowPx = with(LocalDensity.current) { ROW_HEIGHT.toPx() }
    val save by rememberUpdatedState(onReorder)

    WtCard {
        order.forEachIndexed { i, p ->
            val dragging = p.id == draggingId
            Box(
                Modifier.zIndex(if (dragging) 1f else 0f)
                    .graphicsLayer { translationY = if (dragging) dragOffset else 0f }
                    .then(if (dragging) Modifier.shadow(8.dp, RoundedCornerShape(16.dp)) else Modifier)
                    .background(if (dragging) wt.card2 else wt.card),
            ) {
                if (i > 0 && !dragging) HorizontalDivider(color = wt.line, modifier = Modifier.padding(horizontal = 16.dp))
                Row(
                    Modifier.fillMaxWidth().height(ROW_HEIGHT).clickable { onEdit(p.id) }.padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(48.dp).pointerInput(p.id) {
                            detectDragGestures(
                                onDragStart = { draggingId = p.id; dragOffset = 0f },
                                onDragEnd = { draggingId = null; dragOffset = 0f; save(order.toList()) },
                                onDragCancel = { draggingId = null; dragOffset = 0f },
                            ) { change, amount ->
                                change.consume()
                                dragOffset += amount.y
                                var idx = order.indexOfFirst { it.id == p.id }
                                while (dragOffset > rowPx / 2 && idx < order.lastIndex) {
                                    order.add(idx + 1, order.removeAt(idx)); idx++; dragOffset -= rowPx
                                }
                                while (dragOffset < -rowPx / 2 && idx > 0) {
                                    order.add(idx - 1, order.removeAt(idx)); idx--; dragOffset += rowPx
                                }
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.DragIndicator, stringResource(R.string.places_drag), tint = wt.ink2)
                    }
                    PlaceBadge(p)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.label(), color = wt.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        Text(placeSub(s, p), color = wt.ink2, fontSize = 12.sp, maxLines = 1)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = wt.ink2)
                }
            }
        }
    }
}

// ---- Edit a place ----

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditPlaceScreen(vm: MainViewModel, placeId: Long, onBack: () -> Unit) {
    val snap by vm.snapshot.collectAsState()
    val ctx = LocalContext.current
    val s = snap ?: return
    val existing = s.places.firstOrNull { it.id == placeId }
    val isNew = existing == null
    val usedColors = s.activePlaces.map { it.color }.toSet()
    val startColor = existing?.color ?: (PlaceColor.entries.firstOrNull { it.key !in usedColors } ?: PlaceColor.SLATE).key
    val startName = existing?.let { ctx.placeName(it) } ?: ""

    var name by rememberSaveable { mutableStateOf(startName) }
    var icon by rememberSaveable { mutableStateOf(existing?.icon ?: PlaceIcon.WORK.key) }
    var color by rememberSaveable { mutableStateOf(startColor) }
    var sideTrip by rememberSaveable { mutableStateOf(existing?.sideTrip ?: false) }
    var inUse by remember { mutableStateOf(true) }
    LaunchedEffect(placeId) { inUse = placeId != 0L && vm.placeInUse(placeId) }
    var confirm by remember { mutableStateOf(false) }

    fun save() {
        // A built-in place whose (translated) name wasn't touched keeps its stored name, so it stays translated.
        val storedName = if (existing != null && existing.hasDefaultName && name.trim() == startName) existing.name else name.trim()
        vm.savePlace((existing ?: Place(name = "", icon = "", color = "")).copy(name = storedName, icon = icon, color = color, sideTrip = sideTrip))
        onBack()
    }

    Scaffold(
        containerColor = wt.bg,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (isNew) R.string.places_new else R.string.places_edit), fontWeight = FontWeight.Medium) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                actions = { TextAction(stringResource(R.string.save), ::save, enabled = name.isNotBlank()) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = wt.bg, scrolledContainerColor = wt.bg),
            )
        },
    ) { inner ->
        val preview = Place(id = -1, name = name.ifBlank { "…" }, icon = icon, color = color, sideTrip = sideTrip)
        Column(
            Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Preview: how the switch button will look.
            Row(
                Modifier.fillMaxWidth().clip(CardShape).background(wt.card).padding(vertical = 18.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                PillButton(preview.name, {}, preview.tint(), preview.onTint(), icon = preview.iconVector, height = 44.dp, padding = 16.dp)
            }
            OutlinedTextField(
                value = name, onValueChange = { name = it }, singleLine = true,
                label = { Text(stringResource(R.string.name)) },
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
            )

            SectionLabel(stringResource(R.string.places_icon))
            WtCard {
                FlowRow(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlaceIcon.entries.forEach { pi ->
                        val sel = pi.key == icon
                        Box(
                            Modifier.size(48.dp).clip(CircleShape).background(if (sel) preview.tint() else wt.card2)
                                .selectable(sel) { icon = pi.key },
                            contentAlignment = Alignment.Center,
                        ) { Icon(pi.vector, pi.key, tint = if (sel) preview.onTint() else wt.ink2) }
                    }
                }
            }

            SectionLabel(stringResource(R.string.places_colour))
            WtCard {
                FlowRow(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PlaceColor.entries.forEach { pc ->
                        val sel = pc.key == color
                        val dark = wt === DarkWt
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).background(pc.tint(dark))
                                .border(if (sel) 2.5.dp else 0.dp, if (sel) pc.solid(dark) else Color.Transparent, CircleShape)
                                .selectable(sel) { color = pc.key },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(18.dp).clip(CircleShape).background(pc.solid(dark)), contentAlignment = Alignment.Center) {
                                if (sel) Icon(Icons.Filled.Check, pc.key, tint = Color.White, modifier = Modifier.size(13.dp))
                            }
                        }
                    }
                }
            }

            SectionLabel(stringResource(R.string.places_mode_title))
            WtCard {
                ModeOption(!sideTrip, stringResource(R.string.places_mode_switch), stringResource(R.string.places_mode_switch_sub)) { sideTrip = false }
                HorizontalDivider(color = wt.line, modifier = Modifier.padding(horizontal = 16.dp))
                ModeOption(sideTrip, stringResource(R.string.places_mode_side), stringResource(R.string.places_mode_side_sub)) { sideTrip = true }
            }

            if (existing != null) {
                Spacer(Modifier.height(6.dp))
                val lastActive = !existing.archived && s.activePlaces.size <= 1
                when {
                    existing.archived -> PillButton(stringResource(R.string.places_restore), {
                        vm.savePlace(existing.copy(archived = false, sortOrder = Int.MAX_VALUE / 2)); onBack()
                    }, wt.card, wt.accentInk, Modifier.fillMaxWidth(), height = 48.dp)
                    !lastActive -> PillButton(stringResource(R.string.places_archive), {
                        vm.savePlace(existing.copy(archived = true)); onBack()
                    }, wt.card, wt.ink, Modifier.fillMaxWidth(), height = 48.dp)
                }
                Hint(stringResource(if (existing.archived) R.string.places_archived_hint else R.string.places_archive_hint))
                if (!inUse && !lastActive) {
                    PillButton(stringResource(R.string.delete), { confirm = true }, wt.errBg, wt.onErr, Modifier.fillMaxWidth(), height = 48.dp)
                }
            }
        }
    }

    if (confirm && existing != null) {
        Sheet(onDismiss = { confirm = false }) {
            SheetTitle(stringResource(R.string.places_delete_title, ctx.placeName(existing)))
            Text(stringResource(R.string.places_delete_text), color = wt.ink2)
            SheetActions(stringResource(R.string.delete), {
                confirm = false
                vm.deletePlace(existing) { ok -> if (ok) onBack() else vm.message(ctx.getString(R.string.places_in_use)) }
            }, { confirm = false })
        }
    }
}

@Composable
private fun ModeOption(selected: Boolean, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(8.dp))
        Column {
            Text(title, color = wt.ink, fontWeight = FontWeight.Medium)
            Text(sub, color = wt.ink2, fontSize = 12.5.sp, lineHeight = 17.sp)
        }
    }
}
