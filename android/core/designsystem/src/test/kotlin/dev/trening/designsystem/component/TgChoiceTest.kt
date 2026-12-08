package dev.trening.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.theme.TgTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private fun roleIs(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

/** Izbor jednim tapom (dugme i radio red) i izmenjeno "Nazad" u zaglavlju. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = CORE_QUALIFIERS)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TgChoiceTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun choiceButtonIsAPlainButtonOfAtLeast48dp() {
        var picks = 0
        composeRule.setCoreContent { TgChoiceButton(text = "Blago", selected = true, onClick = { picks++ }) }
        composeRule
            .onNodeWithText("Blago")
            .assert(roleIs(Role.Button))
            .assertHeightIsAtLeast(48.dp)
            .assertIsSelected()
            .performClick()
        assertEquals(1, picks)
    }

    /** D243: izabran odgovor se čita i kroz TalkBack, ne samo po boji. */
    @Test
    fun choiceButtonExposesSelectedState() {
        composeRule.setCoreContent {
            Column {
                TgChoiceButton(text = "Da", selected = true, onClick = {})
                TgChoiceButton(text = "Ne", selected = false, onClick = {})
            }
        }
        composeRule.onNodeWithText("Da").assert(roleIs(Role.Button)).assertIsSelected()
        composeRule.onNodeWithText("Ne").assert(roleIs(Role.Button)).assertIsNotSelected()
    }

    @Test
    fun radioRowKeepsRoleAndSelectedStateAtFontScaleTwo() {
        var picks = 0
        composeRule.setCoreContent(fontScale = 2f) {
            Column(Modifier.selectableGroup()) {
                TgRadioRow(label = "Odmah", selected = true, onClick = {}, description = "Čim izađeš iz aplikacije")
                TgRadioRow(label = "Posle pet minuta", selected = false, onClick = { picks++ })
            }
        }
        composeRule
            .onNodeWithText("Odmah")
            .assert(roleIs(Role.RadioButton))
            .assertIsSelected()
        composeRule
            .onNodeWithText("Posle pet minuta")
            .assertIsNotSelected()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, picks)
        composeRule.assertCoreNoClipping()
    }

    @Test
    fun themeWithoutSurfaceStillUsesLightContentColor() {
        var content = Color.Unspecified
        var background = Color.Unspecified
        composeRule.setContent {
            TgTheme {
                content = LocalContentColor.current
                background = MaterialTheme.colorScheme.onBackground
            }
        }
        composeRule.waitForIdle()
        assertEquals(background, content)
    }

    @Test
    fun headerBackCanBeRenamedAndDisabled() {
        composeRule.setCoreContent {
            TgScreenHeader(title = "Provera", onBack = {}, backLabel = "Zatvori", backEnabled = false)
        }
        composeRule.onNodeWithText("Zatvori").assertIsNotEnabled()
        composeRule.onNodeWithText("Nazad").assertDoesNotExist()
    }
}
