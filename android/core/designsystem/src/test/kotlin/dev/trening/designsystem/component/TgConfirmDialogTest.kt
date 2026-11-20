package dev.trening.designsystem.component

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Potvrdni dijalog bez polja za kucanje, na pravom sistemskom fontScale 2.0 i sa stvarnim merenjem
 * teksta (NATIVE). Varijanta sa poljem za kucanje je u [TgConfirmDialogTypedTest]: polje u prozoru
 * dijaloga se u NATIVE modu nikad ne smiri (`AppNotIdleException`), pa tamo ostaje legacy mod.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = CORE_QUALIFIERS)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TgConfirmDialogTest {
    // Sistemski font 2.0 se postavlja pre pravljenja Activity-ja (order = 0), pa stiže i u prozore
    // dijaloga i sheet-a; posle testa se vraća na 1.0 (D136, T091 C8).
    @get:Rule(order = 0)
    val systemFont = SystemFontScaleRule(2f)

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private var confirmed = 0
    private var dismissed = 0

    private fun show() {
        composeRule.setCoreContent {
            TgConfirmDialog(
                title = "Obriši sve podatke?",
                message = "Ovo se ne može poništiti.",
                confirmLabel = "Obriši",
                onConfirm = { confirmed++ },
                onDismiss = { dismissed++ },
                destructive = true,
            )
        }
    }

    @Test
    fun plainConfirmationIsEnabledAndHasNoInput() {
        show()
        composeRule.onNodeWithTag(TG_CONFIRM_INPUT_TAG).assertDoesNotExist()
        composeRule.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).assertIsEnabled().performClick()
        assertEquals(1, confirmed)
    }

    @Test
    fun dismissButtonCancels() {
        show()
        composeRule.onNodeWithText("Odustani").performClick()
        assertEquals(1, dismissed)
        assertEquals(0, confirmed)
    }

    @Test
    fun plainConfirmationIsNotClippedAtFontScaleTwo() {
        show()
        composeRule.onNodeWithText("Obriši sve podatke?").assertExists()
        composeRule.onNodeWithTag(TG_DISMISS_BUTTON_TAG).assertIsEnabled()
        composeRule.assertCoreNoClipping()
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
