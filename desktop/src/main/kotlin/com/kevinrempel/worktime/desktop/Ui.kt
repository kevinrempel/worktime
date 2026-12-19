package com.kevinrempel.worktime.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.*
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtSigned
import com.kevinrempel.worktime.fmtTime
import com.kevinrempel.worktime.parseDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.IsoFields
import java.util.Locale

// ---- Names and formats ----

val LOCALE: Locale = if (GERMAN) Locale.GERMAN else Locale.ENGLISH
val DAY_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern(if (GERMAN) "EEE, d. MMM yyyy" else "EEE, d MMM yyyy", LOCALE)
val SHORT_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern(if (GERMAN) "EEE d.M." else "EEE d MMM", LOCALE)
val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern(if (GERMAN) "dd.MM.yyyy" else "d MMM yyyy", LOCALE)

fun placeName(p: Place): String = if (!p.hasDefaultName) p.name else when (p.defaultKey) {
    "OFFICE" -> tr("Office", "Büro")
    "HOME" -> tr("Home office", "Homeoffice")
    "LAB" -> tr("Lab", "Labor")
    "TRAVEL" -> tr("Business travel", "Dienstreise")
    else -> p.name
}

fun activityName(a: Activity): String = if (!a.hasDefaultName) a.name else when (a.defaultKey) {
    "WORK" -> tr("Working", "Arbeit")
    "MEETING" -> tr("Meeting", "Besprechung")
    "TRAVEL" -> tr("Business travel", "Dienstreise")
    else -> a.name
}

fun dayTypeName(t: DayType): String = when (t) {
    DayType.WORK -> tr("Work", "Arbeit")
    DayType.VACATION -> tr("Vacation", "Urlaub")
    DayType.SICK -> tr("Sick", "Krank")
    DayType.HOLIDAY -> tr("Holiday", "Feiertag")
    DayType.COMPANY -> tr("Company", "Betriebsfrei")
}

/** The colours places and activities can have (same keys as on the phone). */
fun colorOf(key: String): Color = when (key) {
    "blue" -> Color(0xFF4C7BE0)
    "peach" -> Color(0xFFEE8A4C)
    "orchid" -> Color(0xFFB65CC4)
    "rose" -> Color(0xFFE0607E)
    "sky" -> Color(0xFF3AA7D6)
    "lilac" -> Color(0xFF7B6AD8)
    "sand" -> Color(0xFFB08A55)
    else -> Color(0xFF6B7390)
}
val COLOR_KEYS = listOf("blue", "peach", "orchid", "rose", "sky", "lilac", "sand", "slate")

/** "8:05" or "08:05" → time, else null. */
fun parseTime(s: String): LocalTime? = runCatching {
    val (h, m) = s.trim().split(':', '.').map { it.toInt() }
    LocalTime.of(h, m)
}.getOrNull()

// ---- Small building blocks ----

@Composable
fun Section(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content) }
    }
}

@Composable
fun Dot(color: Color, size: Int = 10) = Box(Modifier.size(size.dp).clip(CircleShape).background(color))

@Composable
fun Hint(text: String) = Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Text field that saves itself shortly after typing stops (when the input is valid). */
@Composable
fun Field(
    label: String, value: String, onSave: (String) -> Unit, modifier: Modifier = Modifier,
    valid: (String) -> Boolean = { true }, password: Boolean = false, placeholder: String? = null,
) {
    var text by remember(value) { mutableStateOf(value) }
    LaunchedEffect(text) {
        delay(600)
        if (text != value && valid(text)) onSave(text)
    }
    OutlinedTextField(
        value = text, onValueChange = { text = it }, singleLine = true, label = { Text(label) },
        isError = !valid(text), modifier = modifier,
        placeholder = placeholder?.let { p -> { Text(p) } },
        visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation()
        else androidx.compose.ui.text.input.VisualTransformation.None,
    )
}

@Composable
fun <T> Choice(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o -> FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(label(o)) }) }
    }
}

@Composable
fun <T> Dropdown(current: String, options: List<T>, label: (T) -> String, onPick: (T) -> Unit, leading: (@Composable (T) -> Unit)? = null) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) { Text(current) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o ->
                DropdownMenuItem(text = { Text(label(o)) }, onClick = { open = false; onPick(o) }, leadingIcon = leading?.let { l -> { l(o) } })
            }
        }
    }
}

// ---- The window ----

@Composable
fun WorkTimeDesktop(app: DesktopApp) {
    val dark = isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = if (dark) darkColorScheme(primary = Color(0xFF9C8FF0), secondary = Color(0xFF9C8FF0))
        else lightColorScheme(primary = Color(0xFF4B55C0), secondary = Color(0xFF4B55C0)),
    ) {
        val snap by app.repo.snapshot.collectAsState(initial = null)
        var tab by remember { mutableStateOf(0) }
        var day by remember { mutableStateOf<LocalDate?>(null) }
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(Unit) { app.messages.collect { snackbar.showSnackbar(it) } }
        val now by produceState(System.currentTimeMillis()) { while (true) { delay(1000); value = System.currentTimeMillis() } }

        Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { pad ->
            Row(Modifier.padding(pad).fillMaxSize()) {
                NavigationRail {
                    val items = listOf(
                        tr("Today", "Heute") to Icons.Filled.Schedule,
                        tr("Week", "Woche") to Icons.Filled.DateRange,
                        tr("Year", "Jahr") to Icons.Filled.CalendarMonth,
                        tr("Settings", "Einstellungen") to Icons.Filled.Settings,
                    )
                    items.forEachIndexed { i, (label, icon) ->
                        NavigationRailItem(selected = tab == i && day == null, onClick = { tab = i; day = null }, icon = { Icon(icon, null) }, label = { Text(label) })
                    }
                    Spacer(Modifier.weight(1f))
                    val sync by app.sync.collectAsState()
                    if (sync.folder != null) {
                        IconButton(onClick = { app.scope.launch { app.syncNow() } }) {
                            Icon(if (sync.error != null) Icons.Filled.SyncProblem else Icons.Filled.Sync, tr("Sync now", "Jetzt abgleichen"))
                        }
                    }
                }
                VerticalDivider()
                val s = snap
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    when {
                        s == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        day != null -> DayView(app, s, day!!, now, onDay = { day = it }, onBack = { day = null })
                        tab == 0 -> TodayView(app, s, now) { day = it }
                        tab == 1 -> WeekView(app, s, now) { day = it }
                        tab == 2 -> YearView(s, now) { day = it }
                        else -> SettingsView(app, s)
                    }
                }
            }
        }
    }
}

// ---- Today ----

@Composable
fun TodayView(app: DesktopApp, s: Snapshot, now: Long, openDay: (LocalDate) -> Unit) {
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()
    val open = s.openSession
    val ob = s.openBreak
    val worked = s.workedOn(today, now)
    val target = s.targetOn(today)
    var reportSick by remember { mutableStateOf(false) }

    fun act(block: suspend () -> ScanResult) = scope.launch {
        val r = block()
        app.message(
            when (r) {
                is ScanResult.SignedIn -> tr("Signed in: ", "Angemeldet: ") + placeName(r.place)
                is ScanResult.SignedOut -> tr("Signed out at ", "Abgemeldet um ") + fmtTime(r.at)
                is ScanResult.Switched -> tr("Now at ", "Jetzt: ") + placeName(r.to)
                else -> tr("Nothing to do", "Nichts zu tun")
            },
        )
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(DAY_FMT.format(today) + (s.holiday(today)?.let { " · " + tr("Holiday", "Feiertag") } ?: ""), style = MaterialTheme.typography.headlineSmall)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    when {
                        ob != null -> tr("On a break since ", "Pause seit ") + fmtTime(ob.startTime)
                        open != null -> placeName(s.placeOf(open)) + tr(" since ", " seit ") + fmtTime(open.startTime)
                        else -> tr("Signed out", "Abgemeldet")
                    },
                    fontWeight = FontWeight.Medium,
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(fmtDur(worked), fontSize = 44.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (target > 0) tr("of ", "von ") + fmtDur(target) + " h · " + (if (worked >= target) fmtSigned(worked - target) else tr("left ", "noch ") + fmtDur(target - worked))
                        else dayTypeName(s.dayType(today)),
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (open == null) {
                        s.activePlaces.forEach { p ->
                            Button(onClick = { act { app.repo.signInAt(p.id) } }) {
                                Dot(colorOf(p.color)); Spacer(Modifier.width(8.dp)); Text(tr("Sign in · ", "Anmelden · ") + placeName(p))
                            }
                        }
                    } else {
                        Button(onClick = { act { app.repo.signOut() } }) { Text(tr("Sign out", "Abmelden")) }
                        OutlinedButton(onClick = { scope.launch { if (ob != null) app.repo.endBreak() else app.repo.startBreak() } }) {
                            Text(if (ob != null) tr("End break", "Pause beenden") else tr("Start break", "Pause starten"))
                        }
                        s.activePlaces.filter { it.id != open.placeId }.forEach { p ->
                            OutlinedButton(onClick = { act { app.repo.signInAt(p.id) } }) { Dot(colorOf(p.color)); Spacer(Modifier.width(6.dp)); Text(placeName(p)) }
                        }
                    }
                }
            }
        }
        val leave = s.settings.sickLeave
        if (leave != null) {
            Text(
                tr("Sick since ", "Krank seit ") + DATE_FMT.format(LocalDate.parse(leave.from)) + tr(", expected until ", ", voraussichtlich bis ") +
                    DATE_FMT.format(LocalDate.parse(leave.until)) + tr(". Your next entry sends \"back at work\".", ". Dein nächster Eintrag meldet die Arbeitsaufnahme."),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            TextButton(onClick = { reportSick = true }) { Icon(Icons.Filled.Sick, null); Spacer(Modifier.width(6.dp)); Text(tr("Report sick", "Krank melden")) }
        }
        Section(tr("Entries today", "Einträge heute")) {
            val list = s.sessionsOn(today)
            if (list.isEmpty()) Hint(tr("Nothing yet.", "Noch nichts."))
            list.forEach { se ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(colorOf(s.placeOf(se).color)); Spacer(Modifier.width(8.dp))
                    Text("${fmtTime(se.startTime)} – ${se.endTime?.let(::fmtTime) ?: tr("now", "jetzt")}  ${placeName(s.placeOf(se))}", modifier = Modifier.weight(1f))
                    Text(fmtDur(s.worked(se, now)) + " h")
                }
            }
            TextButton(onClick = { openDay(today) }) { Text(tr("Edit day", "Tag bearbeiten")) }
        }
        Section(tr("What I did", "Was ich gemacht habe")) { TasksEditor(app, s, today, now) }
    }
    if (reportSick) SickDialog(app) { reportSick = false }
}

@Composable
fun SickDialog(app: DesktopApp, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var from by remember { mutableStateOf(LocalDate.now().toString()) }
    var until by remember { mutableStateOf(LocalDate.now().toString()) }
    var sending by remember { mutableStateOf(false) }
    val f = runCatching { LocalDate.parse(from) }.getOrNull()
    val u = runCatching { LocalDate.parse(until) }.getOrNull()
    val missing = app.sickService.missing()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(tr("Report sick", "Krank melden")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.width(520.dp)) {
                if (missing != null) {
                    Text(tr("Fill in your profile and the company mail in Settings first.", "Fülle zuerst in den Einstellungen Profil und Firmen-Mail aus."), color = MaterialTheme.colorScheme.error)
                    return@Column
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(from, { from = it }, label = { Text(tr("Sick from (yyyy-mm-dd)", "Krank ab (JJJJ-MM-TT)")) }, isError = f == null, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(until, { until = it }, label = { Text(tr("Expected until", "Voraussichtlich bis")) }, isError = u == null || (f != null && u.isBefore(f)), singleLine = true, modifier = Modifier.weight(1f))
                }
                if (f != null && u != null && !u.isBefore(f)) {
                    val mail = app.sickService.preview(f, u)
                    Text(tr("Mail to ", "Mail an ") + mail.to, fontSize = 12.sp)
                    Card { Column(Modifier.padding(10.dp).heightIn(max = 260.dp).verticalScroll(rememberScrollState())) { Text(mail.subject, fontWeight = FontWeight.Medium); Text(mail.body) } }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = missing == null && !sending && f != null && u != null && !u.isBefore(f),
                onClick = {
                    sending = true
                    scope.launch {
                        runCatching { app.sickService.reportSick(f!!, u!!) }
                            .onSuccess { app.message(tr("Sick leave mail sent", "Krankmeldung gesendet")); onClose() }
                            .onFailure { app.message(tr("Mail not sent: ", "Mail nicht gesendet: ") + it.message) }
                        sending = false
                    }
                },
            ) { Text(if (sending) tr("Sending…", "Wird gesendet…") else tr("Send", "Senden")) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(tr("Cancel", "Abbrechen")) } },
    )
}

// ---- What I did ----

private data class Draft(val key: Long, val text: String, val time: String, val activityId: Long, val source: String?)
private var draftKey = -1L

@Composable
fun TasksEditor(app: DesktopApp, s: Snapshot, date: LocalDate, now: Long) {
    val stored = s.tasksOn(date)
    fun toDrafts(l: List<DayTask>) = l.map { Draft(it.id, it.text, it.minutes?.let { m -> fmtDur(m * 60_000L) } ?: "", it.activityId, it.source) }
    var rows by remember(date) { mutableStateOf(toDrafts(stored)) }
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(stored) { if (!editing) rows = toDrafts(stored) }
    fun content(l: List<Draft>) = l.filter { it.text.isNotBlank() }.map { Triple(it.text.trim(), parseDuration(it.time), it.activityId) }
    LaunchedEffect(rows) {
        delay(700)
        if (content(rows) != stored.map { Triple(it.text.trim(), it.minutes, it.activityId) } && rows.all { it.time.isBlank() || parseDuration(it.time) != null }) {
            app.repo.setTasks(date, rows.filter { it.text.isNotBlank() }.map {
                DayTask(date = date.toString(), position = 0, text = it.text, minutes = parseDuration(it.time)?.takeIf { m -> m > 0 }, activityId = it.activityId, source = it.source)
            })
            editing = false
        }
    }
    fun update(key: Long, f: (Draft) -> Draft) { editing = true; rows = rows.map { if (it.key == key) f(it) else it } }

    rows.forEach { r ->
        key(r.key) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val a = s.activity(r.activityId)
                Dropdown(activityName(a), s.activeActivities, ::activityName, { na -> update(r.key) { it.copy(activityId = na.id, source = null) } }) { o -> Dot(colorOf(o.color)) }
                OutlinedTextField(r.text, { t -> update(r.key) { it.copy(text = t, source = null) } }, singleLine = true, modifier = Modifier.weight(1f), placeholder = { Text(tr("What you did", "Was du gemacht hast")) })
                OutlinedTextField(
                    r.time, { t -> update(r.key) { it.copy(time = t, source = null) } }, singleLine = true, modifier = Modifier.width(90.dp),
                    placeholder = { Text("h:mm") }, isError = r.time.isNotBlank() && parseDuration(r.time) == null,
                )
                IconButton(onClick = { editing = true; rows = rows.filter { it.key != r.key } }) { Icon(Icons.Filled.Close, tr("Remove", "Entfernen")) }
            }
        }
    }
    val worked = s.workedOn(date, now)
    val assigned = rows.sumOf { (parseDuration(it.time) ?: 0).coerceAtLeast(0) * 60_000L }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { editing = true; rows = rows + Draft(draftKey--, "", "", rows.lastOrNull()?.activityId ?: Activity.WORK, null) }) {
            Icon(Icons.Filled.Add, null); Text(tr("Add a point", "Punkt hinzufügen"))
        }
        val open = (worked - assigned).coerceAtLeast(0)
        if (open >= 60_000 && rows.any { it.time.isBlank() && it.text.isNotBlank() }) {
            TextButton(onClick = {
                val target = rows.last { it.time.isBlank() && it.text.isNotBlank() }
                update(target.key) { it.copy(time = fmtDur(open), source = null) }
            }) { Text(tr("Give the rest (", "Rest zuordnen (") + fmtDur(open) + ")") }
        }
        Spacer(Modifier.weight(1f))
        if (worked > 0 || assigned > 0) Hint(fmtDur(assigned) + tr(" of ", " von ") + fmtDur(worked) + tr(" h assigned", " h zugeordnet"))
    }
}

// ---- Week ----

@Composable
fun WeekView(app: DesktopApp, s: Snapshot, now: Long, openDay: (LocalDate) -> Unit) {
    val clipboard = LocalClipboardManager.current
    val today = LocalDate.now()
    var monday by remember { mutableStateOf(today.minusDays(today.dayOfWeek.value - 1L)) }
    val days = (0L..6L).map { monday.plusDays(it) }
    val worked = days.sumOf { s.workedOn(it, now) }
    val targetSoFar = days.filter { !it.isAfter(today) }.sumOf { s.targetOn(it) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { monday = monday.minusWeeks(1) }) { Icon(Icons.Filled.ChevronLeft, null) }
            Text(tr("Week ", "KW ") + monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) + " · " + DATE_FMT.format(monday) + " – " + DATE_FMT.format(monday.plusDays(6)), style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = { monday = monday.plusWeeks(1) }) { Icon(Icons.Filled.ChevronRight, null) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                val sb = StringBuilder(tr("Week ", "KW ") + monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) + "\n" + tr("Worked: ", "Gearbeitet: ") + fmtDur(worked) + " h\n")
                for (d in days) {
                    val pts = s.notePoints(d)
                    if (pts.isEmpty() && s.workedOn(d, now) == 0L) continue
                    sb.append('\n').append(SHORT_FMT.format(d)).append(" (").append(fmtDur(s.workedOn(d, now))).append(" h)\n")
                    pts.forEach { sb.append("- ").append(it).append('\n') }
                }
                clipboard.setText(AnnotatedString(sb.toString()))
                app.message(tr("Week copied", "Woche kopiert"))
            }) { Icon(Icons.Filled.ContentCopy, null); Spacer(Modifier.width(6.dp)); Text(tr("Copy as text", "Als Text kopieren")) }
        }
        Text(tr("Worked ", "Gearbeitet ") + fmtDur(worked) + " h · " + fmtSigned(worked - targetSoFar) + tr(" against the target so far", " gegenüber dem Soll bis heute"))
        days.forEach { d ->
            Card(Modifier.fillMaxWidth().clickable { openDay(d) }) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(SHORT_FMT.format(d), fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), color = if (d == today) MaterialTheme.colorScheme.primary else Color.Unspecified)
                        val type = s.dayType(d)
                        if (type != DayType.WORK) { AssistChip(onClick = { openDay(d) }, label = { Text(dayTypeName(type)) }); Spacer(Modifier.width(8.dp)) }
                        val w = s.workedOn(d, now)
                        val t = s.targetOn(d)
                        if (w > 0 || (t > 0 && !d.isAfter(today))) Text(fmtDur(w) + " h  " + if (d.isAfter(today) || d == today) "" else fmtSigned(w - t))
                    }
                    s.notePoints(d).forEach { Text("• $it", fontSize = 13.sp) }
                }
            }
        }
    }
}

// ---- Day ----

@Composable
fun DayView(app: DesktopApp, s: Snapshot, date: LocalDate, now: Long, onDay: (LocalDate) -> Unit, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var newStart by remember(date) { mutableStateOf("08:00") }
    var newEnd by remember(date) { mutableStateOf("16:00") }
    var newPlace by remember(date) { mutableStateOf(s.activePlaces.firstOrNull()) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, tr("Back", "Zurück")) }
            IconButton(onClick = { onDay(date.minusDays(1)) }) { Icon(Icons.Filled.ChevronLeft, null) }
            Text(DAY_FMT.format(date), style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = { onDay(date.plusDays(1)) }) { Icon(Icons.Filled.ChevronRight, null) }
        }
        Choice(DayType.entries, s.dayType(date), ::dayTypeName) { t -> scope.launch { app.repo.setDayType(date, t) } }
        val worked = s.workedOn(date, now)
        val target = s.targetOn(date)
        Text(tr("Worked ", "Gearbeitet ") + fmtDur(worked) + " h · " + tr("target ", "Soll ") + fmtDur(target) + " h · " + fmtSigned(worked - target))

        Section(tr("Entries", "Einträge")) {
            s.sessionsOn(date).forEach { se -> key(se.id) { EntryRow(app, s, se, date) } }
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(newStart, { newStart = it }, label = { Text(tr("From", "Von")) }, singleLine = true, modifier = Modifier.width(100.dp), isError = parseTime(newStart) == null)
                OutlinedTextField(newEnd, { newEnd = it }, label = { Text(tr("To", "Bis")) }, singleLine = true, modifier = Modifier.width(100.dp), isError = parseTime(newEnd) == null)
                Dropdown(newPlace?.let(::placeName) ?: "?", s.activePlaces, ::placeName, { newPlace = it }) { p -> Dot(colorOf(p.color)) }
                Button(
                    enabled = parseTime(newStart) != null && parseTime(newEnd) != null && newPlace != null,
                    onClick = { scope.launch { app.repo.addSession(date, parseTime(newStart)!!, parseTime(newEnd)!!, newPlace!!.id) } },
                ) { Text(tr("Add entry", "Eintrag hinzufügen")) }
            }
        }
        Section(tr("What I did", "Was ich gemacht habe")) { TasksEditor(app, s, date, now) }
    }
}

@Composable
private fun EntryRow(app: DesktopApp, s: Snapshot, se: WorkSession, date: LocalDate) {
    val scope = rememberCoroutineScope()
    var start by remember(se.startTime) { mutableStateOf(fmtTime(se.startTime)) }
    var end by remember(se.endTime) { mutableStateOf(se.endTime?.let(::fmtTime) ?: "") }
    LaunchedEffect(start, end) {
        delay(800)
        val st = parseTime(start) ?: return@LaunchedEffect
        val newStart = TimeCalc.millisOf(date, st)
        val newEnd = if (end.isBlank()) null else parseTime(end)?.let { TimeCalc.millisOnOrAfter(date, it, newStart) } ?: return@LaunchedEffect
        if (newStart != se.startTime || newEnd != se.endTime) app.repo.updateSession(se.copy(startTime = newStart, endTime = newEnd))
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Dot(colorOf(s.placeOf(se).color))
            OutlinedTextField(start, { start = it }, singleLine = true, modifier = Modifier.width(90.dp), isError = parseTime(start) == null)
            Text("–")
            OutlinedTextField(end, { end = it }, singleLine = true, modifier = Modifier.width(90.dp), placeholder = { Text(tr("now", "jetzt")) }, isError = end.isNotBlank() && parseTime(end) == null)
            Dropdown(placeName(s.placeOf(se)), s.activePlaces, ::placeName, { p -> scope.launch { app.repo.updateSession(se.copy(placeId = p.id)) } }) { p -> Dot(colorOf(p.color)) }
            if (se.source != null) AssistChip(onClick = {}, label = { Text(tr("from calendar", "aus Kalender")) })
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                scope.launch { app.repo.addBreak(se.id, se.startTime + 3 * 3_600_000L, se.startTime + 3 * 3_600_000L + 30 * 60_000L) }
            }) { Text(tr("+ break", "+ Pause")) }
            IconButton(onClick = { scope.launch { app.repo.deleteSession(se) } }) { Icon(Icons.Filled.Delete, tr("Delete", "Löschen")) }
        }
        s.breaksOf(se).forEach { b -> key(b.id) { BreakRow(app, b, date) } }
    }
}

@Composable
private fun BreakRow(app: DesktopApp, b: BreakEntry, date: LocalDate) {
    val scope = rememberCoroutineScope()
    var start by remember(b.startTime) { mutableStateOf(fmtTime(b.startTime)) }
    var end by remember(b.endTime) { mutableStateOf(b.endTime?.let(::fmtTime) ?: "") }
    LaunchedEffect(start, end) {
        delay(800)
        val st = parseTime(start) ?: return@LaunchedEffect
        val newStart = TimeCalc.millisOf(date, st)
        val newEnd = if (end.isBlank()) null else parseTime(end)?.let { TimeCalc.millisOnOrAfter(date, it, newStart) } ?: return@LaunchedEffect
        if (newStart != b.startTime || newEnd != b.endTime) app.repo.updateBreak(b.copy(startTime = newStart, endTime = newEnd))
    }
    Row(Modifier.padding(start = 32.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Filled.Coffee, null, modifier = Modifier.size(18.dp))
        OutlinedTextField(start, { start = it }, singleLine = true, modifier = Modifier.width(90.dp), isError = parseTime(start) == null)
        Text("–")
        OutlinedTextField(end, { end = it }, singleLine = true, modifier = Modifier.width(90.dp), isError = end.isNotBlank() && parseTime(end) == null)
        IconButton(onClick = { scope.launch { app.repo.deleteBreak(b) } }) { Icon(Icons.Filled.Close, tr("Remove break", "Pause entfernen")) }
    }
}

/** Month names in the app language. */
fun monthName(m: Int, short: Boolean = true): String =
    java.time.Month.of(m).getDisplayName(if (short) TextStyle.SHORT else TextStyle.FULL, LOCALE).trimEnd('.')
