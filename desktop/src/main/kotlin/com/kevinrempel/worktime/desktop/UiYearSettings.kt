package com.kevinrempel.worktime.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.data.*
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtSigned
import com.kevinrempel.worktime.fmtTime
import com.kevinrempel.worktime.parseDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import javax.swing.JFileChooser

private fun days(v: Double) = if (v == Math.floor(v)) v.toLong().toString() else String.format(LOCALE, "%.1f", v)

// ---- Year ----

@Composable
fun YearView(s: Snapshot, now: Long, openDay: (LocalDate) -> Unit) {
    val today = LocalDate.now()
    var year by remember { mutableStateOf(today.year) }
    var statsMonth by remember { mutableStateOf(0) }
    val months = (1..12).map { s.monthSummary(YearMonth.of(year, it), today, now) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { year--; statsMonth = 0 }) { Icon(Icons.Filled.ChevronLeft, null) }
            Text(year.toString(), style = MaterialTheme.typography.headlineSmall)
            IconButton(onClick = { year++; statsMonth = 0 }) { Icon(Icons.Filled.ChevronRight, null) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val v = s.vacationYear(year, today)
            Section(tr("Vacation", "Urlaub"), Modifier.weight(1f)) {
                Text(days(v.remaining) + tr(" days left", " Tage übrig"), fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = if (v.remaining < 0) MaterialTheme.colorScheme.error else Color.Unspecified)
                Text(tr("Allowance ", "Anspruch ") + days(v.allowance) + " · " + tr("carried over ", "Übertrag ") + days(v.carriedOver))
                Text(tr("Taken ", "Genommen ") + v.taken + " · " + tr("planned ", "geplant ") + v.planned)
            }
            Section(tr("Year", "Jahr"), Modifier.weight(1f)) {
                val worked = months.sumOf { it.worked }
                Text(fmtDur(worked) + " h", fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
                Text(tr("Target ", "Soll ") + fmtDur(months.sumOf { it.target }) + " h · " + fmtSigned(months.sumOf { it.difference }) + tr(" so far", " bis heute"))
                val last = minOf(LocalDate.of(year, 12, 31), today)
                if (!last.isBefore(s.settings.trackingStart)) Text(tr("Overtime balance ", "Überstundenkonto ") + fmtSigned(s.balanceUntil(last, now)))
            }
        }
        Section(tr("Months", "Monate")) {
            val head = listOf(tr("Month", "Monat"), tr("Work", "Arb."), tr("Vac", "Url."), tr("Sick", "Kr."), tr("Off", "Frei"), tr("Target", "Soll"), tr("Worked", "Ist"), "±")
            TableRow(head, bold = true)
            months.forEach { m ->
                HorizontalDivider()
                val future = m.month.atDay(1).isAfter(today)
                TableRow(
                    listOf(monthName(m.month.monthValue, short = false), "${m.workdays}", "${m.vacation}", "${m.sick}", "${m.daysOff}", fmtDur(m.target),
                        if (future) "–" else fmtDur(m.worked), if (future) "" else fmtSigned(m.difference)),
                    onClick = { statsMonth = m.month.monthValue },
                )
            }
            HorizontalDivider()
            TableRow(
                listOf(tr("Total", "Summe"), "${months.sumOf { it.workdays }}", "${months.sumOf { it.vacation }}", "${months.sumOf { it.sick }}",
                    "${months.sumOf { it.daysOff }}", fmtDur(months.sumOf { it.target }), fmtDur(months.sumOf { it.worked }), fmtSigned(months.sumOf { it.difference })),
                bold = true,
            )
        }
        Section(tr("Statistics", "Statistik")) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (0..12).forEach { m ->
                    FilterChip(selected = statsMonth == m, onClick = { statsMonth = m }, label = { Text(if (m == 0) year.toString() else monthName(m)) })
                }
            }
            val dates = (if (statsMonth == 0) (1..12) else listOf(statsMonth)).flatMap { m -> YearMonth.of(year, m).let { ym -> (1..ym.lengthOfMonth()).map(ym::atDay) } }
            Stats(s, dates, now)
        }
    }
}

@Composable
private fun TableRow(cells: List<String>, bold: Boolean = false, onClick: (() -> Unit)? = null) {
    val weights = listOf(1.6f, 0.7f, 0.7f, 0.7f, 0.7f, 1f, 1f, 1f)
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 6.dp)) {
        cells.forEachIndexed { i, c ->
            Text(c, Modifier.weight(weights[i]), fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, textAlign = if (i == 0) TextAlign.Start else TextAlign.End)
        }
    }
}

@Composable
private fun Bar(label: String, ms: Long, total: Long, color: Color) {
    val share = if (total > 0) ms.toFloat() / total else 0f
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row {
            Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(fmtDur(ms) + " h   " + Math.round(share * 100) + " %")
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(color))
        }
    }
}

@Composable
private fun Stats(s: Snapshot, dates: List<LocalDate>, now: Long) {
    val worked = dates.sumOf { s.workedOn(it, now) }
    if (worked == 0L) { Hint(tr("No time recorded in this period.", "Keine Zeit in diesem Zeitraum erfasst.")); return }
    val daysWorked = dates.count { s.workedOn(it, now) > 0 }
    val unassigned = s.unassigned(dates, now)
    Text(tr("Days worked ", "Arbeitstage ") + daysWorked + " · " + tr("per day ", "pro Tag ") + fmtDur(worked / daysWorked.coerceAtLeast(1)) + " h · " +
        tr("assigned ", "zugeordnet ") + (100 * (worked - unassigned) / worked) + " %")
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("By activity", "Nach Tätigkeit"), fontWeight = FontWeight.Medium)
            s.byActivity(dates).filterValues { it > 0 }.forEach { (a, ms) -> Bar(activityName(a), ms, worked, colorOf(a.color)) }
            if (unassigned > 0) Bar(tr("Not assigned", "Nicht zugeordnet"), unassigned, worked, MaterialTheme.colorScheme.outline)
            Text(tr("By place", "Nach Ort"), fontWeight = FontWeight.Medium)
            s.byPlace(dates, now).filterValues { it > 0 }.forEach { (p, ms) -> Bar(placeName(p), ms, worked, colorOf(p.color)) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr("By task", "Nach Aufgabe"), fontWeight = FontWeight.Medium)
            val tasks = s.byTask(dates)
            tasks.take(25).forEach { t ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(colorOf(s.activity(t.activityId).color)); Spacer(Modifier.width(8.dp))
                    Text(t.text, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(fmtDur(t.millis) + " h")
                }
            }
            if (tasks.size > 25) Hint(tr("and ${tasks.size - 25} more", "und ${tasks.size - 25} weitere"))
        }
    }
}

// ---- Settings ----

@Composable
fun SettingsView(app: DesktopApp, s: Snapshot) {
    val scope = rememberCoroutineScope()
    val st = s.settings
    fun update(f: (AppSettings) -> AppSettings) = app.repo.updateSettings(f)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp).widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {

        // Sync
        val sync by app.sync.collectAsState()
        Section(tr("Sync with the phone", "Abgleich mit dem Handy")) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(sync.folder ?: tr("No folder chosen", "Kein Ordner gewählt"), Modifier.weight(1f))
                Button(onClick = {
                    val chooser = JFileChooser(sync.folder ?: System.getProperty("user.home")).apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY }
                    if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) app.setSyncFolder(chooser.selectedFile.absolutePath)
                }) { Text(tr("Choose folder…", "Ordner wählen…")) }
                if (sync.folder != null) {
                    OutlinedButton(onClick = { scope.launch { app.syncNow() } }, enabled = !sync.running) { Text(tr("Sync now", "Jetzt abgleichen")) }
                    TextButton(onClick = { app.setSyncFolder(null) }) { Text(tr("Stop", "Beenden")) }
                }
            }
            Text(
                when {
                    sync.folder == null -> tr("Choose the same folder the phone uses, e.g. ~/Nextcloud/WorkTime synced by the Nextcloud desktop client.", "Wähle denselben Ordner wie auf dem Handy, z. B. ~/Nextcloud/WorkTime, den der Nextcloud-Client abgleicht.")
                    sync.running -> tr("Syncing…", "Wird abgeglichen…")
                    sync.error != null -> tr("Failed: ", "Fehlgeschlagen: ") + sync.error
                    sync.lastSync > 0 -> tr("Last sync ", "Zuletzt ") + fmtTime(sync.lastSync) + (if (sync.devices.isEmpty()) tr(" · no other device yet", " · noch kein anderes Gerät") else tr(" · with ", " · mit ") + sync.devices.joinToString())
                    else -> tr("Not synced yet", "Noch nicht abgeglichen")
                },
                fontSize = 13.sp, color = if (sync.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Field(tr("Name of this computer", "Name dieses Computers"), app.config.deviceName, { app.config.set("deviceName", it.trim().ifBlank { null }) })
        }

        ContractsSettings(app, s)

        Section(tr("Company days off (every year)", "Betriebsfreie Tage (jedes Jahr)")) {
            s.companyDays.forEach { md ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val (m, d) = md.split("-").map { it.toInt() }
                    Text("$d. ${monthName(m, short = false)}", Modifier.weight(1f))
                    TextButton(onClick = { scope.launch { app.repo.removeCompanyDay(md) } }) { Text(tr("Remove", "Entfernen")) }
                }
            }
            var input by remember { mutableStateOf("") }
            val parsed = runCatching {
                val (d, m) = input.trim().trimEnd('.').split('.', '/', '-').map { it.toInt() }
                LocalDate.of(2024, m, d)
            }.getOrNull()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(input, { input = it }, label = { Text(tr("Day.month, e.g. 24.12.", "Tag.Monat, z. B. 24.12.")) }, singleLine = true, isError = input.isNotBlank() && parsed == null)
                Button(enabled = parsed != null, onClick = { scope.launch { app.repo.addCompanyDay(Snapshot.monthDay(parsed!!)) }; input = "" }) { Text(tr("Add", "Hinzufügen")) }
            }
            Hint(tr("No target and no vacation day used, every year.", "Kein Soll und kein Urlaubstag verbraucht, jedes Jahr."))
        }

        Section(tr("Places", "Orte")) {
            s.places.forEach { p ->
                key(p.id) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Dropdown("●", COLOR_KEYS, { it }, { c -> scope.launch { app.repo.savePlace(p.copy(color = c)) } }) { c -> Dot(colorOf(c)) }
                        Field(tr("Name", "Name"), placeName(p), { n -> scope.launch { app.repo.savePlace(p.copy(name = n.trim())) } }, Modifier.weight(1f))
                        FilterChip(selected = p.sideTrip, onClick = { scope.launch { app.repo.savePlace(p.copy(sideTrip = !p.sideTrip)) } }, label = { Text(tr("Side trip", "Abstecher")) })
                        TextButton(onClick = { scope.launch { app.repo.savePlace(p.copy(archived = !p.archived)) } }) { Text(if (p.archived) tr("Restore", "Wiederherstellen") else tr("Archive", "Archivieren")) }
                    }
                }
            }
            TextButton(onClick = { scope.launch { app.repo.savePlace(Place(name = tr("New place", "Neuer Ort"), icon = "work", color = "sand")) } }) { Text(tr("+ Add a place", "+ Ort hinzufügen")) }
        }

        Section(tr("Activities", "Tätigkeiten")) {
            s.activities.forEach { a ->
                key(a.id) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Dropdown("●", COLOR_KEYS, { it }, { c -> scope.launch { app.repo.saveActivity(a.copy(color = c)) } }) { c -> Dot(colorOf(c)) }
                        Field(tr("Name", "Name"), activityName(a), { n -> scope.launch { app.repo.saveActivity(a.copy(name = n.trim())) } }, Modifier.weight(1f))
                        TextButton(onClick = { scope.launch { app.repo.saveActivity(a.copy(archived = !a.archived)) } }) { Text(if (a.archived) tr("Restore", "Wiederherstellen") else tr("Archive", "Archivieren")) }
                    }
                }
            }
            TextButton(onClick = { scope.launch { app.repo.saveActivity(Activity(name = tr("New activity", "Neue Tätigkeit"), icon = "work", color = "sand")) } }) { Text(tr("+ Add an activity", "+ Tätigkeit hinzufügen")) }
        }

        Section(tr("Overtime and holidays", "Überstunden und Feiertage")) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(tr("Count from (yyyy-mm-dd)", "Zählen ab (JJJJ-MM-TT)"), st.trackingStart.toString(), { v -> update { it.copy(trackingStart = LocalDate.parse(v.trim())) } }, Modifier.weight(1f), valid = { runCatching { LocalDate.parse(it.trim()) }.isSuccess })
                Field(tr("Starting balance (h:mm)", "Startsaldo (h:mm)"), fmtSigned(st.startingBalanceMinutes * 60_000L), { v -> update { it.copy(startingBalanceMinutes = parseDuration(v)!!) } }, Modifier.weight(1f), valid = { parseDuration(it) != null })
                Field(tr("Vacation carried over (days)", "Urlaubsübertrag (Tage)"), days(st.vacationCarryOverDays), { v -> update { it.copy(vacationCarryOverDays = v.replace(',', '.').toDouble()) } }, Modifier.weight(1f), valid = { it.replace(',', '.').toDoubleOrNull() != null })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Public holidays of Lower Saxony", "Feiertage in Niedersachsen"), Modifier.weight(1f))
                Switch(st.holidaysEnabled, { on -> update { it.copy(holidaysEnabled = on) } })
            }
        }

        Section(tr("Profile", "Profil")) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(tr("Name", "Name"), st.profile.name, { v -> update { it.copy(profile = it.profile.copy(name = v.trim())) } }, Modifier.weight(1f))
                Field(tr("Date of birth (yyyy-mm-dd)", "Geburtsdatum (JJJJ-MM-TT)"), st.profile.birthDate, { v -> update { it.copy(profile = it.profile.copy(birthDate = v.trim())) } }, Modifier.weight(1f),
                    valid = { it.isBlank() || runCatching { LocalDate.parse(it.trim()) }.isSuccess })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(tr("Health insurance number", "Krankenversicherungsnummer"), st.profile.insuranceNumber, { v -> update { it.copy(profile = it.profile.copy(insuranceNumber = v.trim())) } }, Modifier.weight(1f))
                Field(tr("Secretary's email", "E-Mail des Sekretariats"), st.profile.secretaryEmail, { v -> update { it.copy(profile = it.profile.copy(secretaryEmail = v.trim())) } }, Modifier.weight(1f))
            }
        }

        Section(tr("Company mail", "Firmen-Mail")) {
            val m = st.mail
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(tr("SMTP server", "SMTP-Server"), m.host, { v -> update { it.copy(mail = it.mail.copy(host = v.trim())) } }, Modifier.weight(1f), placeholder = "smtp.example.org")
                Field(tr("Port", "Port"), m.port.toString(), { v -> update { it.copy(mail = it.mail.copy(port = v.trim().toInt())) } }, Modifier.width(110.dp), valid = { it.trim().toIntOrNull() in 1..65535 })
                Choice(listOf("STARTTLS", "SSL"), m.security, { it }) { sec -> update { it.copy(mail = it.mail.copy(security = sec, port = if (sec == "SSL") 465 else 587)) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(tr("User name", "Benutzername"), m.user, { v -> update { it.copy(mail = it.mail.copy(user = v.trim())) } }, Modifier.weight(1f))
                Field(
                    tr("Password", "Passwort"), "", { v -> app.config.set("mailPassword", v.ifEmpty { null }) }, Modifier.weight(1f), password = true,
                    placeholder = if (app.config["mailPassword"] != null) tr("saved; type to replace", "gespeichert; zum Ersetzen tippen") else null,
                )
                Field(tr("Sender address", "Absenderadresse"), m.from, { v -> update { it.copy(mail = it.mail.copy(from = v.trim())) } }, Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr("Language of the mails", "Sprache der Mails"))
                Choice(listOf("de", "en"), m.language, { if (it == "de") "Deutsch" else "English" }) { l -> update { it.copy(mail = it.mail.copy(language = l)) } }
                Spacer(Modifier.weight(1f))
                Text(tr("Mail when work starts again", "Mail bei Arbeitsaufnahme"))
                Switch(m.resumeMail, { on -> update { it.copy(mail = it.mail.copy(resumeMail = on)) } })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Hint(tr("The password is kept on this computer only (~/.config/worktime, readable only by you) and never synced.", "Das Passwort bleibt nur auf diesem Computer (~/.config/worktime, nur für dich lesbar) und wird nie abgeglichen."))
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = {
                    scope.launch {
                        runCatching { app.sickService.sendTest() }
                            .onSuccess { app.message(tr("Test mail sent", "Testmail gesendet")) }
                            .onFailure { app.message(tr("Mail not sent: ", "Mail nicht gesendet: ") + it.message) }
                    }
                }) { Text(tr("Send test mail", "Testmail senden")) }
            }
        }

        BackupSettings(app)
        Hint(tr("Calendars are imported on the phone (Settings › Calendar) and arrive here through the sync.", "Kalender werden auf dem Handy übernommen (Einstellungen › Kalender) und kommen über den Abgleich hierher."))
    }
}

@Composable
private fun ContractsSettings(app: DesktopApp, s: Snapshot) {
    val scope = rememberCoroutineScope()
    Section(tr("Contracts", "Verträge")) {
        if (s.contracts.isEmpty()) Hint(tr("No contract yet: the phone's contracts arrive with the sync, or add one here.", "Noch kein Vertrag: die Verträge vom Handy kommen mit dem Abgleich, oder lege hier einen an."))
        s.contracts.sortedByDescending { it.from }.forEach { c -> key(c.id) { ContractEditor(app, s, c) } }
        TextButton(onClick = {
            val latest = s.contracts.maxByOrNull { it.from }
            val from = latest?.until?.plusDays(1) ?: LocalDate.now()
            scope.launch {
                // A new contract ends an open-ended earlier one the day before, as on the phone.
                if (latest != null && latest.until == null && latest.from.isBefore(from)) app.repo.saveContract(latest.copy(validUntil = from.minusDays(1).toString()))
                app.repo.saveContract(Contract(validFrom = from.toString(), targets = latest?.targets ?: Contract.joinTargets(s.settings.dailyTargetMinutes), vacationDays = latest?.vacationDays ?: 0.0))
            }
        }) { Text(tr("+ Add a contract (from today)", "+ Vertrag hinzufügen (ab heute)")) }
    }
}

@Composable
private fun ContractEditor(app: DesktopApp, s: Snapshot, c: Contract) {
    val scope = rememberCoroutineScope()
    fun save(n: Contract) = scope.launch {
        val overlap = app.repo.overlappingContract(n)
        when {
            n.until?.isBefore(n.from) == true -> app.message(tr("The end must not be before the start", "Das Ende darf nicht vor dem Beginn liegen"))
            overlap != null -> app.message(tr("Overlaps the contract from ", "Überschneidet sich mit dem Vertrag vom ") + overlap.validFrom)
            else -> app.repo.saveContract(n)
        }
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(tr("Name", "Name"), c.name, { save(c.copy(name = it.trim())) }, Modifier.weight(1f))
                Field(tr("From", "Ab"), c.validFrom, { save(c.copy(validFrom = LocalDate.parse(it.trim()).toString())) }, Modifier.width(150.dp), valid = { runCatching { LocalDate.parse(it.trim()) }.isSuccess })
                Field(tr("Until (empty = open)", "Bis (leer = offen)"), c.validUntil ?: "", { v -> save(c.copy(validUntil = v.trim().ifBlank { null }?.let { LocalDate.parse(it).toString() })) }, Modifier.width(170.dp),
                    valid = { it.isBlank() || runCatching { LocalDate.parse(it.trim()) }.isSuccess })
                Field(tr("Vacation days/year", "Urlaubstage/Jahr"), days(c.vacationDays), { v -> save(c.copy(vacationDays = v.replace(',', '.').toDouble())) }, Modifier.width(150.dp),
                    valid = { it.replace(',', '.').toDoubleOrNull() != null })
                IconButton(onClick = { scope.launch { app.repo.deleteContract(c) } }) { Icon(Icons.Filled.Delete, tr("Delete", "Löschen")) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                val minutes = c.dailyTargetMinutes
                DayOfWeek.entries.forEachIndexed { i, d ->
                    Field(d.getDisplayName(TextStyle.SHORT, LOCALE), fmtDur(minutes[i] * 60_000L), { v ->
                        save(c.copy(targets = Contract.joinTargets(minutes.toMutableList().also { it[i] = parseDuration(v)!!.coerceIn(0, 24 * 60) })))
                    }, Modifier.weight(1f), valid = { (parseDuration(it) ?: -1) >= 0 })
                }
                Text("= " + fmtDur(c.weeklyMinutes * 60_000L) + tr(" h/week", " h/Woche"), Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun BackupSettings(app: DesktopApp) {
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<BackupData?>(null) }
    Section(tr("Backup", "Sicherung")) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val chooser = JFileChooser().apply { selectedFile = File("worktime-backup-${LocalDate.now()}.json") }
                if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) scope.launch {
                    runCatching {
                        val json = BackupCodec.encode(app.repo.exportBackup("desktop"))
                        withContext(Dispatchers.IO) { chooser.selectedFile.writeText(json) }
                    }.onSuccess { app.message(tr("Backup saved", "Sicherung gespeichert")) }
                        .onFailure { app.message(tr("Backup failed: ", "Sicherung fehlgeschlagen: ") + it.message) }
                }
            }) { Text(tr("Save a backup file…", "Sicherungsdatei speichern…")) }
            OutlinedButton(onClick = {
                val chooser = JFileChooser()
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) scope.launch {
                    runCatching { withContext(Dispatchers.IO) { BackupCodec.decode(chooser.selectedFile.readText()) } }
                        .onSuccess { pending = it }
                        .onFailure { app.message(tr("Can't use this file: ", "Diese Datei geht nicht: ") + it.message) }
                }
            }) { Text(tr("Restore from a backup…", "Aus Sicherung wiederherstellen…")) }
        }
    }
    pending?.let { d ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(tr("Restore this backup?", "Diese Sicherung wiederherstellen?")) },
            text = {
                Text(
                    tr("Backup from ", "Sicherung vom ") + Instant.ofEpochMilli(d.createdAt).atZone(ZoneId.systemDefault()).toLocalDate() +
                        tr(" with ${d.sessions.size} entries. Everything here is replaced, and the sync passes it on to the other devices.", " mit ${d.sessions.size} Einträgen. Alles hier wird ersetzt, und der Abgleich gibt es an die anderen Geräte weiter."),
                )
            },
            confirmButton = { Button(onClick = { val x = d; pending = null; scope.launch { app.repo.restoreBackup(x); app.message(tr("Backup restored", "Sicherung wiederhergestellt")) } }) { Text(tr("Replace", "Ersetzen")) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(tr("Cancel", "Abbrechen")) } },
        )
    }
}
