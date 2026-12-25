package com.kevinrempel.worktime.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.ui.wt
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import javax.swing.JFileChooser

/*
 * Widgets the phone doesn't need: a page frame for the wide window, arrows for periods instead
 * of swiping, typed time/date fields instead of wheels, and the system file dialogs.
 */

/** A view: title row (with [actions] on the right) and scrolling content, at most [maxWidth] wide. */
@Composable
fun PaneScaffold(
    title: String,
    actions: @Composable () -> Unit = {},
    maxWidth: Dp = 1100.dp,
    scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = maxWidth).fillMaxWidth()
                .let { if (scroll) it.verticalScroll(rememberScrollState()) else it }
                .padding(horizontal = 32.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = wt.ink, modifier = Modifier.weight(1f))
                actions()
            }
            content()
        }
    }
}

/**
 * [content] gets wide = true when there is room for columns side by side. The view is narrower
 * while the day panel is open, so views with columns stack them below [threshold].
 */
@Composable
fun WidthAware(threshold: Dp = 760.dp, content: @Composable (wide: Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) { content(maxWidth >= threshold) }
}

/** ‹ title › and a "Today" button that jumps back to the current period (shown when not there). */
@Composable
fun PeriodNav(title: String, onPrev: () -> Unit, onNext: () -> Unit, onNow: (() -> Unit)?, nextEnabled: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onPrev) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, tr("dt_previous"), tint = wt.ink) }
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = wt.ink, modifier = Modifier.widthIn(min = 160.dp).padding(horizontal = 4.dp))
        IconButton(onNext, enabled = nextEnabled) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, tr("dt_next"), tint = if (nextEnabled) wt.ink else wt.line) }
        if (onNow != null) {
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onNow) { Text(tr("dt_now")) }
        }
    }
}

private val hm = DateTimeFormatter.ofPattern("HH:mm")

/** "8", "830", "8:30", "08.30" → 08:30. null if it isn't a time. */
fun parseTime(text: String): LocalTime? {
    val t = text.trim().replace('.', ':').replace(',', ':')
    if (t.isEmpty()) return null
    return runCatching {
        when {
            ':' in t -> t.split(':').let { (h, m) -> LocalTime.of(h.toInt(), m.toInt()) }
            t.length <= 2 -> LocalTime.of(t.toInt(), 0)
            t.length in 3..4 -> LocalTime.of(t.dropLast(2).toInt(), t.takeLast(2).toInt())
            else -> null
        }
    }.getOrNull()
}

/** dd.MM.yyyy, yyyy-MM-dd, or dd.MM. (this year). */
fun parseDate(text: String, thisYear: Int = LocalDate.now().year): LocalDate? {
    val t = text.trim()
    return runCatching { LocalDate.parse(t) }.getOrNull()
        ?: runCatching {
            val p = t.trimEnd('.').split('.', '/').map { it.trim().toInt() }
            when (p.size) {
                2 -> LocalDate.of(thisYear, p[1], p[0])
                3 -> LocalDate.of(if (p[2] < 100) 2000 + p[2] else p[2], p[1], p[0])
                else -> null
            }
        }.getOrNull()
}

/**
 * A text field that keeps what you type and hands it on with [onValue] once it parses (and the
 * field loses focus or Enter is pressed). Shows red while it doesn't parse.
 */
@Composable
fun <T> ParsedField(
    value: T,
    format: (T) -> String,
    parse: (String) -> T?,
    onValue: (T) -> Unit,
    label: String? = null,
    modifier: Modifier = Modifier.width(120.dp),
    enabled: Boolean = true,
) {
    var text by remember { mutableStateOf(format(value)) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(value) { if (!focused) text = format(value) }
    val parsed = parse(text)
    fun commit() {
        val v = parse(text)
        if (v != null && v != value) onValue(v)
        if (v != null) text = format(v)
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = label?.let { { Text(it) } },
        singleLine = true,
        isError = parsed == null,
        enabled = enabled,
        keyboardActions = KeyboardActions(onDone = { commit() }),
        modifier = modifier.onFocusChanged {
            if (focused && !it.isFocused) commit()
            focused = it.isFocused
        },
    )
}

@Composable
fun TimeField(value: LocalTime, onValue: (LocalTime) -> Unit, label: String? = null, modifier: Modifier = Modifier.width(110.dp)) =
    ParsedField(value, { hm.format(it) }, ::parseTime, onValue, label, modifier)

@Composable
fun DateField(value: LocalDate, onValue: (LocalDate) -> Unit, label: String? = null, modifier: Modifier = Modifier.width(150.dp)) =
    ParsedField(value, { numericDate.format(it) }, { parseDate(it) }, onValue, label, modifier)

/** Typed dates: 24.12.2026 in both languages (also accepts 2026-12-24 and 24.12.). */
private val numericDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")

/** A drop-down choice: shows [label] of the selected item, lists all [items]. */
@Composable
fun <T> Choice(items: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton({ open = true }) { Text(label(selected), color = wt.ink) }
        DropdownMenu(open, { open = false }) {
            for (it in items) DropdownMenuItem(text = { Text(label(it)) }, onClick = { open = false; onSelect(it) })
        }
    }
}

// ---- System file dialogs (the desktop's file pickers) ----

/** "Save as": returns the chosen file, or null. [suggested] is the proposed name. */
fun chooseSaveFile(title: String, suggested: String): File? {
    val d = FileDialog(null as Frame?, title, FileDialog.SAVE)
    d.file = suggested
    d.isVisible = true
    return d.file?.let { File(d.directory, it) }
}

/** "Open": returns the chosen file, or null. [extension] filters the list (e.g. "json"). */
fun chooseOpenFile(title: String, extension: String? = null): File? {
    val d = FileDialog(null as Frame?, title, FileDialog.LOAD)
    if (extension != null) d.setFilenameFilter { _, name -> name.endsWith(".$extension", ignoreCase = true) }
    d.isVisible = true
    return d.file?.let { File(d.directory, it) }
}

/** Picks a folder (e.g. the Nextcloud folder for backups and sync), or null. */
fun chooseFolder(title: String, start: File? = null): File? {
    val c = JFileChooser(start ?: File(System.getProperty("user.home")))
    c.dialogTitle = title
    c.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
    c.isAcceptAllFileFilterUsed = false
    return if (c.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) c.selectedFile else null
}
