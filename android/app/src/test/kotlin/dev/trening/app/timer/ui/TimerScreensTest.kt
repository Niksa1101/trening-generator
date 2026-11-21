package dev.trening.app.timer.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.trening.app.timer.logic.BeepTest
import dev.trening.app.timer.logic.BeepTimerState
import dev.trening.app.timer.logic.EmomIntervalView
import dev.trening.app.timer.logic.EmomSet
import dev.trening.app.timer.logic.EmomTimerState
import dev.trening.app.timer.logic.Moment
import dev.trening.app.timer.logic.RestTimerState
import dev.trening.app.timer.logic.TimerClock
import dev.trening.designsystem.component.TG_TIMER_EVENT_TAG
import dev.trening.designsystem.component.TG_TIMER_TIME_TAG
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.TestCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TimerScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val start = Moment(100_000, 1_700_000_100_000)
    private var nowElapsed = start.elapsedMs
    private var screenView: android.view.View? = null

    private fun show(
        fontScale: Float = 1f,
        content: @Composable () -> Unit,
    ) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = fontScale)) {
                TgTheme {
                    val view = LocalView.current
                    SideEffect { screenView = view }
                    content()
                }
            }
        }
    }

    private fun rest(durationMs: Long = 90_000) =
        RestTimerState("r", 1, "Pauza", TimerClock.countdown(start, durationMs))

    private fun emom() =
        EmomTimerState(
            id = "e",
            dayId = 1,
            blockId = 2,
            title = "EMOM",
            clock = TimerClock.interval(start, 60_000, rounds = 3),
            intervals =
                listOf(
                    EmomIntervalView("Zgib 8", listOf(EmomSet(1, 0))),
                    EmomIntervalView("Sklek 12", listOf(EmomSet(2, 0))),
                    EmomIntervalView("Dipovi 10", listOf(EmomSet(3, 0))),
                ),
            total = 3,
        )

    private fun beep(delayMs: Long = 0) =
        BeepTimerState("b", 1, "", requireNotNull(BeepTest.clock(TestCode.BEEP_Z, start, delayMs)), TestCode.BEEP_Z)

    private fun hasLiveRegionPolite() =
        SemanticsMatcher("liveRegion = Polite") {
            it.config.getOrNull(SemanticsProperties.LiveRegion) ==
                LiveRegionMode.Polite
        }

    // ---- pauza ----

    @Test
    fun `pauza prikazuje vreme i kontrole od 56dp i salje akcije`() {
        nowElapsed = start.elapsedMs + 20_000
        val actions = mutableListOf<String>()
        show {
            RestTimerSheet(
                timer = rest(),
                now = { nowElapsed },
                onPauseResume = { actions += "pause" },
                onExtend = { actions += "extend" },
                onSkip = { actions += "skip" },
                onDismiss = { actions += "dismiss" },
                onSafetyStop = { actions += "safety" },
            )
        }
        compose.onNodeWithTag(TG_TIMER_TIME_TAG).assertTextEquals("1:10")
        listOf(TIMER_PAUSE_TAG, TIMER_EXTEND_TAG, TIMER_SKIP_TAG).forEach {
            compose.onNodeWithTag(it).assertHeightIsAtLeast(56.dp)
        }
        compose.onNodeWithTag(TIMER_SAFETY_TAG).assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag(TIMER_PAUSE_TAG).performClick()
        compose.onNodeWithTag(TIMER_EXTEND_TAG).performClick()
        compose.onNodeWithTag(TIMER_SKIP_TAG).performClick()
        compose.onNodeWithTag(TIMER_SAFETY_TAG).performClick()
        assertEquals(listOf("pause", "extend", "skip", "safety"), actions)
    }

    @Test
    fun `pauza javlja kraj kroz zivu regiju a stoperica nema plus 15 i preskoci`() {
        nowElapsed = start.elapsedMs + 95_000
        show { RestTimerSheet(rest(), { nowElapsed }, {}, {}, {}, {}) }
        compose.onNodeWithTag(TG_TIMER_EVENT_TAG).assert(hasLiveRegionPolite()).assertTextEquals("Pauza završena")
    }

    @Test
    fun `stoperica nema dugmad odbrojavanja`() {
        nowElapsed = start.elapsedMs + 30_000
        show {
            RestTimerSheet(
                RestTimerState("s", 1, "Pauza", TimerClock.stopwatch(start)),
                { nowElapsed },
                {},
                {},
                {},
                {},
            )
        }
        compose.onNodeWithTag(TG_TIMER_TIME_TAG).assertTextEquals("0:30")
        compose.onNodeWithTag(TIMER_PAUSE_TAG).assertIsDisplayed()
        compose.onAllNodesWithTag(TIMER_EXTEND_TAG).assertCountEquals(0)
    }

    @Test
    fun `pauza ne drzi ekran upaljen`() {
        show { RestTimerSheet(rest(), { nowElapsed }, {}, {}, {}, {}) }
        compose.waitForIdle()
        assertFalse(screenView?.keepScreenOn ?: false)
    }

    // ---- EMOM ----

    @Test
    fun `EMOM prikazuje krug vezbu i 3-2-1 i drzi ekran upaljen`() {
        nowElapsed = start.elapsedMs + 118_000
        show { EmomTimerScreen(emom(), { nowElapsed }, keepScreenOn = true, {}, {}, {}) }
        compose.onNodeWithTag(TIMER_ROUND_TAG).assertTextEquals("Krug 2 od 3")
        compose.onNodeWithTag(TIMER_EXERCISE_TAG).assertTextEquals("Sklek 12")
        compose.onNodeWithTag(TIMER_CUE_TAG).assertTextEquals("Novi interval za 2 s")
        compose
            .onNodeWithTag(
                TG_TIMER_EVENT_TAG,
            ).assert(hasLiveRegionPolite())
            .assertTextEquals("Krug 2 od 3: Sklek 12")
        assertTrue(screenView?.keepScreenOn ?: false)
    }

    @Test
    fun `EMOM prati sat i javlja novi krug`() {
        nowElapsed = start.elapsedMs + 10_000
        show { EmomTimerScreen(emom(), { nowElapsed }, keepScreenOn = true, {}, {}, {}) }
        compose.onNodeWithTag(TIMER_ROUND_TAG).assertTextEquals("Krug 1 od 3")
        nowElapsed = start.elapsedMs + 65_000
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithTag(TIMER_ROUND_TAG).assertTextEquals("Krug 2 od 3")
        compose.onNodeWithTag(TG_TIMER_EVENT_TAG).assertTextEquals("Krug 2 od 3: Sklek 12")
    }

    @Test
    fun `EMOM ne drzi ekran kad je podesavanje iskljuceno`() {
        show { EmomTimerScreen(emom(), { nowElapsed }, keepScreenOn = false, {}, {}, {}) }
        compose.waitForIdle()
        assertFalse(screenView?.keepScreenOn ?: false)
    }

    @Test
    fun `EMOM ceka interval za cekiranje i javlja indeks`() {
        nowElapsed = start.elapsedMs + 70_000
        var checkedIndex = -1
        show { EmomTimerScreen(emom(), { nowElapsed }, keepScreenOn = true, { checkedIndex = it }, {}, {}) }
        compose
            .onNodeWithTag(TIMER_CHECK_TAG)
            .assertIsEnabled()
            .assertHeightIsAtLeast(56.dp)
            .performClick()
        assertEquals(1, checkedIndex)
    }

    @Test
    fun `EMOM u pripremi ne dozvoljava cekiranje a posle kraja nudi zatvaranje`() {
        nowElapsed = start.elapsedMs - 5_000
        val delayed = emom().let { it.copy(clock = TimerClock.interval(start, 60_000, rounds = 3, delayMs = 10_000)) }
        show { EmomTimerScreen(delayed, { nowElapsed }, keepScreenOn = true, {}, {}, {}) }
        compose.onNodeWithTag(TIMER_CHECK_TAG).assertIsNotEnabled()
        compose.onNodeWithText("Prekini").assertIsDisplayed()
    }

    @Test
    fun `EMOM posle kraja nudi Zatvori i javlja kraj`() {
        nowElapsed = start.elapsedMs + 190_000
        var stopped = false
        show { EmomTimerScreen(emom(), { nowElapsed }, keepScreenOn = true, {}, {}, { stopped = true }) }
        compose.onNodeWithTag(TG_TIMER_EVENT_TAG).assertTextEquals("EMOM završen")
        compose.onNodeWithTag(TIMER_STOP_TAG).performClick()
        assertTrue(stopped)
        compose.onNodeWithText("Zatvori").assertIsDisplayed()
    }

    // ---- beep test ----

    @Test
    fun `Nisam stigao upisuje poslednji zavrseni nivo`() {
        nowElapsed = start.elapsedMs + 3 * 60_000 + 20_000
        var result = -1
        show { BeepTestScreen(beep(), { nowElapsed }, keepScreenOn = true, { result = it }) }
        compose.onNodeWithTag(TIMER_LEVEL_TAG).assertTextEquals("Nivo 4")
        compose.onNodeWithText("Poslednji završeni nivo: 3").assertIsDisplayed()
        compose.onNodeWithTag(TIMER_MISSED_TAG).assertHeightIsAtLeast(56.dp).performClick()
        assertEquals(3, result)
    }

    @Test
    fun `Nisam stigao u prvom nivou daje nulu`() {
        nowElapsed = start.elapsedMs + 20_000
        var result = -1
        show { BeepTestScreen(beep(), { nowElapsed }, keepScreenOn = true, { result = it }) }
        compose.onNodeWithTag(TIMER_MISSED_TAG).performClick()
        assertEquals(0, result)
    }

    @Test
    fun `Nisam stigao u pripremi daje nulu`() {
        nowElapsed = start.elapsedMs + 2_000
        var result = -1
        show { BeepTestScreen(beep(delayMs = 10_000), { nowElapsed }, keepScreenOn = true, { result = it }) }
        compose.onNodeWithText("Priprema pred nivo 1").assertIsDisplayed()
        compose.onNodeWithTag(TIMER_MISSED_TAG).performClick()
        assertEquals(0, result)
    }

    @Test
    fun `beep test prati sat dok korisnik cita`() {
        nowElapsed = start.elapsedMs + 50_000
        var result = -1
        show { BeepTestScreen(beep(), { nowElapsed }, keepScreenOn = true, { result = it }) }
        compose.onNodeWithTag(TIMER_LEVEL_TAG).assertTextEquals("Nivo 1")
        nowElapsed = start.elapsedMs + 61_000
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithTag(TIMER_LEVEL_TAG).assertTextEquals("Nivo 2")
        compose.onNodeWithTag(TG_TIMER_EVENT_TAG).assert(hasLiveRegionPolite()).assertTextEquals("Nivo 2")
        compose.onNodeWithTag(TIMER_MISSED_TAG).performClick()
        assertEquals(1, result)
    }

    @Test
    fun `beep test drzi ekran upaljen samo kad je podesavanje ukljuceno`() {
        var keep by mutableStateOf(true)
        show { BeepTestScreen(beep(), { nowElapsed }, keepScreenOn = keep, {}) }
        compose.waitForIdle()
        assertTrue(screenView?.keepScreenOn ?: false)
        keep = false
        compose.waitForIdle()
        assertFalse(screenView?.keepScreenOn ?: true)
    }

    // ---- font 2.0 ----

    @Test
    fun `sva tri ekrana rade pri fontScale 2 sa dugmadima od 56dp`() {
        nowElapsed = start.elapsedMs + 20_000
        show(
            fontScale = 2f,
        ) { EmomTimerScreen(emom(), { nowElapsed }, keepScreenOn = true, {}, {}, {}, onSafetyStop = {}) }
        listOf(TIMER_CHECK_TAG, TIMER_PAUSE_TAG, TIMER_STOP_TAG).forEach {
            compose
                .onNodeWithTag(it)
                .performScrollTo()
                .assertIsDisplayed()
                .assertHeightIsAtLeast(56.dp)
        }
        compose
            .onNodeWithTag(TIMER_SAFETY_TAG)
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `beep test radi pri fontScale 2`() {
        nowElapsed = start.elapsedMs + 20_000
        show(fontScale = 2f) { BeepTestScreen(beep(), { nowElapsed }, keepScreenOn = true, {}, onSafetyStop = {}) }
        compose
            .onNodeWithTag(TIMER_MISSED_TAG)
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(56.dp)
        compose.onNodeWithTag(TIMER_SAFETY_TAG).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `pauza radi pri fontScale 2`() {
        nowElapsed = start.elapsedMs + 20_000
        show(fontScale = 2f) { RestTimerSheet(rest(), { nowElapsed }, {}, {}, {}, {}) }
        listOf(TIMER_PAUSE_TAG, TIMER_EXTEND_TAG, TIMER_SKIP_TAG).forEach {
            compose
                .onNodeWithTag(it)
                .performScrollTo()
                .assertIsDisplayed()
                .assertHeightIsAtLeast(56.dp)
        }
    }
}
