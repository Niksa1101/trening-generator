package dev.trening.designsystem.gallery

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import dev.trening.designsystem.theme.TgIcons
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// JUnit 4 + Robolectric kroz vintage engine (TECH 1, Compose UI testovi)
@RunWith(RobolectricTestRunner::class)
class TgThemeGalleryTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun galleryRendersAllTokenSections() {
        composeRule.setContent { TgThemeGallery(Modifier.fillMaxSize()) }
        composeRule.onNodeWithTag(TG_GALLERY_TAG).assertExists()
        listOf("Galerija teme", "Boje", "Oblici", "Razmaci", "Tipografija", "Ikone (Phosphor)").forEach {
            composeRule.onNodeWithText(it).assertExists()
        }
        // uzorci imaju ime i hex u tekstu
        composeRule.onNodeWithText("primaryEmphasis  #FF00C950").assertExists()
        composeRule.onNodeWithText("primary  #FF016630").assertExists()
        composeRule.onNodeWithText("background  #FF0A0A0A").assertExists()
    }

    @Test
    fun galleryRendersEveryIcon() {
        composeRule.setContent { TgThemeGallery(Modifier.fillMaxSize()) }
        TgIcons.all.forEach { (name, _) ->
            composeRule.onNodeWithContentDescription("Ikona: $name").assertExists()
        }
    }

    @Test
    fun galleryRendersAtFontScaleTwo() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                TgThemeGallery(Modifier.fillMaxSize())
            }
        }
        composeRule.onNodeWithText("Galerija teme").assertIsDisplayed()
    }
}
