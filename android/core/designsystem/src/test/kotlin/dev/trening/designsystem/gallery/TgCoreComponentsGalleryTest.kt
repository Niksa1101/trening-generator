package dev.trening.designsystem.gallery

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgBadgeVariant
import dev.trening.designsystem.component.TgButtonVariant
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TgCoreComponentsGalleryTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun galleryShowsEveryVariantOfCoreComponents() {
        composeRule.setContent { TgThemeGallery(Modifier.fillMaxSize()) }
        composeRule.onNodeWithTag(TG_CORE_COMPONENTS_TAG).assertExists()
        TgButtonVariant.entries.forEach {
            composeRule.onNodeWithText("Dugme: ${it.name.lowercase()}").assertExists()
        }
        listOf("Dugme: disabled", "Dugme: large", "Dugme: ikona").forEach {
            composeRule.onNodeWithText(it).assertExists()
        }
        TgBadgeVariant.entries.forEach {
            composeRule.onNodeWithText("Značka: ${it.name.lowercase()}").assertExists()
        }
        TgAlertVariant.entries.forEach {
            composeRule.onNodeWithText("Alert: ${it.name.lowercase()}", substring = true).assertExists()
        }
        listOf(
            "Kartica: naslov",
            "Kartica: dodirljiva",
            "Red: običan",
            "Red: dodirljiv",
            "Prazno: naslov",
            "Polje: naziv",
            "Polje: greška",
            "Prekidač: uključen",
            "Tab: nedelja",
            "Korak 2 od 5",
        ).forEach { composeRule.onNodeWithText(it, substring = true).assertExists() }
    }
}
