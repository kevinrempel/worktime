package com.kevinrempel.worktime.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BeachAccess
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sick
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinrempel.worktime.desktop.DesktopApp
import com.kevinrempel.worktime.desktop.tr
import com.kevinrempel.worktime.desktop.ui.screens.ActivitiesPane
import com.kevinrempel.worktime.desktop.ui.screens.DayPanel
import java.time.LocalDate
import java.time.YearMonth
import com.kevinrempel.worktime.desktop.ui.screens.BackAtWorkDialog
import com.kevinrempel.worktime.desktop.ui.screens.BackupPane
import com.kevinrempel.worktime.desktop.ui.screens.SickPane
import com.kevinrempel.worktime.desktop.ui.screens.CalendarPane
import com.kevinrempel.worktime.desktop.ui.screens.DaysOffPane
import com.kevinrempel.worktime.desktop.ui.screens.ExportPane
import com.kevinrempel.worktime.desktop.ui.screens.HoursPane
import com.kevinrempel.worktime.desktop.ui.screens.MonthPane
import com.kevinrempel.worktime.desktop.ui.screens.PlacesPane
import com.kevinrempel.worktime.desktop.ui.screens.StatisticsPane
import com.kevinrempel.worktime.desktop.ui.screens.TagsPane
import com.kevinrempel.worktime.desktop.ui.screens.TodayPane
import com.kevinrempel.worktime.desktop.ui.screens.WeekPane
import com.kevinrempel.worktime.desktop.ui.screens.YearPane
import com.kevinrempel.worktime.ui.WorkTimeTheme
import com.kevinrempel.worktime.ui.wt

/** The views in the sidebar, in order. [group] starts a new block with a heading. */
enum class Pane(val labelKey: String, val icon: ImageVector, val group: String? = null) {
    TODAY("tab_today", Icons.Filled.Schedule),
    WEEK("tab_week", Icons.Filled.DateRange),
    MONTH("tab_month", Icons.Filled.CalendarMonth),
    YEAR("tab_year", Icons.Filled.BarChart),
    STATISTICS("dt_stats_title", Icons.Filled.Insights),
    PLACES("places_title", Icons.Filled.Place, group = "set_group_setup"),
    ACTIVITIES("activities_title", Icons.Filled.Category),
    TAGS("tab_tags", Icons.Filled.Nfc),
    HOURS("set_hours_page", Icons.Filled.Timer, group = "set_group_time"),
    DAYS_OFF("set_days_off_page", Icons.Filled.BeachAccess),
    SICK("sick_title", Icons.Filled.Sick),
    BACKUP("bk_title", Icons.Filled.Backup, group = "set_group_app"),
    CALENDAR("dt_cal_title", Icons.Filled.Event),
    EXPORT("dt_csv_export", Icons.Filled.Download),
}

/**
 * Navigation between views. A view can ask for another one, e.g. the Year view opens a month
 * (it also sets [DesktopApp.openMonth]) and the Month view opens a day.
 */
class Navigator(private val app: DesktopApp) {
    var pane by mutableStateOf(Pane.TODAY)

    /** The day shown in the panel on the right (entries, breaks, day type, What I did), or none. */
    var day by mutableStateOf<LocalDate?>(null)

    fun openDay(d: LocalDate) { day = d }
    fun closeDay() { day = null }

    /** Shows [month] in the Month view (e.g. a month clicked in the Year view). */
    fun openMonth(month: YearMonth) {
        app.openMonth.value = month
        pane = Pane.MONTH
    }
}

@Composable
fun WorkTimeDesktop(app: DesktopApp) = WorkTimeDesktopWith(app, Pane.TODAY)

/** The whole window, starting at [start] with [day] open (the render tool draws each view this way). */
@Composable
fun WorkTimeDesktopWith(app: DesktopApp, start: Pane, day: LocalDate? = null) {
    WorkTimeTheme {
        val nav = remember { Navigator(app).apply { pane = start; this.day = day } }
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(Unit) { app.messages.collect { snackbar.showSnackbar(it) } }
        val sync by app.sync.status.collectAsState()
        Box(Modifier.fillMaxSize().background(wt.bg)) {
            Row(Modifier.fillMaxSize()) {
                Sidebar(nav, unseenConflicts = sync.conflicts.any { !it.seen })
                Box(Modifier.weight(1f).fillMaxHeight().background(wt.bg)) {
                    when (nav.pane) {
                        Pane.TODAY -> TodayPane(app, nav)
                        Pane.WEEK -> WeekPane(app, nav)
                        Pane.MONTH -> MonthPane(app, nav)
                        Pane.YEAR -> YearPane(app, nav)
                        Pane.STATISTICS -> StatisticsPane(app, nav)
                        Pane.PLACES -> PlacesPane(app)
                        Pane.ACTIVITIES -> ActivitiesPane(app)
                        Pane.TAGS -> TagsPane(app)
                        Pane.HOURS -> HoursPane(app)
                        Pane.DAYS_OFF -> DaysOffPane(app)
                        Pane.SICK -> SickPane(app)
                        Pane.BACKUP -> BackupPane(app)
                        Pane.CALENDAR -> CalendarPane(app)
                        Pane.EXPORT -> ExportPane(app)
                    }
                }
                nav.day?.let { d ->
                    Box(Modifier.width(460.dp).fillMaxHeight().background(wt.card)) {
                        DayPanel(app, d, nav)
                    }
                }
            }
            BackAtWorkDialog(app)
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
        }
    }
}

@Composable
private fun Sidebar(nav: Navigator, unseenConflicts: Boolean) {
    Column(
        Modifier.width(232.dp).fillMaxHeight().background(wt.card).verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text("WorkTime", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = wt.ink, modifier = Modifier.padding(12.dp, 8.dp, 12.dp, 16.dp))
        for (p in Pane.entries) {
            p.group?.let {
                Spacer(Modifier.height(12.dp))
                Text(tr(it).uppercase(), fontSize = 11.sp, letterSpacing = 0.8.sp, color = wt.ink2, modifier = Modifier.padding(12.dp, 4.dp))
            }
            val selected = nav.pane == p
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(if (selected) wt.lav else wt.card)
                    .clickable { nav.pane = p }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(p.icon, null, tint = if (selected) wt.onLav else wt.ink2, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(tr(p.labelKey), color = if (selected) wt.onLav else wt.ink, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal)
                if (p == Pane.BACKUP && unseenConflicts) {
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(8.dp).clip(CircleShape).background(wt.neg))
                }
            }
        }
    }
}
