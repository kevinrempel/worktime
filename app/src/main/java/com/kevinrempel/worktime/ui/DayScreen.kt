package com.kevinrempel.worktime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.BreakEntry
import com.kevinrempel.worktime.data.DayType
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.data.TimeCalc
import com.kevinrempel.worktime.data.WorkSession
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtSigned
import com.kevinrempel.worktime.fmtTime
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayScreen(vm: MainViewModel, date: LocalDate, onBack: () -> Unit) {
    val snap by vm.snapshot.collectAsState()
    val now by vm.now.collectAsState()
    var pick by remember { mutableStateOf<TimePick?>(null) }
    var confirmDelete by remember { mutableStateOf<WorkSession?>(null) }
    val ctx = LocalContext.current
    val titleFmt = rememberFmt(R.string.fmt_day_title)

    Scaffold(
        containerColor = wt.bg,
        topBar = {
            TopAppBar(
                title = { Text(titleFmt.format(date), fontWeight = FontWeight.Medium) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = wt.bg, scrolledContainerColor = wt.bg),
            )
        },
    ) { inner ->
        val s = snap ?: return@Scaffold
        val sessions = s.sessionsOn(date)
        val type = s.dayType(date)
        val worked = s.workedOn(date, now)
        val target = s.targetOn(date)
        val holiday = s.holiday(date)
        val bp = s.byPlace(listOf(date), now).filterValues { it > 0 }

        LazyColumn(
            modifier = Modifier.imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = inner.calculateTopPadding() + 4.dp, bottom = inner.calculateBottomPadding() + 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (holiday != null) item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(wt.rose).padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Celebration, null, tint = wt.onRose, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        stringResource(R.string.day_holiday_banner, ctx.holidayName(holiday), ctx.stateName(s.settings.holidayState)) +
                            if (type == DayType.WORK) " " + stringResource(R.string.day_holiday_marked_work) else "",
                        color = wt.onRose, fontSize = 13.5.sp,
                    )
                }
            }
            item {
                val choices = buildList {
                    add(DayType.WORK); add(DayType.VACATION)
                    if (s.settings.overtimeOffDays || type == DayType.OVERTIME_OFF) add(DayType.OVERTIME_OFF)
                    add(DayType.SICK); add(DayType.HOLIDAY)
                    if (s.settings.companyDaysOff || type == DayType.COMPANY) add(DayType.COMPANY)
                }
                if (choices.size > 4) {
                    // Five or more choices don't fit one row: pills that wrap, each in its type's color.
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        choices.forEach { t ->
                            val sel = t == type
                            val (bg, fg) = if (t == DayType.WORK) wt.office to wt.onOffice else dayTypeColors(t)
                            Box(
                                Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(if (sel) bg else wt.card)
                                    .clickable { vm.setDayType(date, t) }.padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) { Text(ctx.dayTypeLabel(t), color = if (sel) fg else wt.ink2, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
                        }
                    }
                } else PillSelector(choices, type, { vm.setDayType(date, it) }, { ctx.dayTypeLabel(it) })
            }
            item {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile(stringResource(R.string.day_worked), fmtDur(worked), stringResource(R.string.day_break, fmtDur(s.breakOn(date, now))), wt.card, wt.ink, Modifier.weight(1f).fillMaxHeight())
                    Tile(stringResource(R.string.day_target), fmtDur(target),
                        if (!type.hasTarget) stringResource(R.string.day_off) else date.dayOfWeek.getDisplayName(TextStyle.FULL, ctx.locale),
                        wt.card, wt.ink, Modifier.weight(1f).fillMaxHeight())
                    Tile(stringResource(R.string.day_difference), fmtSigned(worked - target), null, wt.lav, wt.onLav, Modifier.weight(1f).fillMaxHeight())
                }
            }
            // A day off paid with overtime: show what it costs.
            if (type == DayType.OVERTIME_OFF && target > 0) item {
                val today = LocalDate.now()
                val before = s.balanceUntil(minOf(date, today).minusDays(1), now)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(wt.lav).padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Icon(Icons.Filled.Schedule, null, tint = wt.onLav, modifier = Modifier.padding(top = 2.dp).size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(stringResource(R.string.day_paid_overtime, fmtDur(target - worked.coerceAtMost(target))), color = wt.onLav, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        Text(stringResource(R.string.day_paid_overtime_sub, fmtSigned(before), fmtSigned(before + worked - target)),
                            color = wt.onLav, fontSize = 12.5.sp, lineHeight = 17.sp)
                    }
                }
            }
            // No target (weekend, vacation, sick, holiday): every minute worked is overtime.
            if (target == 0L && worked > 0) item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(wt.lav).padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(stringResource(R.string.overtime_badge, fmtDur(worked)), color = wt.onLav, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(
                        stringResource(if (type == DayType.WORK) R.string.day_overtime_weekend else R.string.day_overtime_day_off),
                        color = wt.onLav, fontSize = 12.5.sp, lineHeight = 17.sp,
                    )
                }
            }
            if (bp.size > 1) item {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    verticalArrangement = Arrangement.spacedBy(6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp),
                ) {
                    bp.forEach { (p, ms) ->
                        PlaceChip(p)
                        Text("${fmtDur(ms)} h", color = wt.ink2, fontSize = 12.sp)
                    }
                }
            }
            items(sessions, key = { it.id }) { session ->
                SessionCard(s, session, date, now, vm, onPick = { pick = it }, onDelete = { confirmDelete = session })
            }
            item {
                Text(stringResource(R.string.day_add_entry), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 6.dp))
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    s.activePlaces.forEach { p ->
                        val name = ctx.placeName(p)
                        PillButton(
                            name,
                            {
                                pick = TimePick(ctx.getString(R.string.day_pick_start, name), LocalTime.of(8, 0)) { start ->
                                    val end = start.plusMinutes(s.targetMinutesFor(date).toLong().coerceAtLeast(60))
                                    pick = TimePick(ctx.getString(R.string.day_pick_end, name), end) { e -> vm.addSession(date, start, e, p) }
                                }
                            },
                            wt.card, wt.accentInk, icon = Icons.Filled.Add, height = 44.dp, padding = 14.dp,
                        )
                    }
                }
            }
            item {
                WtCard {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(stringResource(R.string.what_i_did), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(6.dp))
                        TasksEditor(date, s, now, { vm.setTasks(date, it) })
                    }
                }
            }
        }
    }

    TimePickHost(pick) { pick = null }

    confirmDelete?.let { session ->
        Sheet(onDismiss = { confirmDelete = null }) {
            SheetTitle(stringResource(R.string.day_delete_title))
            Text(
                stringResource(
                    R.string.day_delete_text,
                    snap?.let { ctx.placeName(it.placeOf(session)) }.orEmpty(),
                    fmtTime(session.startTime),
                    session.endTime?.let(::fmtTime) ?: stringResource(R.string.now),
                ),
                color = wt.ink2,
            )
            SheetActions(stringResource(R.string.delete), { vm.deleteSession(session); confirmDelete = null }, { confirmDelete = null })
        }
    }
}

@Composable
private fun SessionCard(
    s: Snapshot, session: WorkSession, date: LocalDate, now: Long, vm: MainViewModel,
    onPick: (TimePick) -> Unit, onDelete: () -> Unit,
) {
    val current by rememberUpdatedState(session)
    val ctx = LocalContext.current
    val place = s.placeOf(session)
    WtCard {
        // Colour stripe drawn behind instead of IntrinsicSize.Min, which cut off "Add break".
        val stripe = place.solid()
        Row(Modifier.drawBehind { drawRect(stripe, size = androidx.compose.ui.geometry.Size(5.dp.toPx(), size.height)) }) {
            Column(Modifier.padding(start = 15.dp, end = 8.dp, top = 8.dp, bottom = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TimeButton(fmtTime(session.startTime)) {
                        onPick(TimePick(ctx.getString(R.string.pick_start), TimeCalc.timeOf(current.startTime)) { t ->
                            vm.updateSession(current.copy(startTime = TimeCalc.millisOf(date, t)))
                        })
                    }
                    Text("–", color = wt.ink2)
                    TimeButton(session.endTime?.let(::fmtTime) ?: stringResource(R.string.now)) {
                        val initial = current.endTime?.let(TimeCalc::timeOf) ?: LocalTime.now().withSecond(0).withNano(0)
                        onPick(TimePick(ctx.getString(R.string.pick_end), initial) { t ->
                            vm.updateSession(current.copy(endTime = TimeCalc.millisOnOrAfter(date, t, current.startTime)))
                        })
                    }
                    Spacer(Modifier.weight(1f))
                    Text(fmtDur(s.worked(session, now)), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = wt.ink)
                    IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, stringResource(R.string.day_delete_entry), tint = wt.ink2) }
                }
                val choices = if (place.archived) s.activePlaces + place else s.activePlaces
                PlaceSelector(choices, session.placeId, { vm.updateSession(current.copy(placeId = it.id)) }, Modifier.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 6.dp))
                Text(
                    stringResource(R.string.day_tag_in, ctx.tagName(s, session.tagIn)) +
                        if (session.endTime != null) " · " + stringResource(R.string.day_tag_out, ctx.tagName(s, session.tagOut)) else "",
                    color = wt.ink2, fontSize = 12.sp, modifier = Modifier.padding(start = 10.dp),
                )
                if (session.returnPlaceId != null) Text(
                    stringResource(R.string.day_side_trip_from, ctx.placeName(s.place(session.returnPlaceId))),
                    color = wt.ink2, fontSize = 12.sp, modifier = Modifier.padding(start = 10.dp),
                )
                s.breaksOf(session).forEach { b -> BreakRow(b, session, date, vm, onPick) }
                TextAction(stringResource(R.string.day_add_break), {
                    val base = TimeCalc.timeOf(current.startTime).plusHours(3)
                    onPick(TimePick(ctx.getString(R.string.pick_break_start), base) { bs ->
                        onPick(TimePick(ctx.getString(R.string.pick_break_end), bs.plusMinutes(30)) { be ->
                            val start = TimeCalc.millisOnOrAfter(date, bs, current.startTime - 1)
                            vm.addBreak(current.id, start, TimeCalc.millisOnOrAfter(date, be, start))
                        })
                    })
                }, icon = Icons.Filled.Add)
            }
        }
    }
}

@Composable
private fun TimeButton(text: String, onClick: () -> Unit) {
    androidx.compose.material3.TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 10.dp)) {
        Text(text, fontSize = 22.sp, fontWeight = FontWeight.Medium, color = wt.ink)
    }
}

@Composable
private fun BreakRow(b: BreakEntry, session: WorkSession, date: LocalDate, vm: MainViewModel, onPick: (TimePick) -> Unit) {
    val current by rememberUpdatedState(b)
    val ctx = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 10.dp)) {
        Icon(Icons.Filled.Coffee, null, tint = wt.ink2, modifier = Modifier.size(15.dp))
        Text("  " + stringResource(R.string.tl_break), color = wt.ink)
        TextAction(fmtTime(b.startTime), {
            onPick(TimePick(ctx.getString(R.string.pick_break_start), TimeCalc.timeOf(current.startTime)) { t ->
                vm.updateBreak(current.copy(startTime = TimeCalc.millisOnOrAfter(date, t, session.startTime - 1)))
            })
        })
        Text("–", color = wt.ink2)
        TextAction(b.endTime?.let(::fmtTime) ?: stringResource(R.string.now), {
            val initial = current.endTime?.let(TimeCalc::timeOf) ?: LocalTime.now().withSecond(0).withNano(0)
            onPick(TimePick(ctx.getString(R.string.pick_break_end), initial) { t ->
                vm.updateBreak(current.copy(endTime = TimeCalc.millisOnOrAfter(date, t, current.startTime)))
            })
        })
        Spacer(Modifier.weight(1f))
        IconButton(onClick = { vm.deleteBreak(current) }) { Icon(Icons.Filled.Close, stringResource(R.string.day_delete_break), tint = wt.ink2, modifier = Modifier.size(18.dp)) }
    }
}
