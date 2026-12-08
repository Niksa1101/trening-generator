package dev.trening.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val StatusNames =
    mapOf(
        TgStatus.Done to "Urađeno",
        TgStatus.Partial to "Delimično",
        TgStatus.Skipped to "Preskočeno",
        TgStatus.Missed to "Propušteno",
        TgStatus.Today to "Danas",
        TgStatus.Planned to "Planirano",
        TgStatus.Rest to "Odmor",
        TgStatus.Provisional to "Okvirno",
    )

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = CORE_QUALIFIERS)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TgStatusTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun statusDiffersByShapeNotOnlyColor() {
        // Preskočeno i propušteno namerno dele oblik; razlikuje ih reč.
        assertEquals(TgStatus.Skipped.shape, TgStatus.Missed.shape)
        val rest = TgStatus.entries - TgStatus.Missed
        assertEquals(rest.size, rest.map { it.shape }.toSet().size)
        assertEquals(TgStatusShape.None, TgStatus.Rest.shape)
    }

    @Test
    fun markerCarriesStatusNameByDefault() {
        composeRule.setCoreContent { Column { TgStatus.entries.forEach { TgStatusMarker(it) } } }
        StatusNames.values.forEach { composeRule.onNodeWithContentDescription(it).assertExists() }
    }

    @Test
    fun labelShowsGivenTextAndIsNotClickable() {
        composeRule.setCoreContent {
            Column { TgStatus.entries.forEach { TgStatusLabel(it, tgStatusName(it)) } }
        }
        StatusNames.values.forEach {
            composeRule.onNodeWithText(it).assertExists().assertHasNoClickAction()
        }
    }

    @Test
    fun labelsAreNotClippedAtFontScaleTwo() {
        composeRule.setCoreContent(fontScale = 2f) {
            Column { TgStatus.entries.forEach { TgStatusLabel(it, "${tgStatusName(it)}: duži opis statusa") } }
        }
        composeRule.assertCoreNoClipping()
    }
}
