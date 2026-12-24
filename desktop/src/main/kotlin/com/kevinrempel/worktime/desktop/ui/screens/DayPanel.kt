package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.BreakEntry
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.data.TimeCalc
import com.kevinrempel.worktime.data.WorkSession
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.desktop.Strings
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.ui.Navigator
import com.kevinrempel.worktime.desktop.ui.ParsedField
import com.kevinrempel.worktime.desktop.ui.PlaceChip
import com.kevinrempel.worktime.desktop.ui.PlaceSelector
import com.kevinrempel.worktime.desktop.ui.Sheet
import com.kevinrempel.worktime.desktop.ui.SheetActions
import com.kevinrempel.worktime.desktop.ui.SheetTitle
import com.kevinrempel.worktime.desktop.ui.TextAction
import com.kevinrempel.worktime.desktop.ui.TimeField
import com.kevinrempel.worktime.desktop.ui.Tile
import com.kevinrempel.worktime.desktop.ui.WtCard
import com.kevinrempel.worktime.desktop.ui.dateFmt
import com.kevinrempel.worktime.desktop.ui.dayTypeColors
import com.kevinrempel.worktime.desktop.ui.dayTypeLabel
import com.kevinrempel.worktime.desktop.ui.holidayName
import com.kevinrempel.worktime.desktop.ui.label
import com.kevinrempel.worktime.desktop.ui.parseTime
import com.kevinrempel.worktime.desktop.ui.stateName
import com.kevinrempel.worktime.desktop.ui.tagName
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtSigned
import com.kevinrempel.worktime.fmtTime
import com.kevinrempel.worktime.ui.solid
import com.kevinrempel.worktime.ui.wt
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

private val hm = DateTimeFormatter.ofPattern("HH:mm")

/**
 * The day panel on the right of the window: [date]'s day type, worked/target/difference, entries
 * with their breaks (times editable in place), manual entries and What I did.
 */
@Composable
fun DayPanel(app: DesktopApp, date: LocalDate, nav: Navigator) {
    val snap by app.snapshot.collectAsState()
    val now by app.now.collectAsState()
    var confirmDelete by remember { mutableStateOf<WorkSession?>(null) }
    val s = snap ?: return
    val sessions = s.sessionsOn(date)
    val type = s.dayType(date)
    val worked = s.workedOn(date, now)
    val target = s.targetOn(date)
    val holiday = s.holiday(date)
    val bp = s.byPlace(listOf(date), now).filterValues { it > 0 }
    val cardColor = wt.bg

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(dateFmt("fmt_day_title").format(date), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = wt.ink, modifier = Modifier.weight(1f), maxLines = 1)
            IconButton({ nav.openDay(date.minusDays(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, tr("dt_previous"), tint = wt.ink) }
            IconButton({ nav.openDay(date.plusDays(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, tr("dt_next"), tint = wt.ink) }
            IconButton({ nav.closeDay() }) { Icon(Icons.Filled.Close, tr("dt_close"), tint = wt.ink2) }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (holiday != null) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(wt.rose).padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Celebration, null, tint = wt.onRose, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        tr("day_holiday_banner", holidayName(holiday), stateName(s.settings.holidayState)) +
                            if (type == DayType.WORK) " " + tr("day_holiday_marked_work") else "",
                        color = wt.onRose, fontSize = 13.5.sp,
                    )
                }
            }
            DayTypePills(s, type) { app.setDayType(date, it) }
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile(tr("day_worked"), fmtDur(worked), tr("day_break", fmtDur(s.breakOn(date, now))), cardColor, wt.ink, Modifier.weight(1f).fillMaxHeight(), valueSize = 22)
                Tile(
                    tr("day_target"), fmtDur(target),
                    if (!type.hasTarget) tr("day_off") else date.dayOfWeek.getDisplayName(TextStyle.FULL, Strings.locale),
                    cardColor, wt.ink, Modifier.weight(1f).fillMaxHeight(), valueSize = 22,
                )
                Tile(tr("day_difference"), fmtSigned(worked - target), null, wt.lav, wt.onLav, Modifier.weight(1f).fillMaxHeight(), valueSize = 22)
            }
            // A day off paid with overtime: show what it costs.
            if (type == DayType.OVERTIME_OFF && target > 0) {
                val before = s.balanceUntil(minOf(date, LocalDate.now()).minusDays(1), now)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(wt.lav).padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Icon(Icons.Filled.Schedule, null, tint = wt.onLav, modifier = Modifier.padding(top = 2.dp).size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(tr("day_paid_overtime", fmtDur(target - worked.coerceAtMost(target))), color = wt.onLav, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        Text(tr("day_paid_overtime_sub", fmtSigned(before), fmtSigned(before + worked - target)), color = wt.onLav, fontSize = 12.5.sp, lineHeight = 17.sp)
                    }
                }
            }
            // No target (weekend, vacation, sick, holiday): every minute worked is overtime.
            if (target == 0L && worked > 0) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(wt.lav).padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(tr("overtime_badge", fmtDur(worked)), color = wt.onLav, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(tr(if (type == DayType.WORK) "day_overtime_weekend" else "day_overtime_day_off"), color = wt.onLav, fontSize = 12.5.sp, lineHeight = 17.sp)
                }
            }
            if (bp.size > 1) {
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
            sessions.forEach { session ->
                SessionCard(app, s, session, date, now, cardColor) { confirmDelete = session }
            }
            WtCard(color = cardColor) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("day_add_entry"), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    AddEntryFields(s, date) { start, end, place -> app.addSession(date, start, end, place) }
                }
            }
            WtCard(color = cardColor) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(tr("what_i_did"), color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    DayTasksEditor(date, s, now, { app.setTasks(date, it) })
                }
            }
        }
    }

    confirmDelete?.let { session ->
        Sheet(onDismiss = { confirmDelete = null }) {
            SheetTitle(tr("day_delete_title"))
            Text(
                tr("day_delete_text", s.placeOf(session).label, fmtTime(session.startTime), session.endTime?.let(::fmtTime) ?: tr("now")),
                color = wt.ink2,
            )
            SheetActions(tr("delete"), { app.deleteSession(session); confirmDelete = null }, { confirmDelete = null })
        }
    }
}

/** The day type as wrapping pills, each in its type's colour; only the types the settings allow (and the current one). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayTypePills(s: Snapshot, type: DayType, onSelect: (DayType) -> Unit) {
    val choices = buildList {
        add(DayType.WORK); add(DayType.VACATION)
        if (s.settings.overtimeOffDays || type == DayType.OVERTIME_OFF) add(DayType.OVERTIME_OFF)
        add(DayType.SICK); add(DayType.HOLIDAY)
        if (s.settings.companyDaysOff || type == DayType.COMPANY) add(DayType.COMPANY)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        choices.forEach { t ->
            val sel = t == type
            val (bg, fg) = if (t == DayType.WORK) wt.office to wt.onOffice else dayTypeColors(t)
            Box(
                Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(if (sel) bg else wt.bg)
                    .clickable { onSelect(t) }.padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) { Text(dayTypeLabel(t), color = if (sel) fg else wt.ink2, fontSize = 13.5.sp, fontWeight = FontWeight.Medium) }
        }
    }
}

/** A time that may still be open ("now"): typed as a time, or "now" for a running entry. */
private data class MaybeTime(val time: LocalTime?)

/** End time field: shows "now" while the entry is running; typing a time ends it. */
@Composable
private fun EndField(value: LocalTime?, onValue: (LocalTime) -> Unit, label: String) {
    val now = tr("now")
    ParsedField(
        MaybeTime(value), { it.time?.let(hm::format) ?: now },
        { text -> if (text.trim().equals(now, ignoreCase = true)) MaybeTime(null) else parseTime(text)?.let(::MaybeTime) },
        { it.time?.let(onValue) }, label, Modifier.width(110.dp),
    )
}

@Composable
private fun SessionCard(app: DesktopApp, s: Snapshot, session: WorkSession, date: LocalDate, now: Long, cardColor: Color, onDelete: () -> Unit) {
    val place = s.placeOf(session)
    WtCard(color = cardColor) {
        val stripe = place.solid()
        Row(Modifier.drawBehind { drawRect(stripe, size = Size(5.dp.toPx(), size.height)) }) {
            Column(Modifier.padding(start = 15.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TimeField(
                        TimeCalc.timeOf(session.startTime),
                        { t -> app.updateSession(session.copy(startTime = TimeCalc.millisOf(date, t))) },
                        tr("pick_start"), Modifier.width(110.dp),
                    )
                    Text("  –  ", color = wt.ink2)
                    EndField(
                        session.endTime?.let(TimeCalc::timeOf),
                        { t -> app.updateSession(session.copy(endTime = TimeCalc.millisOnOrAfter(date, t, session.startTime))) },
                        tr("pick_end"),
                    )
                    Spacer(Modifier.weight(1f))
                    Text(fmtDur(s.worked(session, now)), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = wt.ink)
                    IconButton(onDelete) { Icon(Icons.Filled.Delete, tr("day_delete_entry"), tint = wt.ink2) }
                }
                val choices = if (place.archived) s.activePlaces + place else s.activePlaces
                PlaceSelector(choices, session.placeId, { app.updateSession(session.copy(placeId = it.id)) }, Modifier.padding(end = 6.dp))
                Text(
                    tr("day_tag_in", tagName(s, session.tagIn)) + if (session.endTime != null) " · " + tr("day_tag_out", tagName(s, session.tagOut)) else "",
                    color = wt.ink2, fontSize = 12.sp,
                )
                if (session.returnPlaceId != null) Text(tr("day_side_trip_from", s.place(session.returnPlaceId!!).label), color = wt.ink2, fontSize = 12.sp)
                s.breaksOf(session).forEach { b -> BreakRow(app, b, session, date) }
                TextAction(tr("day_add_break"), {
                    // Three hours in (or the middle of a short entry), half an hour long; edited in place afterwards.
                    val end = session.endTime ?: now
                    val start = session.startTime + minOf(3 * 3_600_000L, maxOf(0L, (end - session.startTime) / 2))
                    app.addBreak(session.id, start, maxOf(start + 60_000L, minOf(start + 30 * 60_000L, end)))
                }, icon = Icons.Filled.Add)
            }
        }
    }
}

@Composable
private fun BreakRow(app: DesktopApp, b: BreakEntry, session: WorkSession, date: LocalDate) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Coffee, null, tint = wt.ink2, modifier = Modifier.size(15.dp))
        Text("  " + tr("tl_break") + "  ", color = wt.ink)
        TimeField(
            TimeCalc.timeOf(b.startTime),
            { t -> app.updateBreak(b.copy(startTime = TimeCalc.millisOnOrAfter(date, t, session.startTime - 1))) },
            tr("pick_start"), Modifier.width(110.dp),
        )
        Text(" – ", color = wt.ink2)
        EndField(
            b.endTime?.let(TimeCalc::timeOf),
            { t -> app.updateBreak(b.copy(endTime = TimeCalc.millisOnOrAfter(date, t, b.startTime))) },
            tr("pick_end"),
        )
        Spacer(Modifier.weight(1f))
        IconButton({ app.deleteBreak(b) }) { Icon(Icons.Filled.Close, tr("day_delete_break"), tint = wt.ink2, modifier = Modifier.size(18.dp)) }
    }
}
