package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.NfcTag
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.ui.Hint
import com.kevinrempel.worktime.desktop.ui.PaneScaffold
import com.kevinrempel.worktime.desktop.ui.PlaceSelector
import com.kevinrempel.worktime.desktop.ui.Sheet
import com.kevinrempel.worktime.desktop.ui.SheetActions
import com.kevinrempel.worktime.desktop.ui.SheetTitle
import com.kevinrempel.worktime.desktop.ui.WtCard
import com.kevinrempel.worktime.desktop.ui.label
import com.kevinrempel.worktime.ui.iconVector
import com.kevinrempel.worktime.ui.wt

/** The registered NFC tags: rename, move to another place, remove. Registering needs the phone's NFC reader. */
@Composable
fun TagsPane(app: DesktopApp) {
    val snap by app.snapshot.collectAsState()
    var edit by remember { mutableStateOf<NfcTag?>(null) }
    var delete by remember { mutableStateOf<NfcTag?>(null) }
    PaneScaffold(tr("tab_tags")) {
        val s = snap ?: return@PaneScaffold
        Hint(tr("dt_tags_hint"))
        if (s.tags.isNotEmpty()) WtCard {
            s.tags.forEachIndexed { i, tag ->
                if (i > 0) HorizontalDivider(color = wt.line, modifier = Modifier.padding(horizontal = 16.dp))
                val place = s.place(tag.placeId)
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    StyleBadge(place.iconVector, place.color, size = 46)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(tag.name, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = wt.ink)
                        Text(
                            place.label + (if (place.sideTrip) " · " + tr("places_side_trip_short") else "") + " · " + tr("tags_id", tag.uid),
                            fontSize = 12.sp, color = wt.ink2,
                        )
                    }
                    IconButton({ edit = tag }) { Icon(Icons.Filled.Edit, tr("edit"), tint = wt.ink2) }
                    IconButton({ delete = tag }) { Icon(Icons.Filled.Delete, tr("delete"), tint = wt.ink2) }
                }
            }
        }
        WtCard {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HowTo(Icons.AutoMirrored.Filled.Logout, tr("howto_same"))
                HowTo(Icons.Filled.SwapHoriz, tr("howto_other"))
                HowTo(Icons.AutoMirrored.Filled.Undo, tr("howto_side_trip"))
                HowTo(Icons.AutoMirrored.Filled.Login, tr("howto_signed_out"))
                HowTo(Icons.AutoMirrored.Filled.DirectionsWalk, tr("howto_break"))
            }
        }
        edit?.let { tag ->
            TagEditSheet(tag, s.place(tag.placeId), s.activePlaces, onSave = { name, place -> app.updateTag(tag, name, place) }, onDismiss = { edit = null })
        }
        delete?.let { tag ->
            Sheet(onDismiss = { delete = null }) {
                SheetTitle(tr("tags_remove_title", tag.name))
                Text(tr("tags_remove_text"), color = wt.ink2)
                SheetActions(tr("remove"), { app.deleteTag(tag); delete = null }, { delete = null })
            }
        }
    }
}

/** Name and place of a tag. An archived place stays selectable for a tag that already has it. */
@Composable
private fun TagEditSheet(tag: NfcTag, current: Place, places: List<Place>, onSave: (String, Place) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(tag.name) }
    var place by remember { mutableStateOf(current) }
    Sheet(onDismiss) {
        SheetTitle(tr("tags_edit"))
        Text(tr("tags_id", tag.uid), color = wt.ink2, fontSize = 12.sp)
        Text(tr("tags_where"), color = wt.ink2)
        PlaceSelector(if (current.archived) places + current else places, place.id, { place = it })
        OutlinedTextField(
            value = name, onValueChange = { name = it }, singleLine = true,
            label = { Text(tr("name")) },
            placeholder = { Text(tr("tags_name_hint", place.label)) },
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
        )
        SheetActions(tr("save"), { onSave(name, place); onDismiss() }, onDismiss, confirmEnabled = name.isNotBlank())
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
