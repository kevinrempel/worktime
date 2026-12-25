package com.kevinrempel.worktime

import android.Manifest
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.rule.GrantPermissionRule

/** Helpers for the Compose UI tests. Texts come from the app's resources, so any phone language works. */
fun str(@StringRes id: Int, vararg args: Any): String = TestData.context.getString(id, *args)

fun notificationPermission(): GrantPermissionRule =
    if (Build.VERSION.SDK_INT >= 33) GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS) else GrantPermissionRule.grant()

/** Vertical lists only: scrolling the Week/Month/Year pager would change the period. */
private val verticalList = hasScrollToNodeAction() and SemanticsMatcher.keyNotDefined(SemanticsProperties.HorizontalScrollAxisRange)

/**
 * Waits until a node with exactly [text] exists (data arrives asynchronously from Room). Lazy lists
 * only compose what is on screen, so it also scrolls the vertical lists to look for it.
 */
fun ComposeTestRule.waitText(text: String, timeoutMs: Long = 8_000) = try {
    waitUntil(timeoutMs) {
        if (onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) return@waitUntil true
        val lists = onAllNodes(verticalList)
        for (i in lists.fetchSemanticsNodes().indices) {
            // Only lists on screen: scrolling one on a pager's hidden neighbour page pulls that page (another period) into view.
            if (!lists[i].isDisplayedNow()) continue
            try { lists[i].performScrollToNode(hasText(text)); return@waitUntil true } catch (_: AssertionError) { } catch (_: IllegalStateException) { }
        }
        false
    }
} catch (e: ComposeTimeoutException) {
    throw AssertionError("'$text' not on screen. Texts there: " + screenTexts(), e)
}

/** Every text on screen (all windows, dialogs too), for failure messages. */
fun ComposeTestRule.screenTexts(): String =
    onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
        .flatMap { n -> n.config[SemanticsProperties.Text].map { it.text } }.joinToString(" | ")

private fun SemanticsNodeInteraction.isDisplayedNow(): Boolean =
    try { assertIsDisplayed(); true } catch (_: AssertionError) { false }

fun ComposeTestRule.waitFor(timeoutMs: Long = 8_000, condition: () -> Boolean) = waitUntil(timeoutMs) { condition() }

private fun SemanticsNodeInteraction.scrollIfPossible(): SemanticsNodeInteraction =
    try { performScrollTo() } catch (_: AssertionError) { this } catch (_: IllegalStateException) { this }

fun ComposeTestRule.click(text: String) {
    waitText(text)
    onNodeWithText(text).scrollIfPossible().performClick()
    waitForIdle()
}

fun ComposeTestRule.click(@StringRes id: Int) = click(str(id))

/** A bottom tab (a heading can have the same text, the tab has the role Tab). */
fun ComposeTestRule.tab(@StringRes id: Int) {
    onNode(hasText(str(id)) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
    waitForIdle()
}

fun ComposeTestRule.back() {
    onNodeWithContentDescription(str(R.string.back)).performClick()
    waitForIdle()
}

/** Settings tab › [page]. */
fun ComposeTestRule.settingsPage(@StringRes page: Int) {
    tab(R.string.tab_settings)
    click(page)
}
