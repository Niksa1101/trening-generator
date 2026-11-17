package dev.trening.designsystem.component

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import dev.trening.designsystem.gallery.TgOverlayControlsGallery
import dev.trening.designsystem.theme.TgTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Potvrda kucanjem. Namerno bez `@GraphicsMode(NATIVE)` i bez `CORE_QUALIFIERS`: polje za unos u
 * prozoru dijaloga (i golo `OutlinedTextField` u `Dialog`-u, i na fontScale 1.0) u NATIVE modu nikad
 * ne miruje (`AppNotIdleException`), a sa većim ekranom ni u legacy modu (OutOfMemoryError), pa se
 * ovde proverava samo ponašanje (ne mere teksta) na podrazumevanoj konfiguraciji Robolectric-a.
 */
@RunWith(RobolectricTestRunner::class)
class TgConfirmDialogTypedTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var confirmed = 0
    private var dismissed = 0

    private fun show() {
        composeRule.setContent {
            TgTheme {
                TgConfirmDialog(
                    title = "Obriši sve podatke?",
                    message = "Ovo se ne može poništiti.",
                    confirmLabel = "Obriši",
                    onConfirm = { confirmed++ },
                    onDismiss = { dismissed++ },
                    destructive = true,
                    typedConfirmation = "OBRIŠI",
                )
            }
        }
    }

    @Test
    fun typedConfirmationEnablesOnlyOnExactWord() {
        show()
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
        show()
        composeRule.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).performClick()
        assertEquals(0, confirmed)
    }

    @Test
    fun dismissButtonCancels() {
        show()
        composeRule.onNodeWithText("Odustani").performClick()
        assertEquals(1, dismissed)
        assertEquals(0, confirmed)
    }

    @Test
    fun galleryOpensTypedConfirmation() {
        composeRule.setContent { TgOverlayControlsGallery() }
        composeRule.onNodeWithText("Potvrda kucanjem").performClick()
        composeRule.onNodeWithTag(TG_CONFIRM_INPUT_TAG).assertExists()
        composeRule.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).assertExists()
    }
}
