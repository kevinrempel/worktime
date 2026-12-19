package com.kevinrempel.worktime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Sick
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.SickLeave
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** On Today: the running sick leave, or the button to report one. */
@Composable
fun SickLeaveRow(vm: MainViewModel, leave: SickLeave?, onReport: () -> Unit) {
    val dateFmt = rememberFmt(R.string.fmt_day_month)
    if (leave != null) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(wt.grey).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Sick, null, tint = wt.onGrey, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(R.string.sick_banner, dateFmt.format(LocalDate.parse(leave.from)), dateFmt.format(LocalDate.parse(leave.until))),
                color = wt.onGrey, fontSize = 13.5.sp,
            )
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
            TextAction(stringResource(R.string.sick_report), onReport, color = wt.ink2, icon = Icons.Filled.Sick)
        }
    }
}

/** Form: first sick day and expected last one, the mail as it will go out, and Send. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SickLeaveSheet(vm: MainViewModel, onDismiss: () -> Unit) {
    val dateFmt = rememberFmt(R.string.fmt_day_month_year)
    var from by remember { mutableStateOf(LocalDate.now()) }
    var until by remember { mutableStateOf(LocalDate.now()) }
    var pick by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    val missing = vm.mailMissing()

    Sheet(onDismiss) {
        SheetTitle(stringResource(R.string.sick_title))
        if (missing != null) {
            Text(stringResource(R.string.sick_setup_first), color = wt.neg)
            SheetActions(stringResource(R.string.done), onDismiss, onDismiss)
            return@Sheet
        }
        WtCard(color = wt.card2) {
            Row(Modifier.fillMaxWidth().clickable { pick = "from" }.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(stringResource(R.string.sick_from), color = wt.ink, modifier = Modifier.weight(1f))
                Text(dateFmt.format(from), color = wt.accentInk, fontWeight = FontWeight.Medium)
            }
            HorizontalDivider(color = wt.line)
            Row(Modifier.fillMaxWidth().clickable { pick = "until" }.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(stringResource(R.string.sick_until), color = wt.ink, modifier = Modifier.weight(1f))
                Text(dateFmt.format(until), color = wt.accentInk, fontWeight = FontWeight.Medium)
            }
        }
        val mail = vm.sickPreview(from, until)
        Text(stringResource(R.string.sick_preview, mail.to), color = wt.ink2, fontSize = 12.sp)
        Column(Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(RoundedCornerShape(14.dp)).background(wt.card2).verticalScroll(rememberScrollState()).padding(12.dp)) {
            Text(mail.subject, color = wt.ink, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
            Text(mail.body, color = wt.ink, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Text(stringResource(R.string.sick_marks_days), color = wt.ink2, fontSize = 12.sp)
        SheetActions(
            stringResource(if (sending) R.string.sick_sending else R.string.sick_send),
            {
                sending = true
                vm.reportSick(from, until) { ok -> sending = false; if (ok) onDismiss() }
            },
            onDismiss,
            confirmEnabled = !sending && !until.isBefore(from),
        )
    }

    pick?.let { which ->
        val state = rememberDatePickerState(initialSelectedDateMillis = (if (which == "from") from else until).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pick = null },
            confirmButton = {
                TextAction("OK", {
                    state.selectedDateMillis?.let { ms ->
                        val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        if (which == "from") { from = d; if (until.isBefore(d)) until = d } else until = d
                    }
                    pick = null
                })
            },
            dismissButton = { TextAction(stringResource(R.string.cancel), { pick = null }, color = wt.ink2) },
        ) { DatePicker(state = state) }
    }
}
