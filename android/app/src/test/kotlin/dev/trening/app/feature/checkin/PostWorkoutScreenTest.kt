package dev.trening.app.feature.checkin

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.testing.UI_WAIT_MS
import dev.trening.app.time.FakeAppClock
import dev.trening.data.repo.PainSpec
import dev.trening.data.repo.PostWorkoutAnswers
import dev.trening.data.repo.PostWorkoutOutcome
import dev.trening.data.repo.PostWorkoutSetup
import dev.trening.data.repo.ReactiveResult
import dev.trening.data.repo.RirQuestion
import dev.trening.designsystem.component.TG_STEPPER_PLUS_TAG
import dev.trening.designsystem.component.tgScaleTag
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.Side
import dev.trening.engine.model.SkipReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
class PostWorkoutScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val date = LocalDate.of(2026, 12, 5)
    private val saved = mutableListOf<PostWorkoutAnswers>()
    private var closed = 0

    private fun setup(
        status: SessionStatus? = SessionStatus.COMPLETED,
        unrecorded: Int = 0,
        emom: Boolean = false,
        requiredElbow: Boolean = false,
        suggested: Int? = null,
        existing: PostWorkoutAnswers? = null,
    ) = PostWorkoutSetup(
        date = date,
        sessionStatus = status,
        rirQuestions =
            listOf(
                RirQuestion(ExerciseCode.AUSTRALIJSKI_ZGIB, 11L, 4, 2, null),
                RirQuestion(ExerciseCode.SKLEK, 12L, 3, 2, null),
            ),
        hasEmom = emom,
        unrecordedSets = unrecorded,
        pain =
            listOf(
                PainSpec(BodyRegion.ELBOW, PainLocation.SPOLJA, requiredElbow),
                PainSpec(BodyRegion.ELBOW, PainLocation.UNUTRA, requiredElbow),
                PainSpec(BodyRegion.SHOULDER, PainLocation.OPSTE, false),
            ),
        suggestedDurationMin = suggested,
        saved = existing,
    )

    private fun show(
        setup: PostWorkoutSetup,
        fontScale: Float = 1f,
        outcome: (PostWorkoutSetup) -> PostWorkoutOutcome = { PostWorkoutOutcome.Saved(it, ReactiveResult.NoTrigger) },
    ) {
        val actions =
            object : PostWorkoutActions {
                override suspend fun load(date: LocalDate) = setup

                override suspend fun save(
                    date: LocalDate,
                    answers: PostWorkoutAnswers,
                ): PostWorkoutOutcome {
                    saved += answers
                    return outcome(setup)
                }
            }
        val app = AppContainer(ApplicationProvider.getApplicationContext(), clock = FakeAppClock())
        val dependencies = CheckInDependencies(app, SessionContainer(), null, actions)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TgTheme {
                    PostWorkoutScreen(
                        route = PostWorkout(date),
                        dependencies = dependencies,
                        title = "Posle treninga",
                        onBack = { closed++ },
                    )
                }
            }
        }
        compose.waitUntil(UI_WAIT_MS) {
            exists(POSTWORKOUT_SAVE_TAG) || exists(POSTWORKOUT_NOT_FINISHED_TAG)
        }
    }

    private fun exists(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun tap(
        group: String,
        value: Int,
    ) {
        compose
            .onNode(hasTestTag(tgScaleTag(value)) and hasAnyAncestor(hasTestTag(group)))
            .performScrollTo()
            .performClick()
    }

    private fun press(tag: String) {
        compose.onNodeWithTag(tag).performScrollTo().performClick()
    }

    @Test
    fun `jedan tap za napor, RIR i snimanje`() {
        show(setup())
        compose.onNodeWithTag(POSTWORKOUT_SAVE_TAG).assertIsNotEnabled()
        compose.onNodeWithTag(POSTWORKOUT_MISSING_TAG).assertIsDisplayed()

        tap(POSTWORKOUT_RPE_TAG, 8)
        tap(postWorkoutRirTag(11L), 1)
        tap(postWorkoutRirTag(12L), 3)
        compose.onNodeWithTag(POSTWORKOUT_SAVE_TAG).assertIsEnabled().performClick()

        compose.waitUntil(UI_WAIT_MS) { saved.isNotEmpty() }
        val answers = saved.single()
        assertEquals(8, answers.sessionRpe)
        assertEquals(mapOf(11L to 1, 12L to 3), answers.rir)
        assertNull(answers.durationMin)
        assertNull(answers.emomTechniqueOk)
        assertTrue(answers.pain.isEmpty())
        assertNull(answers.skipReason)
        compose.waitUntil(UI_WAIT_MS) { exists(POSTWORKOUT_SAVED_TAG) }
        assertTrue(!exists(POSTWORKOUT_PROPOSAL_TAG))
    }

    @Test
    fun `RIR je neobavezan, a trajanje iz sesije se predlaže`() {
        show(setup(suggested = 52))

        tap(POSTWORKOUT_RPE_TAG, 6)
        compose.onNodeWithTag(POSTWORKOUT_SAVE_TAG).assertIsEnabled().performClick()

        compose.waitUntil(UI_WAIT_MS) { saved.isNotEmpty() }
        assertTrue(saved.single().rir.isEmpty())
        assertEquals(52, saved.single().durationMin)
    }

    @Test
    fun `promena trajanja se salje, razlog za nezabelezene serije je obavezan`() {
        show(setup(unrecorded = 3))
        tap(POSTWORKOUT_RPE_TAG, 7)
        compose.onNodeWithTag(POSTWORKOUT_SAVE_TAG).assertIsNotEnabled()

        press(postWorkoutSkipTag(SkipReason.FATIGUE))
        compose.onNodeWithTag(TG_STEPPER_PLUS_TAG).performScrollTo().performClick()
        compose.onNodeWithTag(POSTWORKOUT_SAVE_TAG).assertIsEnabled().performClick()

        compose.waitUntil(UI_WAIT_MS) { saved.isNotEmpty() }
        assertEquals(SkipReason.FATIGUE, saved.single().skipReason)
        assertEquals(50, saved.single().durationMin)
    }

    @Test
    fun `EMOM pitanje postoji samo kad dan ima EMOM`() {
        show(setup(emom = false))
        assertTrue(!exists(POSTWORKOUT_EMOM_YES_TAG))
    }

    @Test
    fun `EMOM tehnika i bol lakta sa stranom ulaze u unos`() {
        show(setup(emom = true))
        tap(POSTWORKOUT_RPE_TAG, 9)
        press(POSTWORKOUT_EMOM_NO_TAG)
        press(POSTWORKOUT_PAIN_SWITCH_TAG)
        assertTrue(!exists(postWorkoutSideTag(Side.LEVI)))
        tap(postWorkoutPainTag(BodyRegion.ELBOW, PainLocation.SPOLJA), 4)
        press(postWorkoutSideTag(Side.LEVI))
        compose.onNodeWithTag(POSTWORKOUT_SAVE_TAG).performClick()

        compose.waitUntil(UI_WAIT_MS) { saved.isNotEmpty() }
        val answers = saved.single()
        assertEquals(false, answers.emomTechniqueOk)
        val pain = answers.pain.single()
        assertEquals(BodyRegion.ELBOW, pain.region)
        assertEquals(PainLocation.SPOLJA, pain.location)
        assertEquals(4, pain.score)
        assertEquals(Side.LEVI, pain.side)
    }

    @Test
    fun `bol u regijama aktivne povrede je obavezan`() {
        show(setup(requiredElbow = true))
        tap(POSTWORKOUT_RPE_TAG, 5)
        compose.onNodeWithTag(POSTWORKOUT_SAVE_TAG).assertIsNotEnabled()

        press(POSTWORKOUT_PAIN_NONE_TAG)

        compose.onNodeWithTag(POSTWORKOUT_SAVE_TAG).assertIsEnabled().performClick()
        compose.waitUntil(UI_WAIT_MS) { saved.isNotEmpty() }
        assertEquals(listOf(0, 0), saved.single().pain.map { it.score })
    }

    @Test
    fun `predlog rasterecenja se pokazuje posle upisa`() {
        show(setup()) { PostWorkoutOutcome.Saved(it, ReactiveResult.Proposed(planVersionId = 5, pause = false)) }
        tap(POSTWORKOUT_RPE_TAG, 9)
        compose.onNodeWithTag(POSTWORKOUT_SAVE_TAG).performClick()

        compose.waitUntil(UI_WAIT_MS) { exists(POSTWORKOUT_PROPOSAL_TAG) }
        compose.onNodeWithTag(POSTWORKOUT_PROPOSAL_TAG).assertIsDisplayed()
        compose.onNodeWithTag(POSTWORKOUT_DONE_TAG).performClick()
        assertEquals(1, closed)
    }

    @Test
    fun `sesija koja nije zavrsena ne prima unos`() {
        show(setup(status = SessionStatus.READY))

        compose.onNodeWithTag(POSTWORKOUT_NOT_FINISHED_TAG).assertIsDisplayed()
        assertTrue(!exists(POSTWORKOUT_SAVE_TAG))
    }

    @Test
    fun `ranije sacuvani odgovori se prikazuju za ispravku`() {
        show(setup(existing = PostWorkoutAnswers(sessionRpe = 7, durationMin = 40, rir = mapOf(11L to 2))))

        compose.onNodeWithTag(POSTWORKOUT_SAVE_TAG).assertIsEnabled().performClick()
        compose.waitUntil(UI_WAIT_MS) { saved.isNotEmpty() }
        assertEquals(7, saved.single().sessionRpe)
        assertEquals(40, saved.single().durationMin)
        assertEquals(mapOf(11L to 2), saved.single().rir)
    }

    @Test
    fun `na fontScale 2 sva glavna polja su dostupna a mete najmanje 48dp`() {
        show(setup(unrecorded = 2, emom = true, requiredElbow = true), fontScale = 2f)

        compose.onNodeWithTag(POSTWORKOUT_SAVE_TAG).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        tap(POSTWORKOUT_RPE_TAG, 10)
        compose
            .onNode(hasTestTag(tgScaleTag(10)) and hasAnyAncestor(hasTestTag(POSTWORKOUT_RPE_TAG)))
            .assertHeightIsAtLeast(48.dp)
        for (tag in listOf(postWorkoutSkipTag(SkipReason.TIME), POSTWORKOUT_EMOM_YES_TAG, POSTWORKOUT_PAIN_NONE_TAG)) {
            compose
                .onNodeWithTag(tag)
                .performScrollTo()
                .assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp)
        }
        press(POSTWORKOUT_PAIN_NONE_TAG)
        press(postWorkoutSkipTag(SkipReason.TIME))
        compose.onNodeWithTag(POSTWORKOUT_SAVE_TAG).assertIsEnabled()
    }
}
