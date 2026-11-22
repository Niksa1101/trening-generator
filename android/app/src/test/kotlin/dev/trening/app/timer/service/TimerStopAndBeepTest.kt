package dev.trening.app.timer.service

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.trening.app.timer.logic.ActiveTimerCodec
import dev.trening.app.timer.logic.BeepTest
import dev.trening.app.timer.logic.BeepTimerState
import dev.trening.app.timer.logic.Moment
import dev.trening.app.timer.logic.TimerOwner
import dev.trening.data.prefs.AppPreferences
import dev.trening.engine.model.TestCode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class TimerStopAndBeepTest {
    @get:Rule
    val directory = TemporaryFolder()

    private val start = Moment(500_000, 1_700_000_500_000)

    private fun beep() =
        BeepTimerState("b", 1, "Beep Z", requireNotNull(BeepTest.clock(TestCode.BEEP_Z, start)), TestCode.BEEP_Z)

    @Test
    fun `beep tajmer prolazi kroz kodek i cuva se bez naziva`() =
        runTest {
            val timer = beep().copy(owner = TimerOwner.TEST_BATTERY)
            assertEquals(timer, ActiveTimerCodec.decode(ActiveTimerCodec.encode(timer)))

            val preferences =
                AppPreferences(
                    PreferenceDataStoreFactory.create(
                        scope = backgroundScope,
                    ) { File(directory.root, "p.preferences_pb") },
                )
            val controller = TimerController(preferences, { start }, {})
            controller.startSession()
            controller.start(timer)

            val saved = requireNotNull(preferences.timerState.first())
            assertEquals("interval", saved.kind)
            assertEquals(60_000L, saved.intervalMs)
            assertNull(saved.rounds)
            val json = requireNotNull(saved.activeTimerJson)
            assertTrue(json.contains("\"beep\""))
            assertFalse(json.contains("Beep Z"))
            assertEquals(TimerOwner.TEST_BATTERY, saved.restore(start)?.timer?.owner)

            val legacy = saved.copy(activeTimerJson = json.replace(",\"owner\":\"TEST_BATTERY\"", ""))
            assertFalse(checkNotNull(legacy.activeTimerJson).contains("\"owner\""))
            assertEquals(TimerOwner.PLAN_DAY, legacy.restore(start)?.timer?.owner)
        }

    @Test
    fun `stopTimer gasi tajmer a sesija ostaje`() =
        runTest {
            val preferences =
                AppPreferences(
                    PreferenceDataStoreFactory.create(
                        scope = backgroundScope,
                    ) { File(directory.root, "q.preferences_pb") },
                )
            val controller = TimerController(preferences, { start }, {})
            controller.startSession()
            controller.start(beep())
            val event = requireNotNull(controller.alarmEventId)

            controller.stopTimer("tudj-event")
            assertNotNull(controller.state.value)

            controller.stopTimer(event)
            assertNull(controller.state.value)
            assertTrue(controller.sessionRunning.value)
            assertNull(controller.alarmEventId)
            assertEquals("session", preferences.timerState.first()?.kind)
        }
}
