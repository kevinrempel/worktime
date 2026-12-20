package com.kevinrempel.worktime.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.res.stringResource
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.fmtSigned
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import com.kevinrempel.worktime.data.DayType
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.fmtDur
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.min

val CardShape = RoundedCornerShape(22.dp)

@Composable
fun WtCard(
    modifier: Modifier = Modifier,
    color: Color = wt.card,
    shape: RoundedCornerShape = CardShape,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val m = modifier.clip(shape).background(color).let { if (onClick != null) it.clickable(onClick = onClick) else it }
    Column(m, content = content)
}

/** Colored tile with a label, a big value and a small line below. */
@Composable
fun Tile(
    label: String, value: String, sub: String?, bg: Color, fg: Color,
    modifier: Modifier = Modifier, icon: ImageVector? = null, valueSize: Int = 24,
) {
    Column(modifier.clip(CardShape).background(bg).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, tint = fg.copy(alpha = .85f), modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(label, color = fg.copy(alpha = .85f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
        Text(value, color = fg, fontSize = valueSize.sp, lineHeight = (valueSize + 6).sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
        Text(sub ?: " ", color = fg.copy(alpha = .8f), fontSize = 12.sp, lineHeight = 16.sp)
    }
}

@Composable
fun PillButton(
    text: String, onClick: () -> Unit, bg: Color, fg: Color,
    modifier: Modifier = Modifier, icon: ImageVector? = null, height: Dp = 52.dp, sub: String? = null,
    padding: Dp = 18.dp,
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(height),
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = fg),
        contentPadding = PaddingValues(horizontal = padding),
        elevation = null,
    ) {
        if (icon != null) {
            Icon(icon, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(if (padding < 18.dp) 6.dp else 8.dp))
        }
        if (sub == null) Text(text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        else Column {
            Text(text, fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 17.sp)
            Text(sub, fontSize = 11.5.sp, lineHeight = 14.sp, color = fg.copy(alpha = .8f))
        }
    }
}

@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = wt.accentInk, icon: ImageVector? = null, enabled: Boolean = true) {
    TextButton(onClick = onClick, modifier = modifier, enabled = enabled, contentPadding = PaddingValues(horizontal = 12.dp)) {
        if (icon != null) {
            Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = if (enabled) color else wt.ink2, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun PlaceChip(place: Place, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(place.tint()).padding(start = 7.dp, end = 9.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(place.iconVector, null, tint = place.onTint(), modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(place.label(), color = place.onTint(), fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
fun PlaceDot(place: Place, size: Dp = 10.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(place.solid()))
}

/** Row of pill-shaped options; the selected one is filled. */
@Composable
fun <T> PillSelector(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    container: Color = wt.card,
    selectedBg: @Composable (T) -> Color = { wt.lav },
    selectedFg: @Composable (T) -> Color = { wt.onLav },
    icon: ((T) -> ImageVector)? = null,
) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(container).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { o ->
            val sel = o == selected
            Row(
                Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(18.dp))
                    .background(if (sel) selectedBg(o) else Color.Transparent)
                    .clickable { onSelect(o) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val fg = if (sel) selectedFg(o) else wt.ink2
                if (icon != null) {
                    Icon(icon(o), null, tint = fg, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                }
                Text(label(o), color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

/** Choose one of [places]; wraps onto more lines when there are many. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaceSelector(places: List<Place>, selectedId: Long?, onSelect: (Place) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        places.forEach { p ->
            val sel = p.id == selectedId
            Row(
                Modifier.height(36.dp).clip(RoundedCornerShape(18.dp))
                    .background(if (sel) p.tint() else wt.card2)
                    .clickable { onSelect(p) }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val fg = if (sel) p.onTint() else wt.ink2
                Icon(p.iconVector, null, tint = fg, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(p.label(), color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, color = wt.ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = modifier.padding(start = 6.dp, top = 10.dp, bottom = 2.dp))
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, color = wt.ink2, fontSize = 12.sp, lineHeight = 16.sp, modifier = modifier.padding(horizontal = 6.dp))
}

@Composable
fun diffColor(ms: Long): Color = when {
    ms >= 60_000 -> wt.pos
    ms <= -60_000 -> wt.neg
    else -> wt.ink2
}

@Composable
fun DiffText(ms: Long, fontSize: Int = 12) {
    Text(fmtSigned(ms), color = diffColor(ms), fontSize = fontSize.sp)
}

/** Progress ring: one arc per segment, in order, as a fraction of the target. */
data class RingSegment(val millis: Long, val color: Color)

@Composable
fun ProgressRing(segments: List<RingSegment>, target: Long, track: Color, modifier: Modifier = Modifier, stroke: Dp = 14.dp) {
    Canvas(modifier) {
        val sw = stroke.toPx()
        val inset = sw / 2 + 2
        val arcSize = Size(size.width - 2 * inset, size.height - 2 * inset)
        val tl = Offset(inset, inset)
        drawArc(track, 0f, 360f, false, tl, arcSize, style = Stroke(sw))
        val total = maxOf(target, 1L).toFloat()
        var acc = 0f
        for (s in segments) {
            if (s.millis <= 0) continue
            val start = min(acc / total, 1f)
            val len = min(s.millis / total, 1f - start)
            acc += s.millis
            if (len <= 0.005f) continue
            val gap = if (segments.size > 1) 4f else 0f
            drawArc(s.color, -90f + start * 360f + gap / 2, (len * 360f - gap).coerceAtLeast(0.5f), false, tl, arcSize, style = Stroke(sw, cap = StrokeCap.Round))
        }
    }
}

/** Bottom sheet in One UI style. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = wt.card,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, bottom = 12.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

@Composable
fun SheetTitle(text: String) {
    Text(text, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, color = wt.ink)
}

@Composable
fun SheetActions(confirm: String, onConfirm: () -> Unit, onCancel: () -> Unit, confirmEnabled: Boolean = true) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PillButton(stringResource(R.string.cancel), onCancel, wt.card2, wt.ink, Modifier.weight(1f), height = 44.dp)
        PillButton(confirm, { if (confirmEnabled) onConfirm() }, if (confirmEnabled) wt.accent else wt.card2, if (confirmEnabled) wt.onAccent else wt.ink2, Modifier.weight(1f), height = 44.dp)
    }
}

/** A pending time pick: shows a dialog, then calls [onPicked]. */
data class TimePick(val title: String, val initial: LocalTime, val onPicked: (LocalTime) -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickHost(pick: TimePick?, onClose: () -> Unit) {
    if (pick == null) return
    key(pick) {
        val state = rememberTimePickerState(pick.initial.hour, pick.initial.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = onClose,
            containerColor = wt.card,
            title = { Text(pick.title, fontWeight = FontWeight.SemiBold, fontSize = 20.sp) },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextAction(stringResource(R.string.done), {
                    onClose()
                    pick.onPicked(LocalTime.of(state.hour, state.minute))
                })
            },
            dismissButton = { TextAction(stringResource(R.string.cancel), onClose, color = wt.ink2) },
        )
    }
}

@Composable
fun RowScope.Weighted(content: @Composable () -> Unit) {
    Box(Modifier.weight(1f)) { content() }
}

@Composable
fun dayTypeColors(type: DayType): Pair<Color, Color> = when (type) {
    DayType.VACATION -> wt.butter to wt.onButter
    DayType.SICK -> wt.grey to wt.onGrey
    DayType.HOLIDAY -> wt.rose to wt.onRose
    DayType.OVERTIME_OFF -> wt.lav to wt.onLav
    DayType.WORK -> wt.card2 to wt.ink
}

/** Diagonal stripes over a rectangle: time on a day without target, all of it overtime. */
fun DrawScope.overtimeStripes(topLeft: Offset, size: Size, color: Color) {
    clipRect(topLeft.x, topLeft.y, topLeft.x + size.width, topLeft.y + size.height) {
        val step = 5.dp.toPx()
        var x = topLeft.x - size.height
        while (x < topLeft.x + size.width) {
            drawLine(color, Offset(x, topLeft.y + size.height), Offset(x + size.height, topLeft.y), 1.6.dp.toPx())
            x += step
        }
    }
}

/** Mon–Sun bars, stacked by entry in the colour of its place, with a dashed tick at the target. */
@Composable
fun WeekBars(s: Snapshot, days: List<LocalDate>, today: LocalDate, now: Long, onOpenDay: (LocalDate) -> Unit, height: Dp = 70.dp) {
    val ctx = LocalContext.current
    val maxV = maxOf(480 * 60_000L, days.maxOf { s.workedOn(it, now) }, days.maxOf { s.targetOn(it) })
    val ink2 = wt.ink2
    val stripe = wt.card.copy(alpha = .55f)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        days.forEach { d ->
            val segs = s.sessionsOn(d).map { s.worked(it, now) to s.placeOf(it).solid() }.filter { it.first > 0 }
            val t = s.targetOn(d)
            val type = s.dayType(d)
            Column(Modifier.weight(1f).clickable { onOpenDay(d) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.BottomCenter) {
                    Canvas(Modifier.fillMaxSize()) {
                        val bw = 22.dp.toPx()
                        val x = (size.width - bw) / 2
                        var bottom = size.height
                        segs.forEachIndexed { i, (w, c) ->
                            val h = w.toFloat() / maxV * size.height - if (i > 0) 2.dp.toPx() else 0f
                            if (h <= 0.5f) return@forEachIndexed
                            if (i > 0) bottom -= 2.dp.toPx()
                            drawRoundRect(c, Offset(x, bottom - h), Size(bw, h), CornerRadius(6.dp.toPx()))
                            if (t == 0L) overtimeStripes(Offset(x, bottom - h), Size(bw, h), stripe)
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
                        Text(ctx.dayTypeLabel(type).take(1), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = fg,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 5.dp, vertical = 1.dp))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(if (d == today) wt.accent else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        ctx.weekdayShort(d),
                        fontSize = 12.5.sp, color = if (d == today) wt.onAccent else wt.ink2,
                        fontWeight = if (d == today) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

/** Small square + name + hours, one per place. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaceTotals(places: List<Place>, byPlace: Map<Place, Long>, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        places.forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(p.solid()))
                Spacer(Modifier.width(6.dp))
                Text("${p.label()} ", fontSize = 12.sp, color = wt.ink2)
                Text(fmtDur(byPlace[p] ?: 0L), fontSize = 12.sp, color = wt.ink, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/**
 * "What I did": one text field, one point per line, shown with bullets. Enter starts the next
 * point. Saves itself shortly after typing stops.
 */
@Composable
fun NotesEditor(date: LocalDate, stored: String, onSave: (String) -> Unit, modifier: Modifier = Modifier) {
    var text by remember(date) { mutableStateOf(stored) }
    var focused by remember { mutableStateOf(false) }
    val save by rememberUpdatedState(onSave)
    // Take over changes from elsewhere (e.g. the Day screen) while not typing here.
    LaunchedEffect(stored) { if (!focused) text = stored }
    LaunchedEffect(text) {
        delay(600)
        if (text != stored) save(text)
    }
    // Keep the field above the keyboard: when it gets focus, when the keyboard opens and on every new line.
    val bring = remember { BringIntoViewRequester() }
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(focused, imeBottom, text.count { it == '\n' }) {
        if (focused) bring.bringIntoView()
    }
    // Leaving the app drops the cursor, so the keyboard doesn't pop up again when the app is reopened.
    val focusManager = LocalFocusManager.current
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (focused) focusManager.clearFocus() }
    val bullet = wt.ink2
    BasicTextField(
        value = text,
        onValueChange = { text = it },
        modifier = modifier.fillMaxWidth().bringIntoViewRequester(bring).onFocusChanged {
            if (focused && !it.isFocused && text != stored) save(text)
            focused = it.isFocused
        },
        textStyle = TextStyle(color = wt.ink, fontSize = 14.5.sp, lineHeight = 22.sp),
        cursorBrush = SolidColor(wt.accentInk),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        visualTransformation = BulletTransformation(bullet),
        decorationBox = { inner ->
            Box(Modifier.padding(vertical = 4.dp)) {
                if (text.isEmpty()) Text(stringResource(R.string.notes_add_point), color = wt.ink2, fontSize = 14.5.sp, lineHeight = 22.sp)
                inner()
            }
        },
    )
}

/** Shows "•  " in front of every line. Offsets map back so the cursor stays in the right place. */
private class BulletTransformation(private val color: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (text.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val lines = text.text.split('\n')
        val starts = IntArray(lines.size) // start of each line in the original
        var acc = 0
        lines.forEachIndexed { i, l -> starts[i] = acc; acc += l.length + 1 }
        val out = buildAnnotatedString {
            lines.forEachIndexed { i, l ->
                if (i > 0) append('\n')
                withStyle(SpanStyle(color = color)) { append(PREFIX) }
                append(l)
            }
        }
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                var line = 0
                while (line + 1 < starts.size && starts[line + 1] <= offset) line++
                return offset + PREFIX.length * (line + 1)
            }
            override fun transformedToOriginal(offset: Int): Int {
                var t = 0
                lines.forEachIndexed { i, l ->
                    val lineStart = t
                    val lineEnd = t + PREFIX.length + l.length
                    if (offset <= lineEnd) return starts[i] + (offset - lineStart - PREFIX.length).coerceIn(0, l.length)
                    t = lineEnd + 1
                }
                return text.length
            }
        }
        return TransformedText(out, mapping)
    }

    companion object { const val PREFIX = "•  " }
}

/** The points of a day as a read-only bullet list. */
@Composable
fun NotePoints(points: List<String>, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        points.forEach { p ->
            Row {
                Text("•", color = wt.ink2, fontSize = 13.5.sp, lineHeight = 19.sp, modifier = Modifier.width(14.dp))
                Text(p, color = wt.ink, fontSize = 13.5.sp, lineHeight = 19.sp)
            }
        }
    }
}
