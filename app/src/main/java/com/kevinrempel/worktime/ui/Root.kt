package com.kevinrempel.worktime.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.annotation.StringRes
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.res.stringResource
import com.kevinrempel.worktime.R
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.kevinrempel.worktime.data.Place
import java.time.LocalDate

private data class Tab(val route: String, @StringRes val label: Int, val on: ImageVector, val off: ImageVector)

private val tabs = listOf(
    Tab("today", R.string.tab_today, Icons.Filled.Schedule, Icons.Outlined.Schedule),
    Tab("week", R.string.tab_week, Icons.Filled.DateRange, Icons.Outlined.DateRange),
    Tab("history", R.string.tab_history, Icons.Filled.BarChart, Icons.Outlined.BarChart),
    Tab("year", R.string.tab_year, Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth),
    Tab("settings", R.string.tab_settings, Icons.Filled.Settings, Icons.Outlined.Settings),
)

// Fast transitions: tabs cross-fade in ~0.1 s, the day editor slides in from the right in ~0.25 s.
private const val TAB_MS = 110
private const val PUSH_MS = 240

private fun pushIn() = slideInHorizontally(tween(PUSH_MS, easing = OneUiEasing)) { it / 8 } + fadeIn(tween(PUSH_MS, easing = OneUiEasing))
private fun pushOut() = slideOutHorizontally(tween(200, easing = OneUiEasing)) { it / 8 } + fadeOut(tween(200, easing = OneUiEasing))

@Composable
fun WorkTimeRoot(vm: MainViewModel) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val openDay: (LocalDate) -> Unit = { nav.navigate("day/$it") }

    Scaffold(
        containerColor = wt.bg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(snackbar) { data ->
                Snackbar(data, shape = RoundedCornerShape(18.dp), containerColor = wt.inv, contentColor = wt.onInv)
            }
        },
        bottomBar = {
            if (tabs.any { it.route == route }) {
                Column {
                    HorizontalDivider(color = wt.line)
                    NavigationBar(containerColor = wt.card, tonalElevation = 0.dp) {
                        tabs.forEach { tab ->
                            val selected = route == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    nav.navigate(tab.route) {
                                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(if (selected) tab.on else tab.off, contentDescription = null) },
                                label = { Text(stringResource(tab.label), fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false, fontSize = 11.5.sp) },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = wt.lav, selectedIconColor = wt.onLav,
                                    selectedTextColor = wt.ink, unselectedIconColor = wt.ink2, unselectedTextColor = wt.ink2,
                                ),
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = "today",
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            enterTransition = { fadeIn(tween(TAB_MS)) },
            exitTransition = { fadeOut(tween(TAB_MS)) },
            popEnterTransition = { fadeIn(tween(TAB_MS)) },
            popExitTransition = { fadeOut(tween(TAB_MS)) },
        ) {
            composable("today") { TodayScreen(vm, openDay) }
            composable("week") { WeekScreen(vm, openDay) }
            composable("history") { HistoryScreen(vm, openDay) }
            composable("year") { YearScreen(vm) }
            composable("settings") {
                SettingsScreen(
                    vm,
                    openPlaces = { nav.navigate("places") },
                    open = { route -> nav.navigate(route) },
                )
            }
            composable("tags", enterTransition = { pushIn() }, popExitTransition = { pushOut() }) {
                TagsScreen(vm, onBack = { nav.popBackStack() })
            }
            composable("contracts", enterTransition = { pushIn() }, popExitTransition = { pushOut() }) {
                ContractsScreen(vm, onBack = { nav.popBackStack() }, onEdit = { id -> nav.navigate("contract/$id") })
            }
            composable("contract/{id}", enterTransition = { pushIn() }, popExitTransition = { pushOut() }) { e ->
                EditContractScreen(vm, e.arguments?.getString("id")?.toLongOrNull() ?: 0L, onBack = { nav.popBackStack() })
            }
            composable("activities", enterTransition = { pushIn() }, popExitTransition = { pushOut() }) {
                ActivitiesScreen(vm, onBack = { nav.popBackStack() })
            }
            composable("places", enterTransition = { pushIn() }, popExitTransition = { pushOut() }) {
                PlacesScreen(vm, onBack = { nav.popBackStack() }, onEdit = { id -> nav.navigate("place/$id") })
            }
            composable("place/{id}", enterTransition = { pushIn() }, popExitTransition = { pushOut() }) { e ->
                EditPlaceScreen(vm, e.arguments?.getString("id")?.toLongOrNull() ?: 0L, onBack = { nav.popBackStack() })
            }
            composable(
                "day/{date}",
                enterTransition = { pushIn() },
                popExitTransition = { pushOut() },
            ) { e ->
                val date = LocalDate.parse(e.arguments?.getString("date") ?: LocalDate.now().toString())
                DayScreen(vm, date, onBack = { nav.popBackStack() })
            }
        }
    }

    if (vm.awaitingTag) {
        Sheet(onDismiss = { vm.awaitingTag = false }) {
            Icon(Icons.Filled.Nfc, null, tint = wt.accentInk, modifier = Modifier.size(32.dp).align(Alignment.CenterHorizontally))
            Text(stringResource(R.string.tags_add_title), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = wt.ink, modifier = Modifier.align(Alignment.CenterHorizontally))
            Text(stringResource(R.string.tags_hold), color = wt.ink2, modifier = Modifier.align(Alignment.CenterHorizontally))
            PillButton(stringResource(R.string.cancel), { vm.awaitingTag = false }, wt.card2, wt.ink, Modifier.fillMaxWidth(), height = 44.dp)
        }
    }

    vm.registerUid?.let { uid ->
        val places = vm.snapshot.collectAsState().value?.activePlaces.orEmpty()
        TagFormSheet(
            title = stringResource(R.string.tags_new), uid = uid, initialName = "", initialPlace = places.firstOrNull(), places = places,
            onSave = { name, place -> vm.registerTag(uid, name, place) },
            onDismiss = vm::dismissRegister,
        )
    }
}

/** Name and place of a tag. Used when adding and when editing. */
@Composable
fun TagFormSheet(
    title: String, uid: String?, initialName: String, initialPlace: Place?, places: List<Place>,
    onSave: (String, Place) -> Unit, onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var place by remember { mutableStateOf(initialPlace) }
    Sheet(onDismiss) {
        if (uid != null) Icon(Icons.Filled.Nfc, null, tint = wt.accentInk, modifier = Modifier.size(32.dp).align(Alignment.CenterHorizontally))
        SheetTitle(title)
        if (uid != null) Text(stringResource(R.string.tags_id, uid), color = wt.ink2, fontSize = 12.sp)
        Text(stringResource(R.string.tags_where), color = wt.ink2)
        // An archived place stays selectable for a tag that already has it.
        val choices = if (initialPlace != null && initialPlace.archived) places + initialPlace else places
        PlaceSelector(choices, place?.id, { place = it })
        OutlinedTextField(
            value = name, onValueChange = { name = it }, singleLine = true,
            label = { Text(stringResource(R.string.name)) },
            placeholder = { Text(stringResource(R.string.tags_name_hint, place?.label() ?: "")) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
        )
        val p = place
        SheetActions(stringResource(R.string.save), { if (p != null) { onSave(name, p); onDismiss() } }, onDismiss, confirmEnabled = name.isNotBlank() && p != null)
    }
}
