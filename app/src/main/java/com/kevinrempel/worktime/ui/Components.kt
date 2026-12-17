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
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.fmtSigned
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
        Icon(place.icon, null, tint = place.onTint(), modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(place.label, color = place.onTint(), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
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

@Composable
fun PlaceSelector(selected: Place, onSelect: (Place) -> Unit, modifier: Modifier = Modifier, container: Color = wt.card2) {
    PillSelector(
        options = Place.entries, selected = selected, onSelect = onSelect, label = { it.short },
        modifier = modifier, container = container,
        selectedBg = { it.tint() }, selectedFg = { it.onTint() }, icon = { it.icon },
    )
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
        PillButton("Cancel", onCancel, wt.card2, wt.ink, Modifier.weight(1f), height = 44.dp)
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
                TextAction("Done", {
                    onClose()
                    pick.onPicked(LocalTime.of(state.hour, state.minute))
                })
            },
            dismissButton = { TextAction("Cancel", onClose, color = wt.ink2) },
        )
    }
}

@Composable
fun RowScope.Weighted(content: @Composable () -> Unit) {
    Box(Modifier.weight(1f)) { content() }
}
