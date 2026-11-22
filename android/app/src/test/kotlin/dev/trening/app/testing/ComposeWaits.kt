package dev.trening.app.testing

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule

const val UI_WAIT_MS = 30_000L

fun ComposeContentTestRule.awaitText(
    text: String,
    substring: Boolean = false,
) = waitUntil(UI_WAIT_MS) {
    onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
}

fun ComposeContentTestRule.awaitTag(tag: String) =
    waitUntil(UI_WAIT_MS) { onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
