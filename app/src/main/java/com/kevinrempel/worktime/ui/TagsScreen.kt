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
import com.kevinrempel.worktime.data.NfcTag
import com.kevinrempel.worktime.nfc.NfcStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagsScreen(vm: MainViewModel) {
    val snap by vm.snapshot.collectAsState()
    var edit by remember { mutableStateOf<NfcTag?>(null) }
    var delete by remember { mutableStateOf<NfcTag?>(null) }

    Scaffold(
        containerColor = wt.bg,
        topBar = {
            TopAppBar(
                title = { Text("Tags", fontWeight = FontWeight.Medium) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = wt.bg, scrolledContainerColor = wt.bg),
            )
        },
        floatingActionButton = {
            if (vm.nfcStatus == NfcStatus.OK) {
                ExtendedFloatingActionButton(
                    onClick = { vm.awaitingTag = true },
                    icon = { Icon(Icons.Filled.Add, null) },
                    text = { Text("Add tag") },
                    containerColor = wt.accent, contentColor = wt.onAccent, shape = CircleShape,
                )
            }
        },
    ) { inner ->
        val tags = snap?.tags.orEmpty()
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = inner.calculateTopPadding(), bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (tags.isEmpty()) item {
                Text("No tags yet. Tap “Add tag” and hold an NFC tag to the back of your phone.", color = wt.ink2, modifier = Modifier.padding(24.dp))
            }
            items(tags, key = { it.uid }) { tag ->
                WtCard {
                    Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(46.dp).clip(CircleShape).background(tag.place.tint()), contentAlignment = Alignment.Center) {
                            Icon(tag.place.icon, null, tint = tag.place.onTint())
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tag.name, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = wt.ink)
                            Text("${tag.place.label} · ${tag.uid}", fontSize = 12.sp, color = wt.ink2)
                        }
                        IconButton(onClick = { edit = tag }) { Icon(Icons.Filled.Edit, "Edit", tint = wt.ink2) }
                        IconButton(onClick = { delete = tag }) { Icon(Icons.Filled.Delete, "Delete", tint = wt.ink2) }
                    }
                }
            }
            item {
                WtCard(Modifier.padding(top = 4.dp)) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HowTo(Icons.AutoMirrored.Filled.Logout, "Scan a tag of the place you're at: you are signed out.")
                        HowTo(Icons.Filled.SwapHoriz, "Scan a tag of another place: you switch there straight away, no need to sign out first.")
                        HowTo(Icons.AutoMirrored.Filled.Login, "Signed out: any tag signs you in at its place.")
                        HowTo(Icons.AutoMirrored.Filled.DirectionsWalk, "On a break when you scan: your entry ends when the break started. Start a break before you leave, and the way to the next place counts as travel, not work or break.")
                    }
                }
            }
        }
    }

    edit?.let { tag ->
        TagFormSheet(
            title = "Edit tag", uid = null, initialName = tag.name, initialPlace = tag.place,
            onSave = { name, place -> vm.updateTag(tag, name, place) },
            onDismiss = { edit = null },
        )
    }

    delete?.let { tag ->
        Sheet(onDismiss = { delete = null }) {
            SheetTitle("Remove “${tag.name}”?")
            Text("The tag will no longer sign you in or out. Your recorded times stay.", color = wt.ink2)
            SheetActions("Remove", { vm.deleteTag(tag); delete = null }, { delete = null })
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
