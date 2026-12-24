package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.ui.PillButton
import com.kevinrempel.worktime.desktop.ui.PlaceSelector
import com.kevinrempel.worktime.desktop.ui.TimeField
import com.kevinrempel.worktime.ui.wt
import java.time.LocalDate
import java.time.LocalTime

/**
 * The fields for a manually added entry on [date]: place, start and end (the end starts at the day's
 * target after the start, like on the phone), and the add button. Shared by the day panel and the
 * Month view's "add entry" dialog.
 */
@Composable
fun AddEntryFields(s: Snapshot, date: LocalDate, onAdd: (start: LocalTime, end: LocalTime, place: Place) -> Unit) {
    var place by remember { mutableStateOf(s.activePlaces.firstOrNull()) }
    var start by remember { mutableStateOf(LocalTime.of(8, 0)) }
    var end by remember(date) {
        val e = LocalTime.of(8, 0).plusMinutes(s.targetMinutesFor(date).toLong().coerceAtLeast(60))
        mutableStateOf(if (e.isBefore(LocalTime.of(8, 0))) LocalTime.of(23, 59) else e)
    }
    val chosen = place
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PlaceSelector(s.activePlaces, chosen?.id, { place = it })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            TimeField(start, { start = it }, tr("pick_start"), Modifier.width(120.dp))
            Text("–", color = wt.ink2)
            TimeField(end, { end = it }, tr("pick_end"), Modifier.width(120.dp))
        }
        PillButton(
            tr("day_add_entry"), { if (chosen != null && end != start) onAdd(start, end, chosen) }, wt.accent, wt.onAccent,
            icon = Icons.Filled.Add, height = 44.dp, padding = 16.dp,
        )
    }
}
