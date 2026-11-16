package dev.trening.designsystem.component

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.theme.TgTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TgSheetAndDialogTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sheetShowsTitleContentAndCloses() {
        var dismissed = 0
        composeRule.setContent {
            TgTheme {
                OverlaysFontScale(2f) {
                    TgSheet(onDismissRequest = { dismissed++ }, title = "Dnevna provera") {
                        Text("Sadržaj lista")
                    }
                }
            }
        }
        composeRule.onNodeWithText("Dnevna provera").assertExists()
        composeRule.onNodeWithText("Sadržaj lista").assertExists()
        composeRule.onNodeWithTag(TG_SHEET_CLOSE_TAG).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag(TG_SHEET_CLOSE_TAG).performClick()
        assertEquals(1, dismissed)
    }

    @Test
    fun dialogShowsSlots() {
        var confirmed = 0
        composeRule.setContent {
            TgTheme {
                TgDialog(
                    onDismissRequest = {},
                    title = "Dijalog",
                    confirmButton = { Button(onClick = { confirmed++ }) { Text("U redu") } },
                    dismissButton = { Button(onClick = {}) { Text("Ne") } },
                ) {
                    Text("Telo dijaloga")
                }
            }
        }
        composeRule.onNodeWithText("Dijalog").assertExists()
        composeRule.onNodeWithText("Telo dijaloga").assertExists()
        composeRule.onNodeWithText("Ne").assertExists()
        composeRule.onNodeWithText("U redu").performClick()
        assertEquals(1, confirmed)
    }
}
