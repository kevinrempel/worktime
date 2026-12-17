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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.BreakEntry
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Holidays
import com.kevinrempel.worktime.data.Place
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

private val titleFmt = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayScreen(vm: MainViewModel, date: LocalDate, onBack: () -> Unit) {
    val snap by vm.snapshot.collectAsState()
    val now by vm.now.collectAsState()
    var pick by remember { mutableStateOf<TimePick?>(null) }
    var confirmDelete by remember { mutableStateOf<WorkSession?>(null) }

    Scaffold(
        containerColor = wt.bg,
        topBar = {
            TopAppBar(
                title = { Text(titleFmt.format(date), fontWeight = FontWeight.Medium) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = wt.bg, scrolledContainerColor = wt.bg),
            )
        },
    ) { inner ->
        val s = snap ?: return@Scaffold
        val sessions = s.sessionsOn(date)
        val type = s.dayType(date)
        val worked = s.workedOn(date, now)
        val target = s.targetOn(date)
        val holiday = if (s.settings.holidaysEnabled) Holidays.lowerSaxony(date.year)[date] else null
        val bp = s.byPlace(listOf(date), now)

        LazyColumn(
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
                        "Public holiday in Lower Saxony: $holiday" + if (type == DayType.WORK) " (you marked it as a work day)" else "",
                        color = wt.onRose, fontSize = 13.5.sp,
                    )
                }
            }
            item { PillSelector(DayType.entries, type, { vm.setDayType(date, it) }, { it.label }) }
            item {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile("Worked", fmtDur(worked), "break ${fmtDur(s.breakOn(date, now))}", wt.card, wt.ink, Modifier.weight(1f).fillMaxHeight())
                    Tile("Target", fmtDur(target),
                        if (type != DayType.WORK) "day off" else date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH),
                        wt.card, wt.ink, Modifier.weight(1f).fillMaxHeight())
                    Tile("Difference", fmtSigned(worked - target), null, wt.lav, wt.onLav, Modifier.weight(1f).fillMaxHeight())
                }
            }
            if (bp.values.count { it > 0 } > 1) item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 6.dp)) {
                    Place.entries.filter { bp.getValue(it) > 0 }.forEach { p ->
                        PlaceChip(p)
                        Text("${fmtDur(bp.getValue(p))} h", color = wt.ink2, fontSize = 12.sp)
                    }
                }
            }
            items(sessions, key = { it.id }) { session ->
                SessionCard(s, session, date, now, vm, onPick = { pick = it }, onDelete = { confirmDelete = session })
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Place.entries.forEach { p ->
                        PillButton(
                            p.short,
                            {
                                pick = TimePick("${p.label}: start", LocalTime.of(8, 0)) { start ->
                                    val end = start.plusMinutes(s.settings.targetMinutesFor(date).toLong().coerceAtLeast(60))
                                    pick = TimePick("${p.label}: end", end) { e -> vm.addSession(date, start, e, p) }
                                }
                            },
                            wt.card, wt.accentInk, Modifier.weight(1f), Icons.Filled.Add, height = 44.dp, padding = 10.dp,
                        )
                    }
                }
            }
        }
    }

    TimePickHost(pick) { pick = null }

    confirmDelete?.let { session ->
        Sheet(onDismiss = { confirmDelete = null }) {
            SheetTitle("Delete entry?")
            Text(
                "${session.place.label} ${fmtTime(session.startTime)} – ${session.endTime?.let(::fmtTime) ?: "now"} will be removed, including its breaks.",
                color = wt.ink2,
            )
            SheetActions("Delete", { vm.deleteSession(session); confirmDelete = null }, { confirmDelete = null })
        }
    }
}

@Composable
private fun SessionCard(
    s: Snapshot, session: WorkSession, date: LocalDate, now: Long, vm: MainViewModel,
    onPick: (TimePick) -> Unit, onDelete: () -> Unit,
) {
    val current by rememberUpdatedState(session)
    WtCard {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(5.dp).fillMaxHeight().background(session.place.solid()))
            Column(Modifier.padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TimeButton(fmtTime(session.startTime)) {
                        onPick(TimePick("Start time", TimeCalc.timeOf(current.startTime)) { t ->
                            vm.updateSession(current.copy(startTime = TimeCalc.millisOf(date, t)))
                        })
                    }
                    Text("–", color = wt.ink2)
                    TimeButton(session.endTime?.let(::fmtTime) ?: "now") {
                        val initial = current.endTime?.let(TimeCalc::timeOf) ?: LocalTime.now().withSecond(0).withNano(0)
                        onPick(TimePick("End time", initial) { t ->
                            vm.updateSession(current.copy(endTime = TimeCalc.millisOnOrAfter(date, t, current.startTime)))
                        })
                    }
                    Spacer(Modifier.weight(1f))
                    Text(fmtDur(s.worked(session, now)), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = wt.ink)
                    IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Delete entry", tint = wt.ink2) }
                }
                PlaceSelector(session.place, { vm.updateSession(current.copy(place = it)) }, Modifier.padding(end = 6.dp, top = 4.dp, bottom = 4.dp))
                Text(
                    "Tag in: ${s.tagName(session.tagIn)}" + if (session.endTime != null) " · out: ${s.tagName(session.tagOut)}" else "",
                    color = wt.ink2, fontSize = 12.sp, modifier = Modifier.padding(start = 10.dp),
                )
                s.breaksOf(session).forEach { b -> BreakRow(b, session, date, vm, onPick) }
                TextAction("Add break", {
                    val base = TimeCalc.timeOf(current.startTime).plusHours(3)
                    onPick(TimePick("Break start", base) { bs ->
                        onPick(TimePick("Break end", bs.plusMinutes(30)) { be ->
                            val start = TimeCalc.millisOnOrAfter(date, bs, current.startTime - 1)
                            vm.addBreak(current.id, start, TimeCalc.millisOnOrAfter(date, be, start))
                        })
                    })
                }, icon = Icons.Filled.Add)
                NoteField(session, vm)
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
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 10.dp)) {
        Icon(Icons.Filled.Coffee, null, tint = wt.ink2, modifier = Modifier.size(15.dp))
        Text("  Break", color = wt.ink)
        TextAction(fmtTime(b.startTime), {
            onPick(TimePick("Break start", TimeCalc.timeOf(current.startTime)) { t ->
                vm.updateBreak(current.copy(startTime = TimeCalc.millisOnOrAfter(date, t, session.startTime - 1)))
            })
        })
        Text("–", color = wt.ink2)
        TextAction(b.endTime?.let(::fmtTime) ?: "now", {
            val initial = current.endTime?.let(TimeCalc::timeOf) ?: LocalTime.now().withSecond(0).withNano(0)
            onPick(TimePick("Break end", initial) { t ->
                vm.updateBreak(current.copy(endTime = TimeCalc.millisOnOrAfter(date, t, current.startTime)))
            })
        })
        Spacer(Modifier.weight(1f))
        IconButton(onClick = { vm.deleteBreak(current) }) { Icon(Icons.Filled.Close, "Delete break", tint = wt.ink2, modifier = Modifier.size(18.dp)) }
    }
}

@Composable
private fun NoteField(session: WorkSession, vm: MainViewModel) {
    var text by remember(session.id) { mutableStateOf(session.note) }
    val current by rememberUpdatedState(session)
    LaunchedEffect(text) {
        delay(700)
        if (text != current.note) vm.updateSession(current.copy(note = text))
    }
    OutlinedTextField(
        value = text, onValueChange = { text = it }, label = { Text("Note") },
        modifier = Modifier.fillMaxWidth().padding(end = 6.dp, top = 4.dp),
        shape = RoundedCornerShape(14.dp),
    )
}
