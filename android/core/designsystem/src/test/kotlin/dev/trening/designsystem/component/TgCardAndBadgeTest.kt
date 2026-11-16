package dev.trening.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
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
class TgCardAndBadgeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun cardShowsHeaderContentAndFooter() {
        composeRule.setCoreContent {
            TgCard(
                header = { TgCardHeader(title = "Naslov", description = "Opis") },
                footer = { Text("Podnožje") },
            ) { Text("Sadržaj") }
        }
        listOf("Naslov", "Opis", "Sadržaj", "Podnožje").forEach {
            composeRule.onNodeWithText(it).assertExists()
        }
        composeRule.onNodeWithText("Naslov").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    @Test
    fun plainCardIsNotClickable() {
        composeRule.setCoreContent { TgCard { Text("Sadržaj") } }
        composeRule.onNodeWithText("Sadržaj").assertHasNoClickAction()
    }

    @Test
    fun clickableCardHasButtonRoleAndMinimumHeight() {
        var clicks = 0
        composeRule.setCoreContent { TgCard(onClick = { clicks++ }) { Text("Dodirni") } }
        composeRule
            .onNodeWithText("Dodirni")
            .assert(hasRole(Role.Button))
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun cardRendersWithoutClippingAtFontScaleTwo() {
        composeRule.setCoreContent(fontScale = 2f) {
            TgCard(
                header = {
                    TgCardHeader(
                        title = "Naslov kartice sa dužim tekstom",
                        description = "Opis kartice koji se prelama u više redova",
                        trailing = { TgBadge(text = "Nova") },
                    )
                },
                footer = { TgButton(text = "Nastavi", onClick = {}) },
            ) { Text("Sadržaj kartice") }
        }
        composeRule.assertCoreNoClipping()
    }

    @Test
    fun everyBadgeVariantShowsItsText() {
        composeRule.setCoreContent {
            Column {
                TgBadgeVariant.entries.forEach { TgBadge(text = "Značka ${it.name}", variant = it) }
                TgBadge(text = "Sa ikonom", variant = TgBadgeVariant.Warning, leadingIcon = TgIcons.warning)
            }
        }
        TgBadgeVariant.entries.forEach { composeRule.onNodeWithText("Značka ${it.name}").assertExists() }
        composeRule.onNodeWithText("Sa ikonom").assertHasNoClickAction()
    }

    @Test
    fun badgesRenderWithoutClippingAtFontScaleTwo() {
        composeRule.setCoreContent(fontScale = 2f) {
            Column {
                TgBadgeVariant.entries.forEach { TgBadge(text = "Značka ${it.name}", variant = it) }
            }
        }
        composeRule.assertCoreNoClipping()
    }
}
