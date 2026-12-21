package com.kevinrempel.worktime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.Activity

/** The kinds of work for "What I did" points: Working, Meeting, Business travel and your own. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivitiesScreen(vm: MainViewModel, onBack: () -> Unit) {
    val snap by vm.snapshot.collectAsState()
    var edit by remember { mutableStateOf<Activity?>(null) }
    Scaffold(
        containerColor = wt.bg,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.activities_title), fontWeight = FontWeight.Medium) },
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
            Hint(stringResource(R.string.activities_intro))
            listOf(false, true).forEach { archivedGroup ->
                val list = s.activities.filter { it.archived == archivedGroup }
                if (list.isEmpty()) return@forEach
                if (archivedGroup) SectionLabel(stringResource(R.string.places_archived))
                WtCard {
                    list.forEachIndexed { i, a ->
                        if (i > 0) HorizontalDivider(color = wt.line, modifier = Modifier.padding(horizontal = 16.dp))
                        Row(
                            Modifier.fillMaxWidth().clickable { edit = a }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(36.dp).clip(CircleShape).background(a.tint()), contentAlignment = Alignment.Center) {
                                Icon(a.iconVector, null, tint = a.onTint(), modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(a.label(), color = if (a.archived) wt.ink2 else wt.ink, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            if (a.archived) TextAction(stringResource(R.string.places_restore), { vm.saveActivity(a.copy(archived = false)) })
                        }
                    }
                }
            }
            WtCard(onClick = { edit = Activity(name = "", icon = PlaceIcon.WORK.key, color = PlaceColor.SAND.key) }) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Add, null, tint = wt.accentInk)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.activities_add), color = wt.accentInk, fontWeight = FontWeight.Medium)
                }
            }
        }
    }

    edit?.let { a -> ActivitySheet(a, canArchive = (snap?.activeActivities?.size ?: 0) > 1, onSave = { vm.saveActivity(it); edit = null }, onDismiss = { edit = null }) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActivitySheet(a: Activity, canArchive: Boolean, onSave: (Activity) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val startName = if (a.id == 0L) "" else ctx.activityName(a)
    var name by remember { mutableStateOf(startName) }
    var icon by remember { mutableStateOf(a.icon) }
    var color by remember { mutableStateOf(a.color) }
    fun result(archived: Boolean = a.archived): Activity {
        // A built-in activity whose (translated) name wasn't touched keeps its stored name, so it stays translated.
        val stored = if (a.hasDefaultName && name.trim() == startName) a.name else name.trim()
        return a.copy(name = stored, icon = icon, color = color, archived = archived)
    }
    Sheet(onDismiss) {
        SheetTitle(stringResource(if (a.id == 0L) R.string.activities_new else R.string.activities_edit))
        OutlinedTextField(
            value = name, onValueChange = { name = it }, singleLine = true,
            label = { Text(stringResource(R.string.name)) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
        )
        val dark = wt === DarkWt
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PlaceIcon.entries.forEach { pi ->
                val sel = pi.key == icon
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(if (sel) PlaceColor.of(color).tint(dark) else wt.card2).selectable(sel) { icon = pi.key },
                    contentAlignment = Alignment.Center,
                ) { Icon(pi.vector, pi.key, tint = if (sel) PlaceColor.of(color).onTint(dark) else wt.ink2) }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PlaceColor.entries.forEach { pc ->
                val sel = pc.key == color
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(pc.tint(dark))
                        .border(if (sel) 2.5.dp else 0.dp, if (sel) pc.solid(dark) else Color.Transparent, CircleShape)
                        .selectable(sel) { color = pc.key },
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.size(16.dp).clip(CircleShape).background(pc.solid(dark))) }
            }
        }
        if (a.id != 0L && !a.archived && canArchive) {
            TextAction(stringResource(R.string.activities_archive), { onSave(result(archived = true)) }, color = wt.ink2)
        }
        SheetActions(stringResource(R.string.save), { onSave(result()) }, onDismiss, confirmEnabled = name.isNotBlank())
    }
}
