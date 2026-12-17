package com.kevinrempel.worktime.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtSigned
import com.kevinrempel.worktime.fmtTime
import com.kevinrempel.worktime.nfc.NfcStatus
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val headerDate = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)
private val shortDate = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

@Composable
fun TodayScreen(vm: MainViewModel, onOpenDay: (LocalDate) -> Unit) {
    val snap by vm.snapshot.collectAsState()
    val now by vm.now.collectAsState()
    val today = LocalDate.now()
    val s = snap
    if (s == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val open = s.openSession
    val ob = s.openBreak
    val worked = s.workedOn(today, now)
    val target = s.targetOn(today)
    val left = target - worked
    val weekDays = (0L..6L).map { today.with(DayOfWeek.MONDAY).plusDays(it) }
    val weekWorked = weekDays.sumOf { s.workedOn(it, now) }
    val weekTarget = weekDays.sumOf { s.targetOn(it) }
    val weekPlaces = s.byPlace(weekDays, now)
    val balance = remember(s, today) { s.balanceUntil(today.minusDays(1), System.currentTimeMillis()) }
    val next = s.nextHoliday(today)
    val hour = LocalTime.now().hour

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()),
    ) {
        // ---- Greeting ----
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp)) {
            Text(
                when { hour < 12 -> "Good morning"; hour < 18 -> "Good afternoon"; else -> "Good evening" },
                fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Medium, color = wt.ink,
            )
            Text(
                headerDate.format(today) + (s.holidayName(today)?.let { " · $it" } ?: ""),
                fontSize = 15.sp, color = wt.ink2,
            )
        }

        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            NfcWarning(vm.nfcStatus)

            // ---- Status card ----
            val (g1, g2, fg) = when {
                ob != null -> Triple(wt.butter, wt.home, wt.onButter)
                open != null && open.place == Place.HOME -> Triple(wt.home, wt.rose, wt.onHome)
                open != null && open.place == Place.LAB -> Triple(wt.lab, wt.lav, wt.onLab)
                open != null -> Triple(wt.office, wt.lav, wt.onOffice)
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
                        when { ob != null -> Icons.Filled.Coffee; open != null -> open.place.icon; else -> Icons.AutoMirrored.Filled.Logout },
                        null, tint = fg, modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            ob != null -> "On break since ${fmtTime(ob.startTime)}"
                            open != null -> "${open.place.label} since ${fmtTime(open.startTime)}"
                            else -> "Signed out"
                        },
                        color = fg, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    )
                }
                Box(Modifier.size(190.dp), contentAlignment = Alignment.Center) {
                    ProgressRing(
                        segments = s.sessionsOn(today).map { RingSegment(s.worked(it, now), it.place.solid()) },
                        target = target, track = wt.track, modifier = Modifier.fillMaxSize(),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(fmtDur(worked), fontSize = 46.sp, lineHeight = 52.sp, fontWeight = FontWeight.Bold, color = fg)
                        Text(
                            when {
                                target > 0 -> "of ${fmtDur(target)} h"
                                s.dayType(today) != DayType.WORK -> s.typeLabel(today)
                                else -> "no target today"
                            },
                            fontSize = 14.sp, color = fg.copy(alpha = .8f),
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val finish = if (open != null && ob == null && left > 0) fmtTime(now + left) else null
                    Fact(if (target > 0) (if (left > 0) fmtDur(left) else fmtSigned(-left)) else "–", if (left > 0) "to go" else "over target", fg, Modifier.weight(1f))
                    Fact(finish ?: if (target in 1..worked) "done" else "–", if (finish != null) "done at" else if (ob != null) "after break" else "finish", fg, Modifier.weight(1f))
                    Fact(fmtDur(s.breakOn(today, now)), "break", fg, Modifier.weight(1f))
                }
            }

            // ---- Buttons ----
            if (open != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("Sign out", vm::signOut, wt.accent, wt.onAccent, Modifier.weight(1f), Icons.AutoMirrored.Filled.Logout)
                    PillButton(
                        if (ob != null) "End break" else "Start break",
                        { if (ob != null) vm.endBreak() else vm.startBreak() },
                        wt.butter, wt.onButter, Modifier.weight(1f),
                        if (ob != null) Icons.Filled.PlayArrow else Icons.Filled.Coffee,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    open.place.others.forEach { o ->
                        PillButton("Switch to ${o.short}", { vm.signIn(o) }, o.tint(), o.onTint(), Modifier.weight(1f), o.icon, height = 44.dp, padding = 10.dp)
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Place.entries.forEach { p ->
                        PillButton("Sign in", { vm.signIn(p) }, p.tint(), p.onTint(), Modifier.weight(1f), p.icon, sub = p.short, padding = 10.dp)
                    }
                }
            }
            if (vm.nfcStatus == NfcStatus.OK) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Nfc, null, tint = wt.ink2, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            s.tags.isEmpty() -> "No tags yet: add one in the Tags tab"
                            open != null -> "Same place's tag signs you out, another place's tag switches"
                            else -> "Hold a tag to the phone to sign in"
                        },
                        color = wt.ink2, fontSize = 13.5.sp, textAlign = TextAlign.Center,
                    )
                }
            }

            // ---- Week ----
            WtCard {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("This week", color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(fmtDur(weekWorked), fontSize = 20.sp, fontWeight = FontWeight.Medium, color = wt.ink)
                                Text("  of ${fmtDur(weekTarget)} h", fontSize = 14.sp, color = wt.ink2, modifier = Modifier.padding(bottom = 2.dp))
                            }
                        }
                        Text(fmtSigned(weekWorked - weekTarget), color = diffColor(weekWorked - weekTarget), fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.height(12.dp))
                    WeekBars(s, weekDays, today, now, onOpenDay)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Place.entries.filter { it != Place.LAB || weekPlaces.getValue(it) > 0 || s.tags.any { t -> t.place == it } }.forEach { p ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(p.solid()))
                                Spacer(Modifier.width(6.dp))
                                Text("${p.short} ", fontSize = 12.sp, color = wt.ink2)
                                Text(fmtDur(weekPlaces.getValue(p)), fontSize = 12.sp, color = wt.ink, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }

            // ---- Tiles ----
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile("Overtime", fmtSigned(balance), "until yesterday", wt.lav, wt.onLav, Modifier.weight(1f).fillMaxHeight(), Icons.AutoMirrored.Filled.TrendingUp)
                Tile(
                    "Next holiday", next?.second ?: "–",
                    next?.let { "${shortDate.format(it.first)} · in ${ChronoUnit.DAYS.between(today, it.first)} days" },
                    wt.rose, wt.onRose, Modifier.weight(1f).fillMaxHeight(), Icons.Filled.Celebration, valueSize = 18,
                )
            }

            // ---- Timeline ----
            Timeline(s, today, now, onEdit = { onOpenDay(today) })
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

/** Mon–Sun bars, stacked by entry in the color of its place, with a dashed tick at the target. */
@Composable
private fun WeekBars(s: Snapshot, days: List<LocalDate>, today: LocalDate, now: Long, onOpenDay: (LocalDate) -> Unit) {
    val maxV = maxOf(480 * 60_000L, days.maxOf { s.workedOn(it, now) }, days.maxOf { s.targetOn(it) })
    val ink2 = wt.ink2
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        days.forEach { d ->
            val segs = s.sessionsOn(d).map { s.worked(it, now) to it.place.solid() }.filter { it.first > 0 }
            val t = s.targetOn(d)
            val type = s.dayType(d)
            Column(Modifier.weight(1f).clickable { onOpenDay(d) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(70.dp), contentAlignment = Alignment.BottomCenter) {
                    Canvas(Modifier.fillMaxSize()) {
                        val bw = 22.dp.toPx()
                        val x = (size.width - bw) / 2
                        var bottom = size.height
                        segs.forEachIndexed { i, (w, c) ->
                            val h = w.toFloat() / maxV * size.height - if (i > 0) 2.dp.toPx() else 0f
                            if (h <= 0.5f) return@forEachIndexed
                            if (i > 0) bottom -= 2.dp.toPx()
                            drawRoundRect(c, Offset(x, bottom - h), Size(bw, h), CornerRadius(6.dp.toPx()))
                            bottom -= h
                        }
                        if (t > 0) {
                            val y = size.height - t.toFloat() / maxV * size.height
                            drawLine(ink2.copy(alpha = .6f), Offset(3.dp.toPx(), y), Offset(size.width - 3.dp.toPx(), y), 1.5.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f)))
                        }
                    }
                    if (segs.isEmpty() && type != DayType.WORK) {
                        val (bg, fg) = dayTypeColors(type)
                        Text(type.label.take(1), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = fg,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 5.dp, vertical = 1.dp))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(if (d == today) wt.accent else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH).take(2),
                        fontSize = 12.5.sp, color = if (d == today) wt.onAccent else wt.ink2,
                        fontWeight = if (d == today) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
fun dayTypeColors(type: DayType): Pair<Color, Color> = when (type) {
    DayType.VACATION -> wt.butter to wt.onButter
    DayType.SICK -> wt.grey to wt.onGrey
    DayType.HOLIDAY -> wt.rose to wt.onRose
    DayType.WORK -> wt.card2 to wt.ink
}

private data class TlEvent(val t: Long, val color: Color, val title: String, val sub: String, val dur: String = "", val now: Boolean = false)

private const val SWITCH_WINDOW_MS = 2 * 60 * 60_000L

@Composable
private fun Timeline(s: Snapshot, today: LocalDate, now: Long, onEdit: () -> Unit) {
    val sessions = s.sessionsOn(today)
    val events = mutableListOf<TlEvent>()
    sessions.forEachIndexed { k, se ->
        val prev = sessions.getOrNull(k - 1)
        val next = sessions.getOrNull(k + 1)
        val switched = prev?.endTime != null && prev.place != se.place && se.startTime - prev.endTime < SWITCH_WINDOW_MS
        events += TlEvent(se.startTime, se.place.solid(),
            if (switched) "Switched to ${se.place.label}" else "Signed in · ${se.place.label}", "tag “${s.tagName(se.tagIn)}”")
        s.breaksOf(se).forEach { b ->
            events += TlEvent(b.startTime, wt.breakDot, if (b.endTime != null) "Break" else "On break",
                b.endTime?.let { "until ${fmtTime(it)}" } ?: "running", fmtDur((b.endTime ?: now) - b.startTime))
        }
        val end = se.endTime
        if (end != null) {
            val leads = next != null && next.place != se.place && next.startTime - end < SWITCH_WINDOW_MS
            events += TlEvent(end, se.place.solid(), if (leads) "Left ${se.place.label}" else "Signed out", "${se.place.label} ${fmtDur(s.worked(se, now))} h")
            if (leads && next!!.startTime > end) {
                events += TlEvent(end + 1, wt.travel, "Travel to ${next.place.label}", "not counted", fmtDur(next.startTime - end))
            }
        } else {
            val onBreak = s.openBreak != null
            events += TlEvent(now, se.place.solid(), if (onBreak) "Paused" else "Working · ${se.place.label}", "now", fmtDur(s.worked(se, now)), now = true)
        }
    }
    events.sortBy { it.t }
    val perPlace = s.byPlace(listOf(today), now).filterValues { it > 0 }

    WtCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Today", color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    if (perPlace.isNotEmpty()) Text(perPlace.entries.joinToString(" · ") { "${it.key.label} ${fmtDur(it.value)} h" }, color = wt.ink2, fontSize = 12.sp)
                }
                TextAction("Edit", onEdit)
            }
            if (events.isEmpty()) Text("Nothing yet today.", color = wt.ink2, modifier = Modifier.padding(vertical = 6.dp))
            val lineColor = wt.line
            val cardColor = wt.card
            events.forEachIndexed { i, e ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    Text(if (e.now) "now" else fmtTime(e.t), color = wt.ink, fontWeight = FontWeight.Medium, fontSize = 14.sp,
                        modifier = Modifier.width(46.dp).padding(top = 7.dp))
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

@Composable
private fun NfcWarning(status: NfcStatus) {
    if (status == NfcStatus.OK) return
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(wt.errBg).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Warning, null, tint = wt.onErr)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(if (status == NfcStatus.DISABLED) "NFC is turned off" else "This phone has no NFC", color = wt.onErr, fontWeight = FontWeight.Medium)
            Text(
                if (status == NfcStatus.DISABLED) "Turn it on to sign in and out with tags." else "You can still sign in and out with the buttons.",
                color = wt.onErr, fontSize = 12.sp,
            )
        }
        if (status == NfcStatus.DISABLED) TextAction("Turn on", { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }, color = wt.onErr)
    }
}
