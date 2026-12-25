package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.calendar.CalendarRole
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.ui.Choice
import com.kevinrempel.worktime.desktop.ui.Hint
import com.kevinrempel.worktime.desktop.ui.PaneScaffold
import com.kevinrempel.worktime.desktop.ui.SectionLabel
import com.kevinrempel.worktime.desktop.ui.TextAction
import com.kevinrempel.worktime.desktop.ui.WtCard
import com.kevinrempel.worktime.desktop.ui.chooseFolder
import com.kevinrempel.worktime.desktop.ui.label
import com.kevinrempel.worktime.ui.wt

private fun roleLabel(r: CalendarRole) = tr("dt_cal_role_" + r.name.lowercase())

/**
 * Calendar import from Thunderbird (desktop only): the profile, a role for each of its calendars
 * (all start off), where business trips go, and the state of the last import.
 */
@Composable
fun CalendarPane(app: DesktopApp) {
    val status by app.calendar.status.collectAsState()
    val snap by app.snapshot.collectAsState()
    PaneScaffold(tr("dt_cal_title")) {
        WtCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(Icons.Filled.Folder, wt.card2, wt.ink2)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("dt_cal_profile"), color = wt.ink)
                    Text(status.profile?.path ?: tr("dt_cal_no_profile"), color = if (status.profile != null) wt.ink2 else wt.neg, fontSize = 12.sp, lineHeight = 16.sp)
                }
                TextAction(tr("dt_bk_change_folder"), { chooseFolder(tr("dt_cal_profile"), status.profile)?.let(app.calendar::setProfile) })
            }
        }

        SectionLabel(tr("dt_cal_calendars"))
        WtCard(Modifier.fillMaxWidth()) {
            if (status.calendars.isEmpty()) Text(tr("dt_cal_none"), color = wt.ink2, modifier = Modifier.padding(16.dp))
            status.calendars.forEachIndexed { i, cal ->
                if (i > 0) HorizontalDivider(color = wt.line)
                val role = status.roles[cal.id] ?: CalendarRole.OFF
                Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    RoundIcon(Icons.Filled.Event, if (role != CalendarRole.OFF) wt.lav else wt.card2, if (role != CalendarRole.OFF) wt.onLav else wt.ink2)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(cal.name, color = wt.ink)
                        Text(
                            listOfNotNull(cal.type.ifBlank { null }, cal.email, if (cal.disabled) tr("dt_cal_disabled") else null).joinToString(" · "),
                            color = wt.ink2, fontSize = 12.sp,
                        )
                    }
                    Choice(CalendarRole.entries, role, ::roleLabel, { app.calendar.setRole(cal.id, it) })
                }
            }
        }

        WtCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("dt_cal_travel_place"), color = wt.ink, modifier = Modifier.weight(1f))
                val places: List<Place?> = listOf<Place?>(null) + snap?.activePlaces.orEmpty()
                val current = snap?.places?.firstOrNull { it.id == status.travelPlaceId }
                Choice(places, current, { it?.label ?: tr("dt_cal_travel_new", tr("act_travel")) }, { p -> p?.let { app.calendar.setTravelPlace(it.id) } })
            }
            HorizontalDivider(color = wt.line)
            Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val line = when {
                    !status.enabled -> tr("dt_cal_status_off")
                    status.running -> tr("dt_cal_running")
                    status.error != null -> tr("dt_cal_failed", status.error!!)
                    status.lastImport > 0 -> tr("dt_cal_last", whenText(status.lastImport), status.lastChanges)
                    else -> tr("dt_cal_running")
                }
                Text(line, color = if (status.error != null && !status.running) wt.neg else wt.ink2, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.weight(1f))
                TextAction(tr("dt_cal_now"), app.calendar::importNowAsync, enabled = status.enabled && !status.running)
            }
            if (status.unsupported.isNotEmpty()) {
                Text(
                    tr("dt_cal_unsupported", status.unsupported.joinToString(", ")),
                    color = wt.neg, fontSize = 12.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                )
            }
        }
        Hint(tr("dt_cal_hint"))
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, bg: Color, fg: Color) {
    Box(Modifier.size(36.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
    }
}
