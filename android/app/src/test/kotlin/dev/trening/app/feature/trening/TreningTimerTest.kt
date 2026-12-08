package dev.trening.app.feature.trening

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.testing.awaitText
import dev.trening.app.time.FakeAppClock
import dev.trening.app.timer.logic.BeepTest
import dev.trening.app.timer.logic.BeepTimerState
import dev.trening.app.timer.logic.EmomTimerState
import dev.trening.app.timer.logic.Moment
import dev.trening.app.timer.logic.RestTimerState
import dev.trening.app.timer.logic.TimerOwner
import dev.trening.app.timer.logic.clockState
import dev.trening.app.timer.service.TimerController
import dev.trening.app.timer.ui.TIMER_CHECK_TAG
import dev.trening.app.timer.ui.TIMER_PAUSE_TAG
import dev.trening.app.timer.ui.TIMER_SAFETY_TAG
import dev.trening.data.db.TreningDatabase
import dev.trening.data.prefs.AppPreferences
import dev.trening.designsystem.component.TG_CONFIRM_BUTTON_TAG
import dev.trening.designsystem.component.TG_SHEET_CLOSE_TAG
import dev.trening.designsystem.component.TG_STEPPER_PLUS_TAG
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.TestCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Trening ekran i tajmer zajedno (T062): pauza posle cekiranja, izmena ne resetuje, EMOM, beep i sigurnosni stop. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TreningTimerTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val directory = TemporaryFolder()

    private lateinit var database: TreningDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var controller: TimerController
    private lateinit var ids: TreningFixture.Ids
    private var now = Moment(500_000, 1_700_000_500_000)
    private var serviceStarts = 0
    private var safetyStops = 0
    private val date = TreningFixture.date

    @Before
    fun setUp() {
        database = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
        ids = runBlocking { TreningFixture.insert(database, planDayId = 3) }
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = PreferenceDataStoreFactory.create(scope = scope) { File(directory.root, "t.preferences_pb") }
        controller = TimerController(AppPreferences(store), { now }, { serviceStarts++ })
    }

    @After
    fun tearDown() {
        compose.activityRule.scenario.close()
        database.close()
        scope.cancel()
    }

    private fun show() {
        val app =
            AppContainer(ApplicationProvider.getApplicationContext(), FakeAppClock(), controllerOverride = controller)
        val dependencies = TreningDependencies(app, SessionContainer(database))
        compose.setContent {
            TgTheme {
                TreningScreen(
                    route = Trening(date),
                    dependencies = dependencies,
                    title = "Trening",
                    onSafetyStop = { safetyStops++ },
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

    private fun waitForTag(tag: String) =
        waitFor("tag $tag") { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    private fun advance(ms: Long) {
        now = Moment(now.elapsedMs + ms, now.wallMs + ms)
        // Prikaz tajmera se osvezava petljom sa `delay` u kompoziciji, koja ide po virtuelnom satu testa.
        compose.mainClock.advanceTimeBy(600)
    }

    private fun tap(
        key: ItemKey,
        index: Int,
    ) {
        compose.onNodeWithTag(treningSquareTag(key.block, key.item, index)).performScrollTo().performClick()
    }

    private val sessions get() = database.sessionDao()

    private fun logs() = runBlocking { sessions.sessionOn(date)?.let { sessions.setLogsOfSession(it.id) }.orEmpty() }

    private fun remainingMs(): Long? = controller.state.value?.let { clockState(it.clock, now.elapsedMs).remainingMs }

    @Test
    fun `cekiranje serije pokrece planiranu pauzu i servis tajmera`() {
        show()
        waitForTag(treningSquareTag(0, 0, 0))
        assertNull(controller.state.value)

        tap(TreningFixture.pullups, 0)
        waitFor("pauza je pokrenuta") { controller.state.value is RestTimerState }

        val timer = controller.state.value as RestTimerState
        assertEquals(ids.planDay, timer.dayId)
        assertEquals(90_000L, remainingMs())
        assertTrue(serviceStarts > 0)
        assertTrue(controller.sessionRunning.value)
        waitForTag(TIMER_PAUSE_TAG)
    }

    @Test
    fun `izmena stvarnog broja ne resetuje pauzu koja radi`() {
        show()
        waitForTag(treningSquareTag(0, 0, 0))
        tap(TreningFixture.pullups, 0)
        waitFor("pauza je pokrenuta") { controller.state.value is RestTimerState }
        advance(20_000)
        val before = controller.state.value

        compose.onNodeWithTag(treningSquareTag(0, 0, 0)).performScrollTo().performTouchInput { longClick() }
        waitFor("list za izmenu") { compose.onAllNodes(hasText("Zgib: serija 1")).fetchSemanticsNodes().isNotEmpty() }
        compose
            .onNode(hasTestTag(TG_STEPPER_PLUS_TAG) and !hasAnyAncestor(hasTestTag(TRENING_PENALTY_TAG)))
            .performClick()
        compose.onNodeWithText("Sačuvaj broj").performClick()
        waitFor("stvarni broj upisan") { logs().singleOrNull()?.actualReps == 6 }
        compose.waitForIdle()

        assertEquals(before, controller.state.value)
        assertEquals(70_000L, remainingMs())
    }

    @Test
    fun `sigurnosni stop postoji na pauzi`() {
        show()
        waitForTag(treningSquareTag(0, 0, 0))
        tap(TreningFixture.pullups, 0)
        waitForTag(TIMER_SAFETY_TAG)
        compose.onNodeWithTag(TIMER_SAFETY_TAG).assertIsDisplayed().performClick()
        assertEquals(1, safetyStops)
    }

    @Test
    fun `EMOM dugme otvara ekran sa sigurnosnim stopom, a cekiranje intervala upisuje serije`() {
        show()
        waitForTag(treningSquareTag(0, 0, 0))
        // D237: EMOM je svoja stranica.
        compose.goToPage(TreningFixture.emom)
        waitForTag(TRENING_EMOM_START_TAG)
        compose.onNodeWithTag(TRENING_EMOM_START_TAG).performScrollTo().performClick()
        waitFor("EMOM je pokrenut") { controller.state.value is EmomTimerState }
        val timer = controller.state.value as EmomTimerState
        assertEquals(3, timer.intervals.size)
        waitForTag(TIMER_SAFETY_TAG)
        compose.onNodeWithTag(TIMER_SAFETY_TAG).assertIsDisplayed().performClick()
        assertEquals(1, safetyStops)

        advance(11_000)
        waitFor("dugme intervala je dostupno") {
            compose.onAllNodes(hasTestTag(TIMER_CHECK_TAG)).fetchSemanticsNodes().firstOrNull()?.let {
                !it.config.contains(SemanticsProperties.Disabled)
            } == true
        }
        compose.onNodeWithTag(TIMER_CHECK_TAG).performClick()
        waitFor("serija EMOM-a upisana") { logs().size == 1 }
        assertEquals(0, logs().single().setIndex)
        waitFor("interval oznacen") { (controller.state.value as? EmomTimerState)?.checked == 1 }
        // Pauza se ne pokrece iz EMOM-a.
        assertTrue(controller.state.value is EmomTimerState)
    }

    @Test
    fun `beep test ekran ima sigurnosni stop`() {
        runBlocking {
            val code = TestCode.BEEP_Z
            val clock = requireNotNull(BeepTest.clock(code, now))
            controller.startSession()
            controller.start(BeepTimerState("beep-1", ids.planDay, "Test", clock, code))
        }
        show()
        waitForTag(TIMER_SAFETY_TAG)
        compose.onNodeWithTag(TIMER_SAFETY_TAG).assertIsDisplayed().performClick()
        assertEquals(1, safetyStops)
    }

    @Test
    fun `trening ne prikazuje i ne zatvara beep baterije sa istim ID-jem`() {
        val timers = TreningTimers(controller)
        runBlocking { assertTrue(timers.startBeepTest(TestCode.BEEP_Z, 3, TimerOwner.TEST_BATTERY, "Beep zgib")) }

        show()
        waitForTag(treningSquareTag(0, 0, 0))
        compose.onNodeWithTag(TIMER_SAFETY_TAG).assertDoesNotExist()

        compose.onNodeWithTag(TRENING_SKIP_DAY_TAG).performClick()
        compose.onNodeWithText("Drugo").performClick()
        compose.awaitText("Dan je preskočen")
        assertEquals(TimerOwner.TEST_BATTERY, controller.state.value?.owner)
        assertTrue(controller.sessionRunning.value)
    }

    @Test
    fun `zavrsetak treninga zaustavlja sesiju tajmera`() {
        show()
        waitForTag(treningSquareTag(0, 0, 0))
        tap(TreningFixture.pullups, 0)
        waitFor("pauza je pokrenuta") { controller.state.value is RestTimerState }
        assertTrue(controller.sessionRunning.value)

        compose.onNodeWithTag(TRENING_FINISH_TAG).performClick()
        compose.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).performClick()
        waitFor("sesija tajmera zavrsena") { !controller.sessionRunning.value }
        assertNull(controller.state.value)
        assertFalse(controller.sessionRunning.value)
    }

    @Test
    fun `sklonjen ekran tajmera se vraca trakom, a tajmer radi dalje`() {
        show()
        waitForTag(treningSquareTag(0, 0, 0))
        tap(TreningFixture.pullups, 0)
        waitForTag(TIMER_PAUSE_TAG)
        // Zatvaranje lista pauze (dnevni ekran ostaje); tajmer radi dalje.
        compose.onNodeWithTag(TG_SHEET_CLOSE_TAG).performClick()
        waitForTag(TRENING_TIMER_BAR_TAG)
        assertTrue(controller.state.value is RestTimerState)
        compose.onNodeWithTag(TRENING_TIMER_SHOW_TAG).performClick()
        waitForTag(TIMER_PAUSE_TAG)
    }
}
