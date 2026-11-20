package dev.trening.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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
class TgAlertTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val dismissLabel = "Zatvori obaveštenje"

    @Test
    fun everyVariantShowsTitleAndDescriptionAsText() {
        composeRule.setCoreContent {
            Column {
                TgAlertVariant.entries.forEach {
                    TgAlert(title = "Naslov ${it.name}", description = "Opis ${it.name}", variant = it)
                }
            }
        }
        TgAlertVariant.entries.forEach {
            composeRule.onNodeWithText("Naslov ${it.name}", substring = true).assertExists()
            composeRule.onNodeWithText("Opis ${it.name}", substring = true).assertExists()
        }
    }

    @Test
    fun noDismissButtonWithoutCallback() {
        composeRule.setCoreContent { TgAlert(title = "Naslov") }
        composeRule.onNodeWithContentDescription(dismissLabel).assertDoesNotExist()
    }

    @Test
    fun dismissButtonHasDescriptionAnd48dpTarget() {
        var dismissed = 0
        composeRule.setCoreContent { TgAlert(title = "Naslov", onDismiss = { dismissed++ }) }
        composeRule
            .onNodeWithContentDescription(dismissLabel)
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, dismissed)
    }

    @Test
    fun actionSlotStaysClickableInsideMergedAlert() {
        var accepted = 0
        composeRule.setCoreContent {
            TgAlert(
                title = "Predlog",
                action = { TgButton(text = "Prihvati", onClick = { accepted++ }) },
            )
        }
        composeRule
            .onNodeWithText("Prihvati")
            .assert(hasRole(Role.Button))
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, accepted)
    }

    @Test
    fun alertRendersWithoutClippingAtFontScaleTwo() {
        composeRule.setCoreContent(fontScale = 2f) {
            TgAlert(
                title = "Izmena dana: manje serija",
                description = "Danas 2 serije manje zbog umora, prema jutarnjoj proveri.",
                variant = TgAlertVariant.Warning,
                action = { TgButton(text = "Pogledaj", onClick = {}) },
                onDismiss = {},
            )
        }
        composeRule.assertCoreNoClipping()
    }
}
