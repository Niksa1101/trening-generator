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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.trening.data.repo.PainCellKey
import dev.trening.data.repo.PainEntry
import dev.trening.data.repo.PainEntrySetup
import dev.trening.data.repo.PhaseEvaluation
import dev.trening.data.repo.ReportOutcome
import dev.trening.designsystem.component.tgScaleTag
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.SafetyAction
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
        val setup = setup(day, moment)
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

    @Test
    fun `znacajan gubitak funkcije upozorava pre cuvanja`() {
        val day = LocalDate.of(2026, 11, 24)
        val moment = PainMoment.TOKOM
        val draft = mutableStateOf(PainDraft())
        val setup = mutableStateOf(setup(day, moment))
        compose.activity.setContent {
            TgTheme {
                PainEntryView(
                    route = LakatBol(day, moment),
                    state = PainState.Form(setup.value, draft.value),
                    handlers = PainHandlers(onUpdate = { draft.value = it(draft.value) }),
                )
            }
        }
        val warning = compose.onNodeWithTag(LAKAT_PAIN_LOSS_WARNING_TAG)
        warning.assertDoesNotExist()
        compose.onNodeWithTag(lakatPainFunctionTag(FunctionLoss.MILD)).performScrollTo().performClick()
        warning.assertDoesNotExist()
        compose.onNodeWithTag(lakatPainFunctionTag(FunctionLoss.SIGNIFICANT)).performScrollTo().performClick()
        warning.performScrollTo().assertIsDisplayed()
        // Stariji unos ne zaustavlja rad, pa ni ne upozorava.
        compose.runOnIdle { setup.value = setup.value.copy(lossStopsWork = false) }
        warning.assertDoesNotExist()
    }

    @Test
    fun `posle stopa ekran pokazuje upozorenje i vodi na uputstvo`() {
        val day = LocalDate.of(2026, 11, 24)
        var opened = 0
        val stop = ReportOutcome(safetyEventId = 1, action = SafetyAction.STOP_AFFECTED, todaySkipped = true)
        compose.activity.setContent {
            TgTheme {
                PainEntryView(
                    route = LakatBol(day, PainMoment.TOKOM),
                    state = PainState.Saved(PhaseEvaluation(), stop),
                    handlers = PainHandlers(onReport = { opened++ }),
                )
            }
        }
        compose.onNodeWithTag(LAKAT_PAIN_STOP_TAG).assertIsDisplayed()
        compose.onNodeWithText("Današnji trening je preskočen.", substring = true).assertExists()
        compose.onNodeWithTag(LAKAT_PAIN_STOP_GUIDE_TAG, useUnmergedTree = true).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, opened) }
    }

    private fun setup(
        day: LocalDate,
        moment: PainMoment,
    ) = PainEntrySetup(
        day,
        moment,
        notAllowed = null,
        saved = null,
        exercises = emptyList(),
        trained = true,
        lossStopsWork = true,
    )
}
