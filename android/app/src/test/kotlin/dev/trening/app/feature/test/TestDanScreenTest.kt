package dev.trening.app.feature.test

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.backup.InMemoryPreferencesStore
import dev.trening.app.feature.lakat.lakatDestinations
import dev.trening.app.feature.problem.PROBLEM_BACK_TAG
import dev.trening.app.feature.problem.PROBLEM_DONE_TAG
import dev.trening.app.feature.problem.PROBLEM_STOP_TAG
import dev.trening.app.feature.problem.problemSymptomTag
import dev.trening.app.nav.AppNavigator
import dev.trening.app.nav.FeatureContext
import dev.trening.app.time.FakeAppClock
import dev.trening.app.timer.logic.Moment
import dev.trening.app.timer.logic.TimerOwner
import dev.trening.app.timer.service.TimerController
import dev.trening.app.timer.ui.TIMER_SAFETY_TAG
import dev.trening.data.db.TreningDatabase
import dev.trening.data.prefs.AppPreferences
import dev.trening.designsystem.component.TG_CONFIRM_BUTTON_TAG
import dev.trening.designsystem.component.TG_DISMISS_BUTTON_TAG
import dev.trening.designsystem.component.tgScaleTag
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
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
class TestDanScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var database: TreningDatabase
    private lateinit var dependencies: TestDanDependencies
    private lateinit var timer: TimerController
    private var batteryId = 0L
    private var backs = 0
    private var safetyStops = 0
    private var plansReady = 0
    private val tests get() = database.testDao()

    @Before
    fun setUp() {
        database = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
        timer = TimerController(AppPreferences(InMemoryPreferencesStore()), { Moment(10_000, 1_700_000_010_000) }, {})
        dependencies =
            TestDanDependencies(
                AppContainer(
                    ApplicationProvider.getApplicationContext(),
                    clock = FakeAppClock(),
                    controllerOverride = timer,
                ),
                SessionContainer(database),
            )
    }

    @After
    fun tearDown() {
        // Prvo se ekran gasi (ViewModel otkazuje upite), tek onda se baza zatvara.
        compose.activityRule.scenario.close()
        database.close()
    }

    private fun seed(
        goal: Goal = Goal.MAX,
        status: TestBatteryStatus = TestBatteryStatus.PLANNED,
        elbow: Boolean = false,
    ) {
        batteryId = runBlocking { TestDanFixture.insert(database, goal, status, elbow, batteryId = 3) }
    }

    private lateinit var viewModel: TestDanViewModel

    private fun show(
        day: LocalDate = TestDanFixture.tuesday,
        fontScale: Float = 1f,
    ) {
        viewModel = TestDanViewModel(day, dependencies.repository, dependencies.timers)
        compose.setContent(host(day, fontScale))
    }

    private fun host(
        day: LocalDate,
        fontScale: Float,
    ): @Composable () -> Unit =
        {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TgTheme {
                    TestDanScreen(
                        route = TestDan(day),
                        dependencies = dependencies,
                        title = "Test",
                        onBack = { backs++ },
                        onSafetyStop = { safetyStops++ },
                        onPlanReady = { plansReady++ },
                        viewModel = viewModel,
                    )
                }
            }
        }

    private fun waitFor(
        description: String,
        condition: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + 15_000
        while (!condition()) {
            compose.waitForIdle()
            if (condition()) break
            check(System.currentTimeMillis() < deadline) { "Isteklo vreme: $description" }
            Thread.sleep(20)
        }
    }

    private fun waitForText(
        text: String,
        substring: Boolean = false,
    ) = waitFor("tekst $text") { compose.onAllNodes(hasText(text, substring)).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForGone(text: String) =
        waitFor("nestao tekst $text") { compose.onAllNodes(hasText(text, true)).fetchSemanticsNodes().isEmpty() }

    private fun tag(tag: String) = compose.onNodeWithTag(tag)

    private fun observation(code: TestCode) = runBlocking { tests.observation(batteryId, code) }

    private fun enterValue(value: String) {
        tag(TEST_SHEET_VALUE_TAG).performTextInput(value)
    }

    private fun save() {
        tag(TEST_SHEET_SAVE_TAG).performScrollTo().performClick()
    }

    @Test
    fun `prvi dan prikazuje testove sa uputstvima i dugmetom od 56dp`() {
        seed()
        show(TestDanFixture.monday)
        waitForText("Apsolutni zgib")
        for (code in listOf("AZ", "P", "A")) tag(testCardTag(code)).performScrollTo().assertIsDisplayed()
        tag(testEnterTag("AZ")).performScrollTo().assertHeightIsAtLeast(56.dp)
        compose.onNodeWithText("Dan 1 od 7").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Uneto 0 od", substring = true).performScrollTo().assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("Ako je manje od 5", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodes(hasTestTag(TEST_DAN_ELBOW_TAG)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `rezultat ispod minimuma trazi test sa gumom i oznaka gume se cuva`() {
        seed()
        show()
        waitForText("Zgib")
        tag(testEnterTag("Z")).performScrollTo().performClick()
        enterValue("3")
        compose.onNodeWithText("Ispod minimuma (5)", substring = true).assertIsDisplayed()
        save()
        waitForText("Ispod minimuma: ponovi test sa gumom")
        assertEquals(3, observation(TestCode.Z)?.observedReps)
        assertEquals(TestBatteryStatus.IN_PROGRESS, runBlocking { tests.battery(batteryId) }?.status)

        tag(testBandRetestTag("Z")).performScrollTo().performClick()
        enterValue("6")
        tag(TEST_SHEET_BAND_TAG).performTextInput("crvena")
        save()
        waitForGone("Ispod minimuma: ponovi test sa gumom")
        waitForText("Guma: crvena")
        val saved = observation(TestCode.Z)
        assertEquals(6, saved?.observedReps)
        assertEquals("crvena", saved?.bandLabel)
        assertTrue(compose.onAllNodesWithText("Ispod minimuma", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `lakat varijanta trazi RIR, procena nije rekord i nigde ne pise tehnicki otkaz`() {
        seed(elbow = true)
        show(TestDanFixture.monday)
        waitForText("Lakat: vuča se testira submaksimalno")
        waitForText("Zgib")
        // Dozvoljeni su samo testovi lakat varijante; zabranjeni nemaju karticu.
        for (code in listOf("AZ", "Zs", "P", "Ps")) {
            assertTrue(code, compose.onAllNodes(hasTestTag(testCardTag(code))).fetchSemanticsNodes().isEmpty())
        }
        compose.onNodeWithText("Ne testira se zbog povrede", substring = true).performScrollTo().assertIsDisplayed()

        tag(testEnterTag("Z")).performScrollTo().performClick()
        enterValue("10")
        tag(TEST_SHEET_SAVE_TAG).assertIsNotEnabled()
        compose.onNodeWithText("Koliko ti je ponavljanja ostalo u rezervi?").assertIsDisplayed()
        tag(tgScaleTag(2)).performScrollTo().performClick()
        tag(TEST_SHEET_SAVE_TAG).assertIsEnabled()
        save()
        waitForText("Procena, nije izmeren rekord: 12")
        val saved = observation(TestCode.Z)
        assertEquals(10, saved?.observedReps)
        assertEquals(2, saved?.reportedRir)
        assertEquals(12, saved?.estimatedMax)
        assertEquals(TestProtocol.SUBMAKS_RIR, saved?.method)
        assertTrue(
            compose.onAllNodes(hasText("tehničk", substring = true, ignoreCase = true)).fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun `izmena rezultata radi dok baterija nije zakljucana`() {
        seed()
        show()
        waitForText("Zgib")
        tag(testEnterTag("Z")).performScrollTo().performClick()
        enterValue("20")
        save()
        waitForText("Rezultat: 20 ponavljanja")
        tag(testEnterTag("Z")).performScrollTo().performClick()
        tag(TEST_SHEET_VALUE_TAG).performTextReplacement("22")
        save()
        waitForText("Rezultat: 22 ponavljanja")
        assertEquals(22, observation(TestCode.Z)?.observedReps)
        assertEquals(1, runBlocking { tests.observationsOf(batteryId) }.size)
    }

    @Test
    fun `potvrda submaksimalnog testa cuva TM deset i zakljucava izmene`() {
        seed(elbow = true)
        runBlocking {
            TestDanFixture.enter(database, batteryId, TestCode.A, 15, rir = 2)
            TestDanFixture.enter(database, batteryId, TestCode.S, 25)
            TestDanFixture.enter(database, batteryId, TestCode.B, 20)
        }
        show(TestDanFixture.monday, fontScale = 2f)
        waitForText("Zgib")
        tag(TEST_DAN_LOCK_RESULTS_TAG).performScrollTo().assertHeightIsAtLeast(56.dp).assertIsNotEnabled()
        tag(testEnterTag("Z")).performScrollTo().performClick()
        enterValue("10")
        tag(tgScaleTag(2)).performScrollTo().performClick()
        save()
        waitForText("Procena, nije izmeren rekord: 12")

        tag(TEST_DAN_LOCK_RESULTS_TAG).performScrollTo().performClick()
        tag(TG_DISMISS_BUTTON_TAG).performClick()
        assertEquals(TestBatteryStatus.IN_PROGRESS, runBlocking { tests.battery(batteryId) }?.status)
        tag(TEST_DAN_LOCK_RESULTS_TAG).performScrollTo().performClick()
        tag(TG_CONFIRM_BUTTON_TAG).performClick()
        waitFor("plan je sačuvan") { plansReady == 1 }

        assertTrue(compose.onAllNodes(hasTestTag(testEnterTag("Z"))).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodes(hasTestTag(TEST_DAN_LOCK_RESULTS_TAG)).fetchSemanticsNodes().isEmpty())
        waitForText("Procena, nije izmeren rekord: 12")
        runBlocking {
            val cycle = checkNotNull(database.cycleDao().activeCycle())
            assertEquals(CycleStatus.TRAINING, cycle.status)
            val link =
                database
                    .planDao()
                    .trainingMaxesOfVersion(checkNotNull(cycle.currentPlanVersionId))
                    .single { it.baseCode == TestCode.Z }
            assertEquals(10, tests.trainingMaxRevision(link.trainingMaxRevisionId)?.value)
        }
    }

    @Test
    fun `zakljucana baterija nema unos i izmenu`() {
        seed(status = TestBatteryStatus.LOCKED)
        show()
        waitForText("Rezultati su zaključani")
        assertTrue(compose.onAllNodes(hasTestTag(testEnterTag("Z"))).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodes(hasTestTag(TEST_DAN_MASS_FIELD_TAG)).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Zaključano").assertIsDisplayed()
    }

    @Test
    fun `beep nivo se upisuje automatski i moze da se ispravi rucno`() {
        seed(goal = Goal.IZDRZLJIVOST)
        show(TestDanFixture.monday.plusDays(5))
        waitForText("Beep zgib")
        tag(testBeepStartTag("BEEP_Z")).performScrollTo().assertHeightIsAtLeast(56.dp).performClick()
        waitFor("tajmer pripada bateriji 3") {
            timer.state.value?.let { it.owner == TimerOwner.TEST_BATTERY && it.dayId == 3L } == true
        }
        tag(TIMER_SAFETY_TAG).assertExists()
        runBlocking { timer.stopTimer() }

        // Tajmer javlja "Nisam stigao" na nivou 7 (poslednji zavrseni nivo): upis je automatski.
        compose.runOnUiThread { viewModel.onBeepResult(TestCode.BEEP_Z, 7) }
        waitForText("Poslednji završeni nivo: 7")
        val saved = observation(TestCode.BEEP_Z)
        assertEquals(7, saved?.observedLevel)
        assertNull(saved?.observedReps)
        assertNull(saved?.estimatedMax)
        assertEquals(TestBatteryStatus.IN_PROGRESS, runBlocking { tests.battery(batteryId) }?.status)

        tag(testEnterTag("BEEP_Z")).performScrollTo().performClick()
        tag(TEST_SHEET_VALUE_TAG).performTextReplacement("9")
        save()
        waitForText("Poslednji završeni nivo: 9")
        assertEquals(9, observation(TestCode.BEEP_Z)?.observedLevel)
    }

    @Test
    fun `akutna bolest prekida beep i sprecava pokretanje posle povratka i novog otvaranja`() {
        seed(goal = Goal.IZDRZLJIVOST)
        val route = TestDan(TestDanFixture.monday.plusDays(5))
        runBlocking {
            assertEquals(
                SaveOutcome.SAVED,
                dependencies.repository.recordBeep(route.localDate, TestCode.BEEP_S, 7),
            )
        }
        var opening by mutableIntStateOf(0)
        compose.setContent {
            TgTheme {
                key(opening) {
                    val nav = rememberNavController()
                    val context = FeatureContext(dependencies.app, dependencies.session, AppNavigator(nav))
                    NavHost(nav, startDestination = route) {
                        testDestinations(context)
                        lakatDestinations(context)
                    }
                }
            }
        }
        waitForText("Beep zgib")
        tag(testBeepStartTag("BEEP_Z")).performScrollTo().performClick()
        waitFor("aktivan beep tajmer") { timer.state.value?.owner == TimerOwner.TEST_BATTERY }
        tag(TIMER_SAFETY_TAG).performClick()
        val symptom = problemSymptomTag(SafetySymptom.ACUTE_ILLNESS)
        waitFor("prijava akutne bolesti") { compose.onAllNodes(hasTestTag(symptom)).fetchSemanticsNodes().isNotEmpty() }
        tag(symptom).performScrollTo().performClick()
        tag(PROBLEM_STOP_TAG).performScrollTo().performClick()
        waitFor(
            "prijava sačuvana",
        ) { compose.onAllNodes(hasTestTag(PROBLEM_DONE_TAG)).fetchSemanticsNodes().isNotEmpty() }
        waitFor("beep zaustavljen") { timer.state.value == null }
        assertEquals(
            SafetyAction.STOP_SESSION,
            runBlocking {
                database
                    .injuryDao()
                    .unresolvedSafetyEvents()
                    .single()
                    .action
            },
        )
        tag(PROBLEM_BACK_TAG).performClick()

        val stopped = "Testiranje je zaustavljeno zbog aktivne bezbednosne prijave."
        waitForText(stopped)
        tag(testBeepStartTag("BEEP_Z")).assertDoesNotExist()
        waitForText("Poslednji završeni nivo: 7")

        compose.runOnUiThread { opening++ }
        waitForText(stopped)
        tag(testBeepStartTag("BEEP_Z")).assertDoesNotExist()
        waitForText("Poslednji završeni nivo: 7")
        assertEquals(7, observation(TestCode.BEEP_S)?.observedLevel)
        assertNull(timer.state.value)
    }

    @Test
    fun `telesna masa je neobavezna i cuva se kao body_metric`() {
        seed()
        show()
        waitForText("Telesna masa (neobavezno)")
        tag(TEST_DAN_MASS_SAVE_TAG).performScrollTo().assertIsNotEnabled()
        tag(TEST_DAN_MASS_FIELD_TAG).performScrollTo().performTextInput("82,5")
        tag(TEST_DAN_MASS_SAVE_TAG).performScrollTo().performClick()
        waitForText("Zabeleženo za ovaj dan:", substring = true)
        assertEquals(82_500, runBlocking { database.profileDao().bodyMetric(TestDanFixture.tuesday) }?.massG)

        tag(testEnterTag("Z")).performScrollTo().performClick()
        enterValue("12")
        save()
        waitForText("Rezultat: 12 ponavljanja")
        assertEquals(82_500, observation(TestCode.Z)?.bodyMassG)
    }

    @Test
    fun `izvedene vrednosti su oznacene kao izvedene`() {
        seed()
        show()
        waitForText("Zgib")
        tag(testEnterTag("Z")).performScrollTo().performClick()
        enterValue("20")
        save()
        waitForText("Izvedene vrednosti")
        compose.onNodeWithText("N ≈ 16: izvedeno iz Z, nije testirano").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `datum van test nedelje i raspored bez upper dana nemaju pad`() {
        seed()
        show(TestDanFixture.monday.plusDays(30))
        waitForText("Za ovaj dan nema testova")
        assertFalse(compose.onAllNodes(hasTestTag(testEnterTag("Z"))).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun `radi pri fontScale 2 bez izlaska iz ekrana`() {
        seed()
        show(fontScale = 2f)
        waitForText("Zgib")
        tag(testEnterTag("Z")).performScrollTo().assertHeightIsAtLeast(56.dp).performClick()
        enterValue("12")
        tag(TEST_SHEET_SAVE_TAG).performScrollTo().assertHeightIsAtLeast(56.dp).assertIsEnabled()
        save()
        waitForText("Rezultat: 12 ponavljanja")
        assertNotNull(observation(TestCode.Z))
    }

    @Test
    fun `nazad i prijavi bol pozivaju povratne pozive`() {
        seed()
        show()
        waitForText("Zgib")
        compose.onNodeWithText("Nazad").performClick()
        tag(TEST_DAN_SAFETY_TAG).performClick()
        assertEquals(1, backs)
        assertEquals(1, safetyStops)
    }
}
