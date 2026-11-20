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
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = CORE_QUALIFIERS)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TgSheetAndDialogTest {
    // Sistemski font 2.0 se postavlja pre pravljenja Activity-ja (order = 0), pa stiže i u prozore
    // dijaloga i sheet-a; posle testa se vraća na 1.0 (D136, T091 C8).
    @get:Rule(order = 0)
    val systemFont = SystemFontScaleRule(2f)

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    @Test
    fun sheetShowsTitleContentAndCloses() {
        var dismissed = 0
        composeRule.setCoreContent {
            TgSheet(onDismissRequest = { dismissed++ }, title = "Dnevna provera") {
                Text("Sadržaj lista")
            }
        }
        composeRule.onNodeWithText("Dnevna provera").assertExists()
        composeRule.onNodeWithText("Sadržaj lista").assertExists()
        composeRule.onNodeWithTag(TG_SHEET_CLOSE_TAG).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        composeRule.assertCoreNoClipping()
        composeRule.onNodeWithTag(TG_SHEET_CLOSE_TAG).performClick()
        assertEquals(1, dismissed)
    }

    @Test
    fun dialogShowsSlots() {
        var confirmed = 0
        composeRule.setCoreContent {
            TgDialog(
                onDismissRequest = {},
                title = "Dijalog",
                confirmButton = { Button(onClick = { confirmed++ }) { Text("U redu") } },
                dismissButton = { Button(onClick = {}) { Text("Ne") } },
            ) {
                Text("Telo dijaloga")
            }
        }
        composeRule.onNodeWithText("Dijalog").assertExists()
        composeRule.onNodeWithText("Telo dijaloga").assertExists()
        composeRule.onNodeWithText("Ne").assertExists()
        composeRule.assertCoreNoClipping()
        composeRule.onNodeWithText("U redu").performClick()
        assertEquals(1, confirmed)
    }
}
