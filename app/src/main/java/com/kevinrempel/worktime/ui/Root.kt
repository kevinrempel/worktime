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
import androidx.compose.material.icons.filled.BarChart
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

private data class Tab(val route: String, val label: String, val on: ImageVector, val off: ImageVector)

private val tabs = listOf(
    Tab("today", "Today", Icons.Filled.Schedule, Icons.Outlined.Schedule),
    Tab("history", "History", Icons.Filled.BarChart, Icons.Outlined.BarChart),
    Tab("tags", "Tags", Icons.Filled.Nfc, Icons.Outlined.Nfc),
    Tab("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings),
)

// Fast transitions: tabs cross-fade in ~0.1 s, the day editor slides in from the right in ~0.25 s.
private const val TAB_MS = 110
private const val PUSH_MS = 240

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
                                label = { Text(tab.label, fontWeight = FontWeight.Medium) },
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
            composable("history") { HistoryScreen(vm, openDay) }
            composable("tags") { TagsScreen(vm) }
            composable("settings") { SettingsScreen(vm) }
            composable(
                "day/{date}",
                enterTransition = {
                    slideInHorizontally(tween(PUSH_MS, easing = OneUiEasing)) { it / 8 } + fadeIn(tween(PUSH_MS, easing = OneUiEasing))
                },
                popExitTransition = {
                    slideOutHorizontally(tween(200, easing = OneUiEasing)) { it / 8 } + fadeOut(tween(200, easing = OneUiEasing))
                },
            ) { e ->
                val date = LocalDate.parse(e.arguments?.getString("date") ?: LocalDate.now().toString())
                DayScreen(vm, date, onBack = { nav.popBackStack() })
            }
        }
    }

    if (vm.awaitingTag) {
        Sheet(onDismiss = { vm.awaitingTag = false }) {
            Icon(Icons.Filled.Nfc, null, tint = wt.accentInk, modifier = Modifier.size(32.dp).align(Alignment.CenterHorizontally))
            Text("Add a tag", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = wt.ink, modifier = Modifier.align(Alignment.CenterHorizontally))
            Text("Hold the new tag to the back of your phone.", color = wt.ink2, modifier = Modifier.align(Alignment.CenterHorizontally))
            PillButton("Cancel", { vm.awaitingTag = false }, wt.card2, wt.ink, Modifier.fillMaxWidth(), height = 44.dp)
        }
    }

    vm.registerUid?.let { uid ->
        TagFormSheet(
            title = "New tag", uid = uid, initialName = "", initialPlace = Place.OFFICE,
            onSave = { name, place -> vm.registerTag(uid, name, place) },
            onDismiss = vm::dismissRegister,
        )
    }
}

/** Name and place of a tag. Used when adding and when editing. */
@Composable
fun TagFormSheet(
    title: String, uid: String?, initialName: String, initialPlace: Place,
    onSave: (String, Place) -> Unit, onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var place by remember { mutableStateOf(initialPlace) }
    Sheet(onDismiss) {
        if (uid != null) Icon(Icons.Filled.Nfc, null, tint = wt.accentInk, modifier = Modifier.size(32.dp).align(Alignment.CenterHorizontally))
        SheetTitle(title)
        if (uid != null) Text("Tag ID: $uid", color = wt.ink2, fontSize = 12.sp)
        Text("Where is this tag?", color = wt.ink2)
        PlaceSelector(place, { place = it })
        OutlinedTextField(
            value = name, onValueChange = { name = it }, singleLine = true,
            label = { Text("Name") },
            placeholder = { Text(when (place) { Place.HOME -> "e.g. Desk at home"; Place.LAB -> "e.g. Lab door"; Place.OFFICE -> "e.g. Office door" }) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
        )
        SheetActions("Save", { onSave(name, place); onDismiss() }, onDismiss, confirmEnabled = name.isNotBlank())
    }
}
