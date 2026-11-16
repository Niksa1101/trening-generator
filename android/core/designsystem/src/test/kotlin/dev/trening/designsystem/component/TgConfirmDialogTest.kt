package dev.trening.designsystem.component

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import dev.trening.designsystem.theme.TgTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TgConfirmDialogTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var confirmed = 0
    private var dismissed = 0

    private fun show(
        typed: String?,
        fontScale: Float = 1f,
    ) {
        composeRule.setContent {
            TgTheme {
                OverlaysFontScale(fontScale) {
                    TgConfirmDialog(
                        title = "Obriši sve podatke?",
                        message = "Ovo se ne može poništiti.",
                        confirmLabel = "Obriši",
                        onConfirm = { confirmed++ },
                        onDismiss = { dismissed++ },
                        destructive = true,
                        typedConfirmation = typed,
                    )
                }
            }
        }
    }

    @Test
    fun typedConfirmationEnablesOnlyOnExactWord() {
        show(typed = "OBRIŠI")
        composeRule.onNodeWithText("Ukucaj OBRIŠI da potvrdiš").assertExists()
        val confirm = composeRule.onNodeWithTag(TG_CONFIRM_BUTTON_TAG)
        confirm.assertIsNotEnabled()

        val input = composeRule.onNodeWithTag(TG_CONFIRM_INPUT_TAG)
        listOf("obriši", "OBRIŠ", "OBRISI", "OBRIŠI!", "").forEach { wrong ->
            input.performTextClearance()
            if (wrong.isNotEmpty()) input.performTextInput(wrong)
            confirm.assertIsNotEnabled()
        }

        input.performTextClearance()
        input.performTextInput("OBRIŠI")
        confirm.assertIsEnabled()
        confirm.performClick()
        assertEquals(1, confirmed)
    }

    @Test
    fun disabledConfirmDoesNothing() {
        show(typed = "OBRIŠI")
        composeRule.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).performClick()
        assertEquals(0, confirmed)
    }

    @Test
    fun plainConfirmationIsEnabledAndHasNoInput() {
        show(typed = null)
        composeRule.onNodeWithTag(TG_CONFIRM_INPUT_TAG).assertDoesNotExist()
        composeRule.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).assertIsEnabled().performClick()
        assertEquals(1, confirmed)
    }

    @Test
    fun dismissButtonCancels() {
        show(typed = "OBRIŠI")
        composeRule.onNodeWithText("Odustani").performClick()
        assertEquals(1, dismissed)
        assertEquals(0, confirmed)
    }

    @Test
    fun worksAtFontScaleTwo() {
        show(typed = "OBRIŠI", fontScale = 2f)
        composeRule.onNodeWithText("Obriši sve podatke?").assertExists()
        composeRule.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
        composeRule.onNodeWithTag(TG_DISMISS_BUTTON_TAG).assertIsEnabled()
    }

    @Test
    fun typedMatchRules() {
        assertTrue(matchesTypedConfirmation("OBRIŠI", "OBRIŠI"))
        assertTrue(matchesTypedConfirmation(" OBRIŠI ", "OBRIŠI"))
        assertFalse(matchesTypedConfirmation("obriši", "OBRIŠI"))
        assertFalse(matchesTypedConfirmation("OBRISI", "OBRIŠI"))
        assertFalse(matchesTypedConfirmation("OBRIŠ I", "OBRIŠI"))
        assertFalse(matchesTypedConfirmation("", ""))
    }
}
