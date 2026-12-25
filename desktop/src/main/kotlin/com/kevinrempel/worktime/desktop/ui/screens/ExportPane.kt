package com.kevinrempel.worktime.desktop.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.ui.Hint
import com.kevinrempel.worktime.desktop.ui.PaneScaffold
import com.kevinrempel.worktime.desktop.ui.PeriodNav
import com.kevinrempel.worktime.desktop.ui.PillButton
import com.kevinrempel.worktime.desktop.ui.SectionLabel
import com.kevinrempel.worktime.desktop.ui.WtCard
import com.kevinrempel.worktime.desktop.ui.chooseSaveFile
import com.kevinrempel.worktime.desktop.ui.dateFmt
import com.kevinrempel.worktime.export.CsvExport
import com.kevinrempel.worktime.export.ExportKind
import com.kevinrempel.worktime.ui.wt
import java.time.YearMonth

/** CSV: export a month right here, and the file format (German Excel or international). */
@Composable
fun ExportPane(app: DesktopApp) {
    val settings by app.settings.state.collectAsState()
    var month by remember { mutableStateOf(YearMonth.now()) }
    var kind by remember { mutableStateOf(ExportKind.DAILY) }
    val thisMonth = YearMonth.now()
    val monthFmt = dateFmt("fmt_month_year")

    PaneScaffold(tr("dt_csv_export")) {
        SectionLabel(tr("dt_export_month"))
        WtCard {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PeriodNav(
                    monthFmt.format(month.atDay(1)), { month = month.minusMonths(1) }, { month = month.plusMonths(1) },
                    onNow = if (month != thisMonth) ({ month = thisMonth }) else null,
                )
                HorizontalDivider(color = wt.line)
                listOf(ExportKind.DAILY to tr("export_daily"), ExportKind.SESSIONS to tr("export_sessions")).forEach { (k, label) ->
                    RadioRow(kind == k, label) { kind = k }
                }
                Row {
                    Spacer(Modifier.weight(1f))
                    PillButton(
                        tr("dt_export_button"),
                        {
                            chooseSaveFile(tr("dt_export_button"), CsvExport.fileName(month, kind))?.let { app.exportCsv(it, month, kind) }
                        },
                        wt.accent, wt.onAccent, icon = Icons.Filled.Download, height = 44.dp,
                    )
                }
            }
        }
        Hint(tr("dt_csv_hint"))

        SectionLabel(tr("set_csv"))
        WtCard {
            Column(Modifier.padding(vertical = 4.dp)) {
                listOf(true to tr("set_csv_de"), false to tr("set_csv_intl")).forEachIndexed { i, (german, label) ->
                    if (i > 0) HorizontalDivider(color = wt.line, modifier = Modifier.padding(horizontal = 16.dp))
                    RadioRow(settings.csvGermanFormat == german, label, Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) {
                        app.updateSettings { it.copy(csvGermanFormat = german) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RadioRow(selected: Boolean, label: String, modifier: Modifier = Modifier, onSelect: () -> Unit) {
    Row(modifier.fillMaxWidth().clickable(onClick = onSelect), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick = null, modifier = Modifier.padding(8.dp))
        Text(label, color = wt.ink)
    }
}
