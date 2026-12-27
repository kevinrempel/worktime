package com.kevinrempel.worktime.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.kevinrempel.worktime.R
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

/** The Year tab: months, overtime and days off of one year. Swipe for other years (up to next year). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YearScreen(vm: MainViewModel, onOpenMonth: (YearMonth) -> Unit) {
    val snap by vm.snapshot.collectAsState()
    val now by vm.now.collectAsState()
    val thisYear = LocalDate.now().year
    val pager = rememberPeriodPager(future = 1)
    val scope = rememberCoroutineScope()
    var booking by rememberSaveable { mutableStateOf(false) }
    var jumping by rememberSaveable { mutableStateOf(false) }
    if (jumping) snap?.let { sn -> YearJumpDialog(sn, thisYear + pager.currentPage - PAGER_NOW, { y ->
        jumping = false
        scope.launch { pager.scrollToPage(PAGER_NOW + y - thisYear) }
    }, { jumping = false }) }

    Scaffold(
        containerColor = wt.bg,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_year), fontWeight = FontWeight.Medium) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = wt.bg, scrolledContainerColor = wt.bg),
            )
        },
    ) { inner ->
        val s = snap ?: return@Scaffold
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { it }) { page ->
            YearView(
                s, thisYear + page - PAGER_NOW, now, inner.calculateTopPadding(),
                onYear = { y -> scope.launch { pager.animateScrollToPage(PAGER_NOW + y - thisYear) } },
                onPickYear = { jumping = true },
                onOpenMonth = onOpenMonth,
                onBook = { booking = true },
            )
        }
        if (booking) {
            val today = LocalDate.now()
            val year = thisYear + pager.currentPage - PAGER_NOW
            val start = s.firstBookableDay(if (year > today.year) LocalDate.of(year, 1, 1).minusDays(1) else today)
            BookDaysSheet(s, start, { ds, t -> vm.bookDays(ds, t); booking = false }, { booking = false })
        }
    }
}
