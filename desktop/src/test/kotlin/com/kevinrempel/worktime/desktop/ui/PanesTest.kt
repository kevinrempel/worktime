package com.kevinrempel.worktime.desktop.ui

import androidx.compose.ui.test.junit4.createComposeRule
import com.kevinrempel.worktime.desktop.tr
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Every view in the sidebar opens with the test data and shows something of its own (a new view is covered by itself). */
class PanesTest {
    @get:Rule val compose = createComposeRule()

    @Before fun seed() = TestDesktop.reset()

    @Test
    fun everyViewOpens() {
        val sidebar = setOf("WorkTime") + Pane.entries.map { tr(it.labelKey) } + Pane.entries.mapNotNull { p -> p.group?.let { tr(it).uppercase() } }
        compose.show(Pane.TODAY)
        for (p in Pane.entries) {
            compose.open(p)
            try {
                compose.waitFor { compose.screenTexts().any { it.isNotBlank() && it !in sidebar } }
            } catch (e: Throwable) {
                throw AssertionError("${p.name} shows nothing of its own", e)
            }
        }
    }
}
