package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.kevinrempel.worktime.ui.DarkWt
import com.kevinrempel.worktime.ui.PlaceColor
import com.kevinrempel.worktime.ui.PlaceIcon
import com.kevinrempel.worktime.ui.wt

/** A round badge with an icon: the look of a place or an activity in lists. */
@Composable
fun StyleBadge(icon: ImageVector, color: String, size: Int = 40) {
    val dark = wt === DarkWt
    Box(Modifier.size(size.dp).clip(CircleShape).background(PlaceColor.of(color).tint(dark)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = PlaceColor.of(color).onTint(dark), modifier = Modifier.size((size * 0.5f).dp))
    }
}

/** All icons to choose from; the selected one is drawn in the chosen [color]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IconPicker(selected: String, color: String, onSelect: (String) -> Unit) {
    val dark = wt === DarkWt
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PlaceIcon.entries.forEach { pi ->
            val sel = pi.key == selected
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(if (sel) PlaceColor.of(color).tint(dark) else wt.card2)
                    .selectable(sel) { onSelect(pi.key) },
                contentAlignment = Alignment.Center,
            ) { Icon(pi.vector, pi.key, tint = if (sel) PlaceColor.of(color).onTint(dark) else wt.ink2) }
        }
    }
}

/** All pastel colours to choose from. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColourPicker(selected: String, onSelect: (String) -> Unit) {
    val dark = wt === DarkWt
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PlaceColor.entries.forEach { pc ->
            val sel = pc.key == selected
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(pc.tint(dark))
                    .border(if (sel) 2.5.dp else 0.dp, if (sel) pc.solid(dark) else Color.Transparent, CircleShape)
                    .selectable(sel) { onSelect(pc.key) },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(18.dp).clip(CircleShape).background(pc.solid(dark)), contentAlignment = Alignment.Center) {
                    if (sel) Icon(Icons.Filled.Check, pc.key, tint = Color.White, modifier = Modifier.size(13.dp))
                }
            }
        }
    }
}
