package dev.trening.app.feature.trening

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import dev.trening.designsystem.theme.TgTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AccessorySetSheetTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `tezina je citljiva u kilogramima a rezultat nosi grame po bucici`() {
        var saved: AccessorySet? = null
        show(TreningAccessory(true, "std", listOf(1250, 1500), 1250, true)) { saved = it }
        compose.onNodeWithText("Kalibracija dodatne vežbe").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("1.5 kg").performScrollTo().performClick()
        compose.onNodeWithText("2 kg").assertDoesNotExist()
        compose.onNodeWithText("Čekiraj sa ovim brojem").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Kontrolisano, bez simptoma").performScrollTo().performClick()
        compose.onNodeWithText("Čekiraj sa ovim brojem").performScrollTo().performClick()
        assertEquals(AccessorySet(12, 4, 1500, true), saved)
    }

    @Test
    fun `visina oslonca je izbor u centimetrima`() {
        var saved: AccessorySet? = null
        show(TreningAccessory(false, "std", listOf(20, 30), 20, false)) { saved = it }
        compose.onNodeWithText("30 cm").performScrollTo().performClick()
        compose.onNodeWithText("Gubitak kontrole ili simptomi").performScrollTo().performClick()
        compose.onNodeWithText("Čekiraj sa ovim brojem").performScrollTo().performClick()
        assertEquals(AccessorySet(12, 4, 30, false), saved)
    }

    private fun show(
        accessory: TreningAccessory,
        onSave: (AccessorySet) -> Unit,
    ) {
        val square =
            SquareModel(
                index = 0,
                setNumber = 1,
                partNumber = null,
                label = "12",
                status = SquareStatus.PENDING,
                targetReps = 12,
                targetDurationSec = null,
                actualReps = null,
                actualDurationSec = null,
                skipReason = null,
            )
        val item =
            ItemModel(
                id = 1,
                blockPosition = 0,
                position = 0,
                name = "Dodatna vežba",
                dose = "12",
                notes = emptyList(),
                targetRir = 4,
                band = null,
                tempo = null,
                caption = SetsCaption.SETS,
                groups = listOf(listOf(square)),
                penalty = false,
                cancelledCount = 0,
                accessory = accessory,
            )
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                TgTheme { AccessorySetSheet(item, square, onSave = onSave, onDismiss = {}) }
            }
        }
    }
}
