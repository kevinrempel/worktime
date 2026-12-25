package com.kevinrempel.worktime.desktop.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.kevinrempel.worktime.desktop.tr
import java.time.LocalDate

/** Helpers for the desktop UI tests. Texts come from the app's strings (tr), so any language works. */

/** The whole window on [pane] (the same entry point the app and the render tool use). */
fun ComposeContentTestRule.show(pane: Pane, day: LocalDate? = null) = setContent { WorkTimeDesktopWith(TestDesktop.app, pane, day) }

/** Waits until a node with [text] exists (data arrives asynchronously from the database). */
fun ComposeContentTestRule.waitText(text: String, substring: Boolean = false, timeoutMs: Long = 8_000) = try {
    waitUntil(timeoutMs) { onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
} catch (e: ComposeTimeoutException) {
    throw AssertionError("'$text' not on screen. Texts there: " + screenTexts(), e)
}

fun ComposeContentTestRule.waitFor(timeoutMs: Long = 8_000, condition: () -> Boolean) = waitUntil(timeoutMs) { condition() }

/** Every text on screen (dialogs too), for failure messages. */
fun ComposeContentTestRule.screenTexts(): List<String> =
    onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
        .flatMap { n -> n.config[SemanticsProperties.Text].map { it.text } }

private fun SemanticsNodeInteraction.scrollIfPossible(): SemanticsNodeInteraction =
    try { performScrollTo() } catch (_: AssertionError) { this } catch (_: IllegalStateException) { this }

/** Clicks the clickable element showing [text] (a sidebar entry, a row, a button), in a dialog if [inDialog]. */
fun ComposeContentTestRule.click(text: String, inDialog: Boolean = false) {
    var m = hasText(text) and hasClickAction()
    if (inDialog) m = m and hasAnyAncestor(isDialog())
    try {
        waitUntil(8_000) { onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
    } catch (e: ComposeTimeoutException) {
        throw AssertionError("nothing clickable shows '$text'. Texts there: " + screenTexts(), e)
    }
    onAllNodes(m).onFirst().scrollIfPossible().performClick()
    waitForIdle()
}

/** Clicks by string key. */
fun ComposeContentTestRule.clickKey(key: String, inDialog: Boolean = false) = click(tr(key), inDialog)

/** Opens [pane] from the sidebar. */
fun ComposeContentTestRule.open(pane: Pane) = clickKey(pane.labelKey)
