package dev.trening.designsystem.gallery

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.trening.designsystem.component.OverlaysFontScale
import dev.trening.designsystem.component.TG_CONFIRM_BUTTON_TAG
import dev.trening.designsystem.component.TG_CONFIRM_INPUT_TAG
import dev.trening.designsystem.component.TG_STEPPER_VALUE_TAG
import dev.trening.designsystem.component.TG_TIMER_TIME_TAG
import dev.trening.designsystem.component.tgScaleTag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TgOverlayControlsGalleryTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun themeGalleryContainsOverlayAndTrainingControls() {
        composeRule.setContent { OverlaysFontScale(2f) { TgThemeGallery(Modifier.fillMaxSize()) } }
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

    @Test
    fun galleryOpensTypedConfirmation() {
        composeRule.setContent { TgOverlayControlsGallery() }
        composeRule.onNodeWithText("Potvrda kucanjem").performClick()
        composeRule.onNodeWithTag(TG_CONFIRM_INPUT_TAG).assertExists()
        composeRule.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).assertExists()
    }
}
