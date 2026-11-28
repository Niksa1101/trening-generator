package dev.trening.app.feature.evaluacija

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import dev.trening.app.feature.podesavanja.assertNoHorizontalScroll
import dev.trening.app.feature.podesavanja.showAtFontScale2
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.repo.CycleEvaluation
import dev.trening.data.repo.CycleEvaluationSummary
import dev.trening.data.repo.EvaluationRecovery
import dev.trening.data.repo.HistorySets
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.TemplateId
import dev.trening.engine.periodization.CycleCandidate
import dev.trening.engine.periodization.CycleRecommendation
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EvaluacijaScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun jednaPreporukaPreIzmeneAAlternativaPrikazujePosledice() {
        val confirmed = mutableListOf<Goal?>()
        compose.showAtFontScale2 {
            EvaluacijaScreen(
                state = EvaluacijaState.Ready(evaluation()),
                onBack = {},
                onContinue = { confirmed += it },
                onComplete = {},
                onNewMacrocycle = {},
            )
        }

        compose.onNodeWithText("Povećanje maxa").assertIsDisplayed()
        compose.onNodeWithText("Izgled").assertDoesNotExist()
        compose.onNodeWithTag(EVALUATION_PRIMARY_TAG).assertHeightIsAtLeast(56.dp)
        compose
            .onNodeWithTag(EVALUATION_EDIT_TAG)
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        compose
            .onNodeWithText("Za ovaj ciklus potrebno je produžiti makrociklus.")
            .performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText("Izgled").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(emptyList<Goal>(), confirmed) }
        compose.onNodeWithTag(EVALUATION_PRIMARY_TAG).performClick()
        compose.runOnIdle { assertEquals(listOf(Goal.IZGLED), confirmed) }
        compose.assertNoHorizontalScroll()
    }

    private fun evaluation(): CycleEvaluation {
        val on = LocalDate.of(2026, 11, 27)
        val now = Instant.parse("2026-11-27T08:00:00Z")
        val cycle =
            CycleEntity(
                id = 1,
                macrocycleId = 1,
                macrocycleRevisionId = 1,
                sequenceNo = 1,
                goal = Goal.MAX,
                templateId = TemplateId.ZIMSKI,
                templateVersion = "zimski_v2",
                status = CycleStatus.RETESTING,
                developmentWeeks = 7,
                plannedStartDate = on.minusWeeks(9),
                plannedEndDate = on,
                createdAt = now,
            )
        val recommended = CycleCandidate(Goal.MAX, "zimski_v2", 1.0, true, expectedEnd = on.plusWeeks(8))
        val alternative =
            CycleCandidate(
                Goal.IZGLED,
                "letnji_v2",
                0.0,
                true,
                blockedBy = listOf(ReasonCode.MACROCYCLE_EXTEND),
                expectedEnd = on.plusWeeks(9),
            )
        return CycleEvaluation(
            cycle = cycle,
            macrocycle =
                MacrocycleEntity(
                    id = 1,
                    status = MacrocycleStatus.ACTIVE,
                    horizonWeeks = 20,
                    startDate = cycle.plannedStartDate,
                    targetEndDate = on.plusWeeks(8),
                    createdAt = now,
                ),
            plannedNext = cycle.copy(id = 2, sequenceNo = 2, status = CycleStatus.PROPOSED),
            summary =
                CycleEvaluationSummary(
                    emptyList(),
                    HistorySets(10, 9, 8, 7),
                    EvaluationRecovery(emptyMap(), emptyMap()),
                    emptyList(),
                    emptyList(),
                ),
            completedSessionDates = emptyList(),
            recommendationInput = null,
            recommendation =
                CycleRecommendation(
                    recommended = recommended,
                    alternatives = listOf(alternative),
                    candidates = listOf(recommended, alternative),
                    stamp = EngineStamp("2.0.0", "1", "v1", "rules", on, "inputs"),
                ),
            macrocycleSummary = null,
        )
    }
}
