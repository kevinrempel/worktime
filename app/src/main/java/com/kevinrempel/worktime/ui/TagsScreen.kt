package com.kevinrempel.worktime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.ui.res.stringResource
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.NfcTag
import com.kevinrempel.worktime.nfc.NfcStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagsScreen(vm: MainViewModel, onBack: (() -> Unit)? = null) {
    val snap by vm.snapshot.collectAsState()
    var edit by remember { mutableStateOf<NfcTag?>(null) }
    var delete by remember { mutableStateOf<NfcTag?>(null) }

    Scaffold(
        containerColor = wt.bg,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_tags), fontWeight = FontWeight.Medium) },
                navigationIcon = {
                    if (onBack != null) IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = wt.bg, scrolledContainerColor = wt.bg),
            )
        },
        floatingActionButton = {
            if (vm.nfcStatus == NfcStatus.OK) {
                ExtendedFloatingActionButton(
                    onClick = { vm.awaitingTag = true },
                    icon = { Icon(Icons.Filled.Add, null) },
                    text = { Text(stringResource(R.string.tags_add)) },
                    containerColor = wt.accent, contentColor = wt.onAccent, shape = CircleShape,
                )
            }
        },
    ) { inner ->
        val tags = snap?.tags.orEmpty()
        val s = snap
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = inner.calculateTopPadding(), bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (tags.isEmpty()) item {
                Text(stringResource(R.string.tags_empty), color = wt.ink2, modifier = Modifier.padding(24.dp))
            }
            items(tags, key = { it.uid }) { tag ->
                val place = s?.place(tag.placeId) ?: return@items
                WtCard {
                    Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(46.dp).clip(CircleShape).background(place.tint()), contentAlignment = Alignment.Center) {
                            Icon(place.iconVector, null, tint = place.onTint())
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tag.name, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = wt.ink)
                            Text(
                                place.label() + (if (place.sideTrip) " · " + stringResource(R.string.places_side_trip_short) else "") + " · ${tag.uid}",
                                fontSize = 12.sp, color = wt.ink2,
                            )
                        }
                        IconButton(onClick = { edit = tag }) { Icon(Icons.Filled.Edit, stringResource(R.string.edit), tint = wt.ink2) }
                        IconButton(onClick = { delete = tag }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete), tint = wt.ink2) }
                    }
                }
            }
            item {
                WtCard(Modifier.padding(top = 4.dp)) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HowTo(Icons.AutoMirrored.Filled.Logout, stringResource(R.string.howto_same))
                        HowTo(Icons.Filled.SwapHoriz, stringResource(R.string.howto_other))
                        HowTo(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.howto_side_trip))
                        HowTo(Icons.AutoMirrored.Filled.Login, stringResource(R.string.howto_signed_out))
                        HowTo(Icons.AutoMirrored.Filled.DirectionsWalk, stringResource(R.string.howto_break))
                    }
                }
            }
        }
    }

    edit?.let { tag ->
        val s = snap ?: return@let
        TagFormSheet(
            title = stringResource(R.string.tags_edit), uid = null, initialName = tag.name, initialPlace = s.place(tag.placeId), places = s.activePlaces,
            onSave = { name, place -> vm.updateTag(tag, name, place) },
            onDismiss = { edit = null },
        )
    }

    delete?.let { tag ->
        Sheet(onDismiss = { delete = null }) {
            SheetTitle(stringResource(R.string.tags_remove_title, tag.name))
            Text(stringResource(R.string.tags_remove_text), color = wt.ink2)
            SheetActions(stringResource(R.string.remove), { vm.deleteTag(tag); delete = null }, { delete = null })
        }
    }
}

@Composable
private fun HowTo(icon: ImageVector, text: String) {
    Row {
        Icon(icon, null, tint = wt.ink2, modifier = Modifier.size(18.dp).padding(top = 1.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, color = wt.ink, fontSize = 13.5.sp, lineHeight = 19.sp)
    }
}
