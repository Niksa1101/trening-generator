package dev.trening.app.feature.checkin

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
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
import dev.trening.data.repo.CheckInAnswers
import dev.trening.data.repo.CheckInChange
import dev.trening.data.repo.CheckInOutcome
import dev.trening.data.repo.CheckInResult
import dev.trening.data.repo.CheckInSetup
import dev.trening.data.repo.PainSpec
import dev.trening.designsystem.component.TG_STEPPER_PLUS_TAG
import dev.trening.designsystem.component.tgScaleTag
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DayType
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.rules.RuleConfigs
import org.junit.Assert.assertEquals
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
class CheckInScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val date = LocalDate.of(2026, 11, 16)
    private val submitted = mutableListOf<CheckInAnswers>()
    private val reduceKeys = mutableListOf<String>()
    private var closed = 0
    private var reports = 0

    private fun setup(
        hashimoto: ThyroidStatus? = null,
        existing: CheckInResult? = null,
        requiredElbow: Boolean = false,
    ) = CheckInSetup(
        date = date,
        dayType = DayType.UPPER,
        pain =
            listOf(
                PainSpec(BodyRegion.ELBOW, PainLocation.SPOLJA, requiredElbow),
                PainSpec(BodyRegion.ELBOW, PainLocation.UNUTRA, requiredElbow),
                PainSpec(BodyRegion.SHOULDER, PainLocation.OPSTE, false),
                PainSpec(BodyRegion.WRIST, PainLocation.OPSTE, false),
            ),
        rules = RuleConfigs.V1.readiness,
        hashimoto = hashimoto,
        existing = existing,
    )

    private fun result(
        status: ReadinessStatus = ReadinessStatus.YELLOW,
        changes: List<CheckInChange> = emptyList(),
        locked: Boolean = false,
        canReduce: Boolean = true,
        answers: CheckInAnswers = CheckInAnswers(),
    ) = CheckInResult(
        date = date,
        status = status,
        reasons = listOf(ReasonCode.READINESS_YELLOW_MULTI),
        changes = changes,
        sessionStatus = if (locked) SessionStatus.IN_PROGRESS else SessionStatus.ADJUSTED,
        locked = locked,
        canReduceFurther = canReduce,
        missingRegions = emptyList(),
        answers = answers,
    )

    private fun show(
        setup: CheckInSetup,
        fontScale: Float = 1f,
        reduced: CheckInResult? = null,
        submitOutcome: CheckInOutcome = CheckInOutcome.Saved(result()),
    ) {
        val actions =
            object : CheckInActions {
                override suspend fun load() = setup

                override suspend fun submit(
                    answers: CheckInAnswers,
                    key: String,
                ): CheckInOutcome {
                    submitted += answers
                    return submitOutcome
                }

                override suspend fun reduceFurther(key: String): CheckInOutcome {
                    reduceKeys += key
                    return CheckInOutcome.Saved(reduced ?: result())
                }
            }
        val app = AppContainer(ApplicationProvider.getApplicationContext(), clock = FakeAppClock())
        val dependencies = CheckInDependencies(app, SessionContainer(), actions)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TgTheme {
                    CheckInScreen(
                        dependencies = dependencies,
                        title = "Provera spremnosti",
                        onBack = { closed++ },
                        onReport = { reports++ },
                    )
                }
            }
        }
        compose.waitUntil(UI_WAIT_MS) {
            compose.onAllNodesWithTag(CHECKIN_SCREEN_TAG).fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithTag(CHECKIN_SAVE_TAG).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithTag(CHECKIN_RESULT_TAG).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun scale(
        group: String,
        value: Int,
    ) = compose.onNode(hasTestTag(tgScaleTag(value)) and hasAnyAncestor(hasTestTag(group)))

    private fun tap(
        group: String,
        value: Int,
    ) {
        scale(group, value).performScrollTo().performClick()
    }

    private fun answerAll(
        sleep: Int = 8,
        quality: Int = 5,
        energy: Int = 5,
        fatigue: Int = 1,
        stress: Int = 1,
    ) {
        tap(CHECKIN_SLEEP_TAG, sleep)
        tap(CHECKIN_QUALITY_TAG, quality)
        tap(CHECKIN_ENERGY_TAG, energy)
        tap(CHECKIN_FATIGUE_TAG, fatigue)
        tap(CHECKIN_STRESS_TAG, stress)
    }

    private fun exists(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `jedan tap po odgovoru, snimanje tek kad je sve odgovoreno`() {
        show(setup())
        compose.onNodeWithTag(CHECKIN_SAVE_TAG).assertIsNotEnabled()
        tap(CHECKIN_SLEEP_TAG, 7)
        tap(CHECKIN_QUALITY_TAG, 4)
        tap(CHECKIN_ENERGY_TAG, 5)
        tap(CHECKIN_FATIGUE_TAG, 1)
        compose.onNodeWithTag(CHECKIN_SAVE_TAG).assertIsNotEnabled()
        compose.onNodeWithTag(CHECKIN_MISSING_TAG).assertIsDisplayed()
        tap(CHECKIN_STRESS_TAG, 2)
        compose.onNodeWithTag(CHECKIN_SAVE_TAG).assertIsEnabled().performClick()
        compose.waitUntil(UI_WAIT_MS) { submitted.isNotEmpty() }
        val answers = submitted.single()
        assertEquals(7 * 60, answers.sleepMin)
        assertEquals(listOf(4, 5, 1, 2), listOf(answers.sleepQuality, answers.energy, answers.fatigue, answers.stress))
        assertTrue(answers.pain.isEmpty())
        assertEquals(null, answers.morningHrBpm)
        assertTrue(answers.symptoms.isEmpty())
    }

    @Test
    fun `pola sata se dodaje na sate sna`() {
        show(setup())
        answerAll(sleep = 6)
        compose.onNodeWithTag(CHECKIN_SLEEP_HALF_TAG).performScrollTo().performClick()
        compose.onNodeWithTag(CHECKIN_SAVE_TAG).performClick()
        compose.waitUntil(UI_WAIT_MS) { submitted.isNotEmpty() }
        assertEquals(6 * 60 + 30, submitted.single().sleepMin)
    }

    @Test
    fun `puls je skriven iza Vise i ulazi tek kad se izmeri`() {
        show(setup())
        assertTrue(!exists(CHECKIN_HR_SWITCH_TAG))
        compose.onNodeWithTag(CHECKIN_MORE_TAG).performScrollTo().performClick()
        compose.onNodeWithTag(CHECKIN_HR_SWITCH_TAG).performScrollTo().performClick()
        compose.onNodeWithTag(TG_STEPPER_PLUS_TAG).performScrollTo().performClick()
        answerAll()
        compose.onNodeWithTag(CHECKIN_SAVE_TAG).performClick()
        compose.waitUntil(UI_WAIT_MS) { submitted.isNotEmpty() }
        assertEquals(61, submitted.single().morningHrBpm)
    }

    @Test
    fun `prosireni upitnik se pojavljuje samo uz signal problema`() {
        show(setup(hashimoto = ThyroidStatus.UNREGULATED))
        answerAll()
        assertTrue(!exists(CHECKIN_EXTENDED_TAG))
        tap(CHECKIN_ENERGY_TAG, 2)
        compose.onNodeWithTag(CHECKIN_EXTENDED_TAG).assertExists()
        // Hashimoto je samo prikaz konteksta kad je upitnik otvoren.
        compose.onNodeWithTag(CHECKIN_HASHIMOTO_TAG).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(CHECKIN_UNUSUAL_TAG).performScrollTo().performClick()
        compose.onNodeWithTag(checkinFunctionTag(FunctionLoss.MILD)).performScrollTo().performClick()
        compose.onNodeWithTag(CHECKIN_SAVE_TAG).performClick()
        compose.waitUntil(UI_WAIT_MS) { submitted.isNotEmpty() }
        val answers = submitted.single()
        assertTrue(answers.unusualFatigue)
        assertEquals(FunctionLoss.MILD, answers.functionLoss)
    }

    @Test
    fun `sakriveni odgovori prosirenog upitnika ne ulaze u unos kad signal nestane`() {
        show(setup())
        answerAll()
        tap(CHECKIN_ENERGY_TAG, 2)
        compose.onNodeWithTag(CHECKIN_UNUSUAL_TAG).performScrollTo().performClick()
        compose.onNodeWithTag(checkinFunctionTag(FunctionLoss.SIGNIFICANT)).performScrollTo().performClick()
        tap(CHECKIN_ENERGY_TAG, 5)
        assertTrue(!exists(CHECKIN_EXTENDED_TAG))
        compose.onNodeWithTag(CHECKIN_SAVE_TAG).performClick()
        compose.waitUntil(UI_WAIT_MS) { submitted.isNotEmpty() }
        assertEquals(false, submitted.single().unusualFatigue)
        assertEquals(null, submitted.single().functionLoss)
    }

    @Test
    fun `bez Hashimoto u profilu nema konteksta o stitastoj zlezdi`() {
        show(setup(hashimoto = null))
        answerAll(energy = 1)
        compose.onNodeWithTag(CHECKIN_EXTENDED_TAG).assertExists()
        assertTrue(!exists(CHECKIN_HASHIMOTO_TAG))
    }

    @Test
    fun `bol je skriven dok se ne ukljuci i salje samo odgovorene regije`() {
        show(setup())
        assertTrue(!exists(checkinPainTag(BodyRegion.SHOULDER, PainLocation.OPSTE)))
        compose.onNodeWithTag(CHECKIN_PAIN_SWITCH_TAG).performScrollTo().performClick()
        tap(checkinPainTag(BodyRegion.SHOULDER, PainLocation.OPSTE), 3)
        answerAll()
        compose.onNodeWithTag(CHECKIN_SAVE_TAG).performClick()
        compose.waitUntil(UI_WAIT_MS) { submitted.isNotEmpty() }
        val pain = submitted.single().pain.single()
        assertEquals(BodyRegion.SHOULDER, pain.region)
        assertEquals(3, pain.score)
    }

    @Test
    fun `aktivna povreda trazi unos bola, a Nigde me ne boli ga popunjava jednim tapom`() {
        show(setup(requiredElbow = true))
        answerAll()
        compose.onNodeWithTag(CHECKIN_SAVE_TAG).assertIsNotEnabled()
        compose.onNodeWithTag(CHECKIN_PAIN_NONE_TAG).performScrollTo().performClick()
        compose.onNodeWithTag(CHECKIN_SAVE_TAG).assertIsEnabled().performClick()
        compose.waitUntil(UI_WAIT_MS) { submitted.isNotEmpty() }
        val pain = submitted.single().pain
        assertEquals(2, pain.size)
        assertTrue(pain.all { it.region == BodyRegion.ELBOW && it.score == 0 })
    }

    @Test
    fun `novi simptomi vode na prijavu problema, a bez izbora nema snimanja`() {
        show(setup())
        answerAll()
        compose.onNodeWithTag(CHECKIN_SYMPTOMS_SWITCH_TAG).performScrollTo().performClick()
        compose.onNodeWithTag(CHECKIN_SAVE_TAG).assertIsNotEnabled()
        compose.onNodeWithTag(CHECKIN_REPORT_TAG).performScrollTo().performClick()
        assertEquals(1, reports)
        compose.onNodeWithTag(checkinSymptomTag(SafetySymptom.TINGLING)).performScrollTo().performClick()
        compose.onNodeWithTag(CHECKIN_SAVE_TAG).assertIsEnabled().performClick()
        compose.waitUntil(UI_WAIT_MS) { submitted.isNotEmpty() }
        assertEquals(listOf(SafetySymptom.TINGLING), submitted.single().symptoms)
    }

    @Test
    fun `ishod pokazuje status recju, promenu sa razlogom i dodatno smanjenje`() {
        val change = CheckInChange(ReasonCode.READINESS_YELLOW_MULTI, mapOf("sets" to "2"))
        val first = result(changes = listOf(change))
        val reduced =
            result(
                changes = listOf(change, CheckInChange(ReasonCode.USER_REDUCE)),
                canReduce = false,
            )
        show(setup(), reduced = reduced, submitOutcome = CheckInOutcome.Saved(first))
        answerAll(sleep = 5, energy = 2, fatigue = 4)
        compose.onNodeWithTag(CHECKIN_SAVE_TAG).performClick()
        compose.waitUntil(UI_WAIT_MS) { exists(CHECKIN_RESULT_TAG) }
        compose.onNodeWithTag(CHECKIN_STATUS_TAG).assertIsDisplayed()
        compose.onNode(hasText("Žuto: smanjen volumen")).assertExists()
        compose.onNode(hasText("Danas 2 serije manje: više znakova umora zajedno.")).assertExists()
        compose.onNodeWithTag(CHECKIN_REDUCE_TAG).performScrollTo().performClick()
        compose.waitUntil(UI_WAIT_MS) { reduceKeys.isNotEmpty() && !exists(CHECKIN_REDUCE_TAG) }
        compose.onNode(hasText("Smanjeno po tvom izboru.")).assertExists()
        assertEquals(1, reduceKeys.size)
    }

    @Test
    fun `izmena odgovora vraca formu sa sacuvanim odgovorima`() {
        val saved = CheckInAnswers(sleepMin = 420, sleepQuality = 3, energy = 4, fatigue = 2, stress = 2)
        show(setup(existing = result(status = ReadinessStatus.GREEN, canReduce = false, answers = saved)))
        compose.onNodeWithTag(CHECKIN_EDIT_TAG).performScrollTo().performClick()
        compose.waitUntil(UI_WAIT_MS) { exists(CHECKIN_SAVE_TAG) }
        compose.onNodeWithTag(CHECKIN_SAVE_TAG).assertIsEnabled()
        scale(CHECKIN_SLEEP_TAG, 7).assertIsSelected()
        scale(CHECKIN_ENERGY_TAG, 4).assertIsSelected()
    }

    @Test
    fun `posle pocetka treninga nema izmene ni smanjenja`() {
        show(setup(existing = result(status = ReadinessStatus.GREEN, locked = true)))
        compose.onNodeWithTag(CHECKIN_LOCKED_TAG).assertIsDisplayed()
        assertTrue(!exists(CHECKIN_REDUCE_TAG))
        assertTrue(!exists(CHECKIN_EDIT_TAG))
        compose.onNodeWithTag(CHECKIN_DONE_TAG).performClick()
        assertEquals(1, closed)
    }

    @Test
    fun `crveno upozorava recju i nudi prijavu problema u uputstvu`() {
        show(setup(existing = result(status = ReadinessStatus.RED, canReduce = false)))
        compose.onNode(hasText("Crveno: bez intenzivnog treninga")).assertExists()
        compose
            .onNode(
                hasText("Danas odmor ili vrlo lagan trening. Ako imaš simptome, prijavi problem."),
            ).assertExists()
    }

    @Test
    fun `na fontScale 2 skale ostaju dostupne i dugme je vidljivo`() {
        show(setup(), fontScale = 2f)
        compose.onNodeWithTag(CHECKIN_SAVE_TAG).assertIsDisplayed()
        scale(CHECKIN_ENERGY_TAG, 5).performScrollTo().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        answerAll()
        compose
            .onNodeWithTag(CHECKIN_SAVE_TAG)
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHeightIsAtLeast(56.dp)
        compose.onNodeWithTag(CHECKIN_SAVE_TAG).performClick()
        compose.waitUntil(UI_WAIT_MS) { submitted.isNotEmpty() }
    }
}
