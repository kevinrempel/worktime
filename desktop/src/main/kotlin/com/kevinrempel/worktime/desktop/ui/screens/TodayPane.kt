package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.ui.Navigator
import com.kevinrempel.worktime.desktop.ui.PaneScaffold
import com.kevinrempel.worktime.desktop.ui.WidthAware
import com.kevinrempel.worktime.desktop.ui.PillButton
import com.kevinrempel.worktime.desktop.ui.ProgressRing
import com.kevinrempel.worktime.desktop.ui.RingSegment
import com.kevinrempel.worktime.desktop.ui.TaskPoints
import com.kevinrempel.worktime.desktop.ui.TextAction
import com.kevinrempel.worktime.desktop.ui.WtCard
import com.kevinrempel.worktime.desktop.ui.dateFmt
import com.kevinrempel.worktime.desktop.ui.holidayName
import com.kevinrempel.worktime.desktop.ui.label
import com.kevinrempel.worktime.desktop.ui.placeName
import com.kevinrempel.worktime.desktop.ui.tagName
import com.kevinrempel.worktime.desktop.ui.typeLabel
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtSigned
import com.kevinrempel.worktime.fmtTime
import com.kevinrempel.worktime.ui.iconVector
import com.kevinrempel.worktime.ui.onTint
import com.kevinrempel.worktime.ui.solid
import com.kevinrempel.worktime.ui.tint
import com.kevinrempel.worktime.ui.wt
import java.time.LocalDate
import java.time.LocalTime

/** The Today view: status, progress ring and buttons on the left; timeline, What I did and balance on the right. */
@Composable
fun TodayPane(app: DesktopApp, nav: Navigator) {
    val snap by app.snapshot.collectAsState()
    val now by app.now.collectAsState()
    val s = snap ?: return
    val today = LocalDate.now()
    val hour = LocalTime.now().hour
    val greeting = tr(when { hour < 12 -> "greet_morning"; hour < 18 -> "greet_afternoon"; else -> "greet_evening" })
    val date = dateFmt("fmt_day_long").format(today) + (s.holiday(today)?.let { " · " + holidayName(it) } ?: "")

    PaneScaffold(greeting) {
        Text(date, fontSize = 15.sp, color = wt.ink2)
        WidthAware { wide ->
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(5f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatusCard(s, today, now)
                        Buttons(app, s)
                        SickRow(app, nav)
                        WeekTiles(s, today)
                    }
                    Column(Modifier.weight(6f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Timeline(s, today, now) { nav.openDay(today) }
                        WhatIDid(s, today) { nav.openDay(today) }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatusCard(s, today, now)
                    Buttons(app, s)
                    SickRow(app, nav)
                    Timeline(s, today, now) { nav.openDay(today) }
                    WhatIDid(s, today) { nav.openDay(today) }
                    WeekTiles(s, today)
                }
            }
        }
    }
}

@Composable
private fun StatusCard(s: Snapshot, today: LocalDate, now: Long) {
    val open = s.openSession
    val openPlace = open?.let { s.placeOf(it) }
    val back = s.returnPlace
    val ob = s.openBreak
    val worked = s.workedOn(today, now)
    val target = s.targetOn(today)
    val left = target - worked
    val (g1, g2, fg) = when {
        ob != null -> Triple(wt.butter, wt.home, wt.onButter)
        openPlace != null -> Triple(openPlace.tint(), wt.lav, openPlace.onTint())
        else -> Triple(wt.grey, wt.lav, wt.onLav)
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(listOf(g1, g2)))
            .padding(horizontal = 18.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(16.dp)).background(wt.track).padding(start = 8.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                when { ob != null -> Icons.Filled.Coffee; openPlace != null -> openPlace.iconVector; else -> Icons.AutoMirrored.Filled.Logout },
                null, tint = fg, modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                when {
                    ob != null -> tr("status_on_break", fmtTime(ob.startTime))
                    openPlace != null && back != null -> tr("status_side_trip", openPlace.label, fmtTime(open.startTime), back.label)
                    openPlace != null -> tr("status_at_since", openPlace.label, fmtTime(open.startTime))
                    else -> tr("status_signed_out")
                },
                color = fg, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1,
            )
        }
        Box(Modifier.size(200.dp), contentAlignment = Alignment.Center) {
            ProgressRing(
                segments = s.sessionsOn(today).map { RingSegment(s.worked(it, now), s.placeOf(it).solid()) },
                target = target, track = wt.track, modifier = Modifier.fillMaxSize(),
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(fmtDur(worked), fontSize = 46.sp, lineHeight = 52.sp, fontWeight = FontWeight.Bold, color = fg)
                Text(
                    when {
                        s.dayType(today) == DayType.OVERTIME_OFF && worked == 0L -> typeLabel(s, today)
                        target > 0 -> tr("of_h", fmtDur(target))
                        s.dayType(today) != DayType.WORK -> typeLabel(s, today)
                        else -> tr("no_target_today")
                    },
                    fontSize = 14.sp, color = fg.copy(alpha = .8f),
                )
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val finish = if (open != null && ob == null && left > 0) fmtTime(now + left) else null
            Fact(
                if (target > 0) (if (left > 0) fmtDur(left) else fmtSigned(-left)) else if (worked > 0) fmtSigned(worked) else "–",
                tr(if (left > 0) "fact_to_go" else "fact_overtime"), fg, Modifier.weight(1f),
            )
            Fact(
                finish ?: if (target in 1..worked) tr("fact_done") else "–",
                tr(if (finish != null) "fact_done_at" else if (ob != null) "fact_after_break" else "fact_finish"),
                fg, Modifier.weight(1f),
            )
            Fact(fmtDur(s.breakOn(today, now)), tr("fact_break"), fg, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Fact(value: String, label: String, fg: Color, modifier: Modifier) {
    Column(
        modifier.fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(wt.track).padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, color = fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(label, color = fg.copy(alpha = .8f), fontSize = 11.5.sp)
    }
}

/** Sign in per place, sign out, break, and (while signed in) switching to another place or back from a side trip. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Buttons(app: DesktopApp, s: Snapshot) {
    val open = s.openSession
    val openPlace = open?.let { s.placeOf(it) }
    val back = s.returnPlace
    val ob = s.openBreak
    if (open != null && openPlace != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(tr("sign_out"), app::signOut, wt.accent, wt.onAccent, Modifier.weight(1f), Icons.AutoMirrored.Filled.Logout)
            PillButton(
                tr(if (ob != null) "end_break" else "start_break"),
                { if (ob != null) app.endBreak() else app.startBreak() },
                wt.butter, wt.onButter, Modifier.weight(1f),
                if (ob != null) Icons.Filled.PlayArrow else Icons.Filled.Coffee,
            )
        }
        val others = s.activePlaces.filter { it.id != openPlace.id && it.id != back?.id }
        if (back != null || others.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // During a side trip, going back = the side-trip place's own rule (like scanning its tag again).
                if (back != null) PillButton(
                    tr("back_to", back.label), { app.signIn(openPlace) },
                    back.tint(), back.onTint(), icon = Icons.AutoMirrored.Filled.Undo, height = 44.dp, padding = 14.dp,
                )
                others.forEach { o ->
                    PillButton(o.label, { app.signIn(o) }, o.tint(), o.onTint(), icon = o.iconVector, height = 44.dp, padding = 14.dp)
                }
            }
        }
    } else {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            s.activePlaces.forEach { p ->
                PillButton(tr("sign_in"), { app.signIn(p) }, p.tint(), p.onTint(), icon = p.iconVector, sub = p.label, padding = 14.dp)
            }
        }
    }
}

@Composable
private fun WhatIDid(s: Snapshot, today: LocalDate, onEdit: () -> Unit) {
    val points = s.tasksOn(today)
    WtCard(Modifier.fillMaxWidth(), onClick = onEdit) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("what_i_did"), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                TextAction(tr("edit"), onEdit)
            }
            if (points.isEmpty()) Text(tr("no_notes"), color = wt.ink2, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp))
            else TaskPoints(points, s, Modifier.padding(top = 4.dp))
        }
    }
}

private data class TlEvent(val t: Long, val color: Color, val title: String, val sub: String, val dur: String = "", val now: Boolean = false)

private const val SWITCH_WINDOW_MS = 2 * 60 * 60_000L

@Composable
private fun Timeline(s: Snapshot, today: LocalDate, now: Long, onEdit: () -> Unit) {
    val sessions = s.sessionsOn(today)
    val events = mutableListOf<TlEvent>()
    sessions.forEachIndexed { k, se ->
        val place = s.placeOf(se)
        val name = placeName(place)
        val prev = sessions.getOrNull(k - 1)
        val next = sessions.getOrNull(k + 1)
        val switched = prev?.endTime != null && prev.placeId != se.placeId && se.startTime - prev.endTime < SWITCH_WINDOW_MS
        val tag = tr("tl_tag", tagName(s, se.tagIn))
        val title = when {
            se.returnPlaceId != null -> tr("tl_side_trip", name)
            switched && prev.returnPlaceId == se.placeId -> tr("tl_back_at", name)
            switched -> tr("tl_switched_to", name)
            else -> tr("tl_signed_in", name)
        }
        val sub = if (se.returnPlaceId != null && prev != null && prev.placeId == se.returnPlaceId)
            tag + " · " + tr("tl_before", placeName(s.placeOf(prev)), fmtDur(s.worked(prev, now)))
        else tag
        events += TlEvent(se.startTime, place.solid(), title, sub)
        s.breaksOf(se).forEach { b ->
            events += TlEvent(
                b.startTime, wt.breakDot, tr(if (b.endTime != null) "tl_break" else "tl_on_break"),
                b.endTime?.let { tr("tl_until", fmtTime(it)) } ?: tr("tl_running"), fmtDur((b.endTime ?: now) - b.startTime),
            )
        }
        val end = se.endTime
        if (end != null) {
            val leads = next != null && next.placeId != se.placeId && next.startTime - end < SWITCH_WINDOW_MS
            // A side trip that is followed by its return only shows the return, not "Left Meeting".
            if (!(leads && next!!.placeId == se.returnPlaceId)) {
                events += TlEvent(end, place.solid(), tr(if (leads) "tl_left" else "tl_signed_out", name), "$name ${fmtDur(s.worked(se, now))} h")
            }
            if (leads && next!!.startTime > end) {
                events += TlEvent(end + 1, wt.travel, tr("tl_travel_to", placeName(s.placeOf(next))), tr("tl_not_counted"), fmtDur(next.startTime - end))
            }
        } else {
            val onBreak = s.openBreak != null
            events += TlEvent(
                now, place.solid(), if (onBreak) tr("tl_paused") else tr("tl_working", name),
                tr("now"), fmtDur(s.worked(se, now)), now = true,
            )
        }
    }
    events.sortBy { it.t }
    val perPlace = s.byPlace(listOf(today), now).filterValues { it > 0 }

    WtCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("tab_today"), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    if (perPlace.isNotEmpty()) Text(perPlace.entries.joinToString(" · ") { "${placeName(it.key)} ${fmtDur(it.value)} h" }, color = wt.ink2, fontSize = 12.sp)
                }
                TextAction(tr("edit"), onEdit)
            }
            if (events.isEmpty()) Text(tr("tl_nothing"), color = wt.ink2, modifier = Modifier.padding(vertical = 6.dp))
            val lineColor = wt.line
            val cardColor = wt.card
            events.forEachIndexed { i, e ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    Text(
                        if (e.now) tr("now") else fmtTime(e.t), color = wt.ink, fontWeight = FontWeight.Medium, fontSize = 14.sp,
                        modifier = Modifier.width(46.dp).padding(top = 7.dp),
                    )
                    Box(Modifier.width(18.dp).fillMaxHeight()) {
                        Canvas(Modifier.fillMaxSize()) {
                            val cx = size.width / 2
                            val cy = 14.dp.toPx()
                            if (i < events.lastIndex) drawLine(lineColor, Offset(cx, cy), Offset(cx, size.height + 2.dp.toPx()), 2.dp.toPx())
                            drawCircle(cardColor, 9.dp.toPx(), Offset(cx, cy))
                            drawCircle(e.color, 6.dp.toPx(), Offset(cx, cy))
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        Text(e.title, color = wt.ink, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                        Text(e.sub, color = wt.ink2, fontSize = 12.sp)
                    }
                    Text(e.dur, color = wt.ink2, fontSize = 14.sp, modifier = Modifier.padding(top = 7.dp))
                }
            }
        }
    }
}
