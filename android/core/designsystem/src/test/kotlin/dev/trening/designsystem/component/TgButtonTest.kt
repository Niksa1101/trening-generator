package dev.trening.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.theme.TgIcons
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
class TgButtonTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun buttonHasButtonRoleAndInvokesClick() {
        var clicks = 0
        composeRule.setCoreContent { TgButton(text = "Sačuvaj", onClick = { clicks++ }) }
        composeRule
            .onNodeWithText("Sačuvaj")
            .assert(hasRole(Role.Button))
            .assertIsEnabled()
            .performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun disabledButtonIsNotEnabledAndIgnoresClicks() {
        var clicks = 0
        composeRule.setCoreContent { TgButton(text = "Sačuvaj", onClick = { clicks++ }, enabled = false) }
        composeRule.onNodeWithText("Sačuvaj").assertIsNotEnabled().performClick()
        assertEquals(0, clicks)
    }

    @Test
    fun everyVariantMeetsTouchTargetOf48dp() {
        composeRule.setCoreContent {
            Column {
                TgButtonVariant.entries.forEach { variant ->
                    TgButton(text = "V ${variant.name}", onClick = {}, variant = variant)
                }
            }
        }
        TgButtonVariant.entries.forEach { variant ->
            composeRule.onNodeWithText("V ${variant.name}").assertHeightIsEqualTo(48.dp).assertWidthIsAtLeast(48.dp)
        }
    }

    @Test
    fun largeButtonIs56dp() {
        composeRule.setCoreContent { TgButton(text = "Počni trening", onClick = {}, size = TgButtonSize.Large) }
        composeRule.onNodeWithText("Počni trening").assertHeightIsEqualTo(56.dp)
    }

    @Test
    fun buttonWithIconKeepsTextAsLabel() {
        composeRule.setCoreContent { TgButton(text = "Pokreni", onClick = {}, leadingIcon = TgIcons.play) }
        composeRule.onNodeWithText("Pokreni").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun buttonsRenderWithoutClippingAtFontScaleTwo() {
        composeRule.setCoreContent(fontScale = 2f) {
            Column {
                TgButtonVariant.entries.forEach { variant ->
                    TgButton(text = "Dugme dugačkog naziva ${variant.name}", onClick = {}, variant = variant)
                }
                TgButton(text = "Počni današnji trening", onClick = {}, size = TgButtonSize.Large)
            }
        }
        composeRule.assertCoreNoClipping()
        composeRule.onNodeWithText("Počni današnji trening").assertHeightIsAtLeast(56.dp)
    }
}
