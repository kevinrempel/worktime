package com.kevinrempel.worktime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.Contract
import com.kevinrempel.worktime.fmtDur
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale

/** "30", "27.5" or "27,5" → days; null if not a number. */
private fun parseDays(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { !it.isNaN() }

/** 30.0 → "30", 27.5 → "27.5" (with the language's decimal sign). */
fun fmtDays(d: Double, locale: Locale): String =
    if (d == Math.floor(d)) d.toLong().toString() else String.format(locale, "%.1f", d)

@Composable
private fun contractTitle(c: Contract): String = c.name.ifBlank { stringResource(R.string.contract_default_name) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContractsScreen(vm: MainViewModel, onBack: () -> Unit, onEdit: (Long) -> Unit) {
    val snap by vm.snapshot.collectAsState()
    val ctx = LocalContext.current
    val dateFmt = rememberFmt(R.string.fmt_day_month_year)
    Scaffold(
        containerColor = wt.bg,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.contracts_title), fontWeight = FontWeight.Medium) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = wt.bg, scrolledContainerColor = wt.bg),
            )
        },
    ) { inner ->
        val s = snap ?: return@Scaffold
        val today = LocalDate.now()
        Column(
            Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Hint(stringResource(R.string.contracts_intro))
            s.contracts.sortedByDescending { it.from }.forEach { c ->
                val current = c.covers(today)
                WtCard(onClick = { onEdit(c.id) }) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(contractTitle(c), color = wt.ink, fontWeight = FontWeight.Medium)
                                if (current) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        stringResource(R.string.contract_current), color = wt.onLav, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(wt.lav).padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Text(
                                dateFmt.format(c.from) + " – " + (c.until?.let { dateFmt.format(it) } ?: stringResource(R.string.contract_open_end)),
                                color = wt.ink2, fontSize = 12.sp,
                            )
                            Text(
                                stringResource(
                                    R.string.contract_summary, fmtDur(c.weeklyMinutes * 60_000L), c.workdaysPerWeek,
                                    fmtDays(c.vacationDays, ctx.locale),
                                ),
                                color = wt.ink2, fontSize = 12.sp,
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = wt.ink2)
                    }
                }
            }
            WtCard(onClick = { onEdit(0L) }) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Add, null, tint = wt.accentInk)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.contracts_add), color = wt.accentInk, fontWeight = FontWeight.Medium)
                }
            }
            Hint(stringResource(R.string.contracts_add_hint))

            SectionLabel(stringResource(R.string.vac_title))
            WtCard {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.vac_carry_over, s.settings.trackingStart.year), color = wt.ink)
                        Text(stringResource(R.string.vac_carry_over_sub), color = wt.ink2, fontSize = 12.sp)
                    }
                    DaysField(s.settings.vacationCarryOverDays) { d -> vm.updateSettings { it.copy(vacationCarryOverDays = d) } }
                }
            }
            Hint(stringResource(R.string.vac_hint))
        }
    }
}

/** Number of days, e.g. 30 or 27.5. Saves as soon as the input is valid. */
@Composable
private fun DaysField(value: Double, onChange: (Double) -> Unit) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf(fmtDays(value, ctx.locale)) }
    LaunchedEffect(value) { if (parseDays(text) != value) text = fmtDays(value, ctx.locale) }
    val parsed = parseDays(text)
    OutlinedTextField(
        value = text,
        onValueChange = { text = it; parseDays(it)?.let { d -> if (d != value) onChange(d) } },
        isError = parsed == null,
        singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(textAlign = TextAlign.End, fontSize = 15.sp, color = wt.ink),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.width(100.dp),
    )
}

// ---- Edit a contract ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditContractScreen(vm: MainViewModel, contractId: Long, onBack: () -> Unit) {
    val snap by vm.snapshot.collectAsState()
    val ctx = LocalContext.current
    val s = snap ?: return
    val dateFmt = rememberFmt(R.string.fmt_day_month_year)
    val existing = s.contracts.firstOrNull { it.id == contractId }
    // A new contract starts where the latest one ends (or today) and copies its hours.
    val latest = s.contracts.maxByOrNull { it.from }
    val startFrom = existing?.from ?: latest?.until?.plusDays(1) ?: LocalDate.now()
    val startTargets = existing?.dailyTargetMinutes ?: latest?.dailyTargetMinutes ?: s.settings.dailyTargetMinutes

    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var from by rememberSaveable { mutableStateOf(startFrom.toString()) }
    var until by rememberSaveable { mutableStateOf(existing?.validUntil) }
    var targets by rememberSaveable { mutableStateOf(Contract.joinTargets(startTargets)) }
    var vacation by rememberSaveable { mutableStateOf(existing?.vacationDays ?: latest?.vacationDays ?: 0.0) }
    var pickDate by remember { mutableStateOf<String?>(null) } // "from" or "until"
    var confirmDelete by remember { mutableStateOf(false) }

    fun save() {
        val c = (existing ?: Contract(validFrom = from, targets = targets)).copy(
            name = name.trim(), validFrom = from, validUntil = until, targets = targets, vacationDays = vacation,
        )
        vm.saveContract(c) { ok -> if (ok) onBack() }
    }

    Scaffold(
        containerColor = wt.bg,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (existing == null) R.string.contract_new else R.string.contract_edit), fontWeight = FontWeight.Medium) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                actions = { TextAction(stringResource(R.string.save), ::save) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = wt.bg, scrolledContainerColor = wt.bg),
            )
        },
    ) { inner ->
        val minutes = Contract.parseTargets(targets)
        Column(
            Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = name, onValueChange = { name = it }, singleLine = true,
                label = { Text(stringResource(R.string.name)) },
                placeholder = { Text(stringResource(R.string.contract_name_hint)) },
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
            )

            SectionLabel(stringResource(R.string.contract_period))
            WtCard {
                Row(
                    Modifier.fillMaxWidth().clickable { pickDate = "from" }.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.contract_from), color = wt.ink, modifier = Modifier.weight(1f))
                    Text(dateFmt.format(LocalDate.parse(from)), color = wt.accentInk, fontWeight = FontWeight.Medium)
                }
                HorizontalDivider(color = wt.line)
                Row(
                    Modifier.fillMaxWidth().clickable { until = if (until == null) LocalDate.parse(from).plusYears(1).minusDays(1).toString() else null }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.contract_has_end), color = wt.ink, modifier = Modifier.weight(1f))
                    Switch(
                        checked = until != null,
                        onCheckedChange = { on -> until = if (on) LocalDate.parse(from).plusYears(1).minusDays(1).toString() else null },
                        colors = SwitchDefaults.colors(checkedTrackColor = wt.accentInk, checkedThumbColor = wt.card),
                    )
                }
                until?.let { u ->
                    HorizontalDivider(color = wt.line)
                    Row(
                        Modifier.fillMaxWidth().clickable { pickDate = "until" }.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.contract_until), color = wt.ink, modifier = Modifier.weight(1f))
                        Text(dateFmt.format(LocalDate.parse(u)), color = wt.accentInk, fontWeight = FontWeight.Medium)
                    }
                }
            }

            SectionLabel(stringResource(R.string.set_targets))
            WtCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DayOfWeek.entries.forEachIndexed { i, day ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(day.getDisplayName(TextStyle.FULL, ctx.locale), color = wt.ink, modifier = Modifier.weight(1f))
                            DurationField(minutes[i], onChange = { m ->
                                targets = Contract.joinTargets(minutes.toMutableList().also { it[i] = m.coerceIn(0, 24 * 60) })
                            })
                        }
                    }
                    HorizontalDivider(color = wt.line)
                    Row {
                        Text(stringResource(R.string.set_per_week), fontWeight = FontWeight.Medium, color = wt.ink, modifier = Modifier.weight(1f))
                        Text("${fmtDur(minutes.sum() * 60_000L)} h", fontWeight = FontWeight.Medium, color = wt.ink)
                    }
                }
            }
            Hint(stringResource(R.string.set_targets_hint))

            SectionLabel(stringResource(R.string.vac_title))
            WtCard {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.contract_vacation), color = wt.ink)
                        Text(stringResource(R.string.contract_vacation_sub), color = wt.ink2, fontSize = 12.sp)
                    }
                    DaysField(vacation) { vacation = it }
                }
            }

            if (existing != null) {
                Spacer(Modifier.height(6.dp))
                PillButton(stringResource(R.string.delete), { confirmDelete = true }, wt.errBg, wt.onErr, Modifier.fillMaxWidth(), height = 48.dp)
            }
        }
    }

    pickDate?.let { which ->
        val initial = LocalDate.parse(if (which == "from") from else until ?: from)
        val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDate = null },
            confirmButton = {
                TextAction("OK", {
                    state.selectedDateMillis?.let { ms ->
                        val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate().toString()
                        if (which == "from") from = d else until = d
                    }
                    pickDate = null
                })
            },
            dismissButton = { TextAction(stringResource(R.string.cancel), { pickDate = null }, color = wt.ink2) },
        ) { DatePicker(state = state) }
    }

    if (confirmDelete && existing != null) {
        Sheet(onDismiss = { confirmDelete = false }) {
            SheetTitle(stringResource(R.string.contract_delete_title))
            Text(stringResource(R.string.contract_delete_text), color = wt.ink2)
            SheetActions(stringResource(R.string.delete), {
                confirmDelete = false
                vm.deleteContract(existing)
                onBack()
            }, { confirmDelete = false })
        }
    }
}
