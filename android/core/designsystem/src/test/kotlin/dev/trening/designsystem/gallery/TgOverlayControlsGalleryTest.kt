package dev.trening.designsystem.gallery

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.trening.designsystem.component.CORE_QUALIFIERS
import dev.trening.designsystem.component.SystemFontScaleRule
import dev.trening.designsystem.component.TG_STEPPER_VALUE_TAG
import dev.trening.designsystem.component.TG_TIMER_TIME_TAG
import dev.trening.designsystem.component.tgScaleTag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = CORE_QUALIFIERS)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TgOverlayControlsGalleryTest {
    // Sistemski font 2.0 se postavlja pre pravljenja Activity-ja (order = 0), pa stiže i u prozore
    // dijaloga i sheet-a; posle testa se vraća na 1.0 (D136, T091 C8).
    @get:Rule(order = 0)
    val systemFont = SystemFontScaleRule(2f)

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    @Test
    fun themeGalleryContainsOverlayAndTrainingControls() {
        composeRule.setContent { TgThemeGallery(Modifier.fillMaxSize()) }
        composeRule.onNodeWithTag(TG_OVERLAY_GALLERY_TAG).assertExists()
        TgOverlayGallerySections.forEach { title ->
            // naslov se može ponoviti u drugoj sekciji ("Tajmer" ikona), pa tražimo bar jedan
            check(composeRule.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()) { "Nema sekcije $title" }
        }
        composeRule.onNodeWithTag(TG_STEPPER_VALUE_TAG).assertExists()
        composeRule.onNodeWithTag(tgScaleTag(10)).assertExists()
        composeRule.onNodeWithTag(TG_TIMER_TIME_TAG).assertExists()
    }

    @Test
    fun galleryOpensSheetAndTypedConfirmation() {
        composeRule.setContent { TgOverlayControlsGallery() }
        composeRule.onNodeWithText("Otvori sheet").performClick()
        composeRule.onNodeWithText("Dnevna provera").assertExists()

        composeRule.onNodeWithText("Otvori dijalog").performClick()
        composeRule.onNodeWithText("Dijalog").assertExists()
    }
}
