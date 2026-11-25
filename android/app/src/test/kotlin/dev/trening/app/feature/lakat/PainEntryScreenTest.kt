package dev.trening.app.feature.lakat

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.trening.data.repo.PainCellKey
import dev.trening.data.repo.PainEntry
import dev.trening.data.repo.PainEntrySetup
import dev.trening.designsystem.component.tgScaleTag
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.PainMoment
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PainEntryScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `sve četiri ocene biraju se jednim dodirom na dvostrukom fontu`() {
        val day = LocalDate.of(2026, 11, 24)
        val moment = PainMoment.SUTRADAN
        val draft = mutableStateOf(PainDraft())
        val setup =
            PainEntrySetup(day, moment, notAllowed = null, saved = null, exercises = emptyList(), trained = true)
        val entries = mutableListOf<PainEntry>()
        compose.activity.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                TgTheme {
                    PainEntryView(
                        route = LakatBol(day, moment),
                        state = PainState.Form(setup, draft.value),
                        handlers =
                            PainHandlers(
                                onUpdate = { draft.value = it(draft.value) },
                                onSave = { entries += draft.value.toEntry(day, moment) },
                            ),
                    )
                }
            }
        }

        val save = compose.onNodeWithTag(LAKAT_PAIN_SAVE_TAG)
        compose.onNodeWithTag(LAKAT_DISCLAIMER_TAG).assertIsDisplayed()
        save.assertIsDisplayed().assertIsNotEnabled()
        val scores = PainCellKey.ALL.zip(listOf(0, 3, 7, 10)).toMap()
        for ((cell, value) in scores) {
            val score =
                compose.onNode(hasTestTag(tgScaleTag(value)) and hasAnyAncestor(hasTestTag(lakatPainCellTag(cell))))
            score
                .performScrollTo()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
                .performClick()
            score.assertIsSelected()
        }
        save.assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf(PainEntry(day, moment, scores)), entries) }
    }
}
