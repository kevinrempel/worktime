package com.kevinrempel.worktime.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Undo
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtSigned
import com.kevinrempel.worktime.fmtTime
import com.kevinrempel.worktime.nfc.NfcStatus
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun TodayScreen(vm: MainViewModel, onOpenDay: (LocalDate) -> Unit) {
    val snap by vm.snapshot.collectAsState()
    val now by vm.now.collectAsState()
    val ctx = LocalContext.current
    val today = LocalDate.now()
    val headerDate = rememberFmt(R.string.fmt_day_long)
    val s = snap
    if (s == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val open = s.openSession
    val openPlace = open?.let { s.placeOf(it) }
    val back = s.returnPlace
    val ob = s.openBreak
    val worked = s.workedOn(today, now)
    val target = s.targetOn(today)
    val left = target - worked
    val hour = LocalTime.now().hour
    var reportSick by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().imePadding().verticalScroll(rememberScrollState()),
    ) {
        // ---- Greeting ----
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp)) {
            Text(
                stringResource(when { hour < 12 -> R.string.greet_morning; hour < 18 -> R.string.greet_afternoon; else -> R.string.greet_evening }),
                fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Medium, color = wt.ink,
            )
            Text(
                headerDate.format(today) + (s.holiday(today)?.let { " · " + ctx.holidayName(it) } ?: ""),
                fontSize = 15.sp, color = wt.ink2,
            )
        }

        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            NfcWarning(vm.nfcStatus)

            // ---- Status card ----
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
                            ob != null -> stringResource(R.string.status_on_break, fmtTime(ob.startTime))
                            openPlace != null && back != null ->
                                stringResource(R.string.status_side_trip, openPlace.label(), fmtTime(open.startTime), back.label())
                            openPlace != null -> stringResource(R.string.status_at_since, openPlace.label(), fmtTime(open.startTime))
                            else -> stringResource(R.string.status_signed_out)
                        },
                        color = fg, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                    )
                }
                Box(Modifier.size(190.dp), contentAlignment = Alignment.Center) {
                    ProgressRing(
                        segments = s.sessionsOn(today).map { RingSegment(s.worked(it, now), s.placeOf(it).solid()) },
                        target = target, track = wt.track, modifier = Modifier.fillMaxSize(),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(fmtDur(worked), fontSize = 46.sp, lineHeight = 52.sp, fontWeight = FontWeight.Bold, color = fg)
                        Text(
                            when {
                                s.dayType(today) == DayType.OVERTIME_OFF && worked == 0L -> ctx.typeLabel(s, today)
                                target > 0 -> stringResource(R.string.of_h, fmtDur(target))
                                s.dayType(today) != DayType.WORK -> ctx.typeLabel(s, today)
                                else -> stringResource(R.string.no_target_today)
                            },
                            fontSize = 14.sp, color = fg.copy(alpha = .8f),
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val finish = if (open != null && ob == null && left > 0) fmtTime(now + left) else null
                    Fact(
                        if (target > 0) (if (left > 0) fmtDur(left) else fmtSigned(-left)) else if (worked > 0) fmtSigned(worked) else "–",
                        stringResource(if (left > 0) R.string.fact_to_go else R.string.fact_overtime), fg, Modifier.weight(1f),
                    )
                    Fact(
                        finish ?: if (target in 1..worked) stringResource(R.string.fact_done) else "–",
                        stringResource(if (finish != null) R.string.fact_done_at else if (ob != null) R.string.fact_after_break else R.string.fact_finish),
                        fg, Modifier.weight(1f),
                    )
                    Fact(fmtDur(s.breakOn(today, now)), stringResource(R.string.fact_break), fg, Modifier.weight(1f))
                }
            }

            // ---- Buttons ----
            if (open != null && openPlace != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(stringResource(R.string.sign_out), vm::signOut, wt.accent, wt.onAccent, Modifier.weight(1f), Icons.AutoMirrored.Filled.Logout)
                    PillButton(
                        stringResource(if (ob != null) R.string.end_break else R.string.start_break),
                        { if (ob != null) vm.endBreak() else vm.startBreak() },
                        wt.butter, wt.onButter, Modifier.weight(1f),
                        if (ob != null) Icons.Filled.PlayArrow else Icons.Filled.Coffee,
                    )
                }
                // Switch row: scrolls sideways, so any number of places fits.
                val others = s.activePlaces.filter { it.id != openPlace.id && it.id != back?.id }
                if (back != null || others.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // During a side trip, going back = the side-trip place's own rule (like scanning its tag again).
                        if (back != null) PillButton(
                            stringResource(R.string.back_to, back.label()), { vm.signIn(openPlace) },
                            back.tint(), back.onTint(), icon = Icons.AutoMirrored.Filled.Undo, height = 44.dp, padding = 14.dp,
                        )
                        others.forEach { o ->
                            PillButton(o.label(), { vm.signIn(o) }, o.tint(), o.onTint(), icon = o.iconVector, height = 44.dp, padding = 14.dp)
                        }
                    }
                }
            } else {
                val places = s.activePlaces
                if (places.size <= 3) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        places.forEach { p ->
                            PillButton(stringResource(R.string.sign_in), { vm.signIn(p) }, p.tint(), p.onTint(), Modifier.weight(1f), p.iconVector, sub = p.label(), padding = 10.dp)
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        places.forEach { p ->
                            PillButton(stringResource(R.string.sign_in), { vm.signIn(p) }, p.tint(), p.onTint(), icon = p.iconVector, sub = p.label(), padding = 14.dp)
                        }
                    }
                }
            }
            if (vm.nfcStatus == NfcStatus.OK) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Nfc, null, tint = wt.ink2, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            s.tags.isEmpty() -> stringResource(R.string.hint_no_tags)
                            openPlace != null && back != null -> stringResource(R.string.hint_side_trip, openPlace.label(), back.label())
                            open != null -> stringResource(R.string.hint_signed_in)
                            else -> stringResource(R.string.hint_signed_out)
                        },
                        color = wt.ink2, fontSize = 13.5.sp, textAlign = TextAlign.Center,
                    )
                }
            }

            // ---- Sick leave ----
            SickLeaveRow(vm, s.settings.sickLeave) { reportSick = true }
            if (reportSick) SickLeaveSheet(vm, s.settings) { reportSick = false }

            // ---- Timeline ----
            Timeline(s, today, now, onEdit = { onOpenDay(today) })

            // ---- What I did ----
            WtCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(stringResource(R.string.what_i_did), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    TasksEditor(today, s, now, { vm.setTasks(today, it) })
                }
            }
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

private data class TlEvent(val t: Long, val color: Color, val title: String, val sub: String, val dur: String = "", val now: Boolean = false)

private const val SWITCH_WINDOW_MS = 2 * 60 * 60_000L

@Composable
private fun Timeline(s: Snapshot, today: LocalDate, now: Long, onEdit: () -> Unit) {
    val ctx = LocalContext.current
    val sessions = s.sessionsOn(today)
    val events = mutableListOf<TlEvent>()
    sessions.forEachIndexed { k, se ->
        val place = s.placeOf(se)
        val name = ctx.placeName(place)
        val prev = sessions.getOrNull(k - 1)
        val next = sessions.getOrNull(k + 1)
        val switched = prev?.endTime != null && prev.placeId != se.placeId && se.startTime - prev.endTime < SWITCH_WINDOW_MS
        val tag = ctx.getString(R.string.tl_tag, ctx.tagName(s, se.tagIn))
        val title = when {
            se.returnPlaceId != null -> ctx.getString(R.string.tl_side_trip, name)
            switched && prev.returnPlaceId == se.placeId -> ctx.getString(R.string.tl_back_at, name)
            switched -> ctx.getString(R.string.tl_switched_to, name)
            else -> ctx.getString(R.string.tl_signed_in, name)
        }
        val sub = if (se.returnPlaceId != null && prev != null && prev.placeId == se.returnPlaceId)
            tag + " · " + ctx.getString(R.string.tl_before, ctx.placeName(s.placeOf(prev)), fmtDur(s.worked(prev, now)))
        else tag
        events += TlEvent(se.startTime, place.solid(), title, sub)
        s.breaksOf(se).forEach { b ->
            events += TlEvent(
                b.startTime, wt.breakDot, ctx.getString(if (b.endTime != null) R.string.tl_break else R.string.tl_on_break),
                b.endTime?.let { ctx.getString(R.string.tl_until, fmtTime(it)) } ?: ctx.getString(R.string.tl_running), fmtDur((b.endTime ?: now) - b.startTime),
            )
        }
        val end = se.endTime
        if (end != null) {
            val leads = next != null && next.placeId != se.placeId && next.startTime - end < SWITCH_WINDOW_MS
            // A side trip that is followed by its return only shows the return, not "Left Meeting".
            if (!(leads && next!!.placeId == se.returnPlaceId)) {
                events += TlEvent(end, place.solid(), ctx.getString(if (leads) R.string.tl_left else R.string.tl_signed_out, name), "$name ${fmtDur(s.worked(se, now))} h")
            }
            if (leads && next!!.startTime > end) {
                events += TlEvent(end + 1, wt.travel, ctx.getString(R.string.tl_travel_to, ctx.placeName(s.placeOf(next))), ctx.getString(R.string.tl_not_counted), fmtDur(next.startTime - end))
            }
        } else {
            val onBreak = s.openBreak != null
            events += TlEvent(
                now, place.solid(), if (onBreak) ctx.getString(R.string.tl_paused) else ctx.getString(R.string.tl_working, name),
                ctx.getString(R.string.now), fmtDur(s.worked(se, now)), now = true,
            )
        }
    }
    events.sortBy { it.t }
    val perPlace = s.byPlace(listOf(today), now).filterValues { it > 0 }

    WtCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.tab_today), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    if (perPlace.isNotEmpty()) Text(perPlace.entries.joinToString(" · ") { "${ctx.placeName(it.key)} ${fmtDur(it.value)} h" }, color = wt.ink2, fontSize = 12.sp)
                }
                TextAction(stringResource(R.string.edit), onEdit)
            }
            if (events.isEmpty()) Text(stringResource(R.string.tl_nothing), color = wt.ink2, modifier = Modifier.padding(vertical = 6.dp))
            val lineColor = wt.line
            val cardColor = wt.card
            events.forEachIndexed { i, e ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    Text(if (e.now) stringResource(R.string.now) else fmtTime(e.t), color = wt.ink, fontWeight = FontWeight.Medium, fontSize = 14.sp,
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
            Text(stringResource(if (status == NfcStatus.DISABLED) R.string.nfc_off_title else R.string.nfc_none_title), color = wt.onErr, fontWeight = FontWeight.Medium)
            Text(
                stringResource(if (status == NfcStatus.DISABLED) R.string.nfc_off_text else R.string.nfc_none_text),
                color = wt.onErr, fontSize = 12.sp,
            )
        }
        if (status == NfcStatus.DISABLED) TextAction(stringResource(R.string.nfc_turn_on), { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }, color = wt.onErr)
    }
}
