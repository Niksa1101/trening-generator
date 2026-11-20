package dev.trening.app.timer.service

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.trening.app.timer.logic.Moment
import dev.trening.app.timer.logic.RestTimerState
import dev.trening.app.timer.logic.TimerClock
import dev.trening.app.timer.logic.clockState
import dev.trening.app.timer.logic.countdownEndElapsed
import dev.trening.data.prefs.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

// Android's SDK level selects the same atomic file replacement branch used on actual devices.
@RunWith(RobolectricTestRunner::class)
class TimerControllerTest {
    @get:Rule
    val directory = TemporaryFolder()

    @Test
    fun `pokrece pauzu i cuva isti tajmer kroz pauziranje produzenje i preskakanje`() =
        runTest {
            val fixture = Fixture(directory.root, backgroundScope)
            val controller = fixture.controller()
            controller.startSession()
            val timer = fixture.countdown(30_000)
            controller.start(timer)

            assertTrue(fixture.serviceStarts > 0)
            assertTrue(controller.sessionRunning.value)
            assertEquals(timer, controller.state.value)
            fixture.advance(7_000)
            controller.pauseOrResume()
            fixture.advance(20_000)
            assertEquals(23_000L, fixture.remaining(controller))

            controller.extend()
            assertEquals(38_000L, fixture.remaining(controller))
            controller.pauseOrResume()
            fixture.advance(3_000)
            assertEquals(35_000L, fixture.remaining(controller))

            controller.skip()
            assertEquals(0L, fixture.remaining(controller))
            assertEquals(timer.id, controller.state.value?.id)
        }

    @Test
    fun `servis ceka 15 minuta bez aktivnog tajmera`() =
        runTest {
            val fixture = Fixture(directory.root, backgroundScope)
            val controller = fixture.controller()
            controller.startSession()
            controller.start(fixture.countdown(30_000))
            fixture.advance(30_000)
            assertTrue(controller.fire(requireNotNull(controller.alarmEventId)))

            fixture.advance(15 * 60_000 - 1)
            controller.tick()
            assertTrue(controller.sessionRunning.value)

            fixture.advance(1)
            controller.tick()
            assertFalse(controller.sessionRunning.value)
            assertNull(controller.state.value)
            assertNull(fixture.preferences.timerState.first())
        }

    @Test
    fun `alarm ne moze da zavrsi produzeni tajmer ranije i obradjuje se jednom posle oporavka`() =
        runTest {
            val fixture = Fixture(directory.root, backgroundScope)
            val controller = fixture.controller()
            controller.startSession()
            controller.start(fixture.countdown(30_000))
            val initialEvent = requireNotNull(controller.alarmEventId)
            assertFalse(controller.fire(initialEvent))

            controller.extend()
            fixture.advance(30_000)
            assertFalse(controller.fire(initialEvent))

            val recovered = fixture.controller()
            recovered.restore()
            assertEquals(15_000L, fixture.remaining(recovered))
            val recoveredEvent = requireNotNull(recovered.alarmEventId)
            assertEquals(controller.alarmEventId, recoveredEvent)
            assertEquals(
                countdownEndElapsed(requireNotNull(controller.state.value).clock),
                countdownEndElapsed(requireNotNull(recovered.state.value).clock),
            )

            fixture.advance(15_000)
            assertTrue(recovered.fire(recoveredEvent))
            assertFalse(recovered.fire(recoveredEvent))

            val afterFire = fixture.controller()
            afterFire.restore()
            assertFalse(afterFire.fire(recoveredEvent))
        }

    private class Fixture(
        directory: File,
        scope: CoroutineScope,
    ) {
        val preferences =
            AppPreferences(PreferenceDataStoreFactory.create(scope = scope) { File(directory, "test.preferences_pb") })
        private var now = Moment(500_000, 1_700_000_500_000)
        var serviceStarts = 0
            private set

        fun controller() = TimerController(preferences, { now }, { serviceStarts++ })

        fun advance(ms: Long) {
            now = Moment(now.elapsedMs + ms, now.wallMs + ms)
        }

        fun countdown(durationMs: Long) = RestTimerState("timer-1", 1, "Pauza", TimerClock.countdown(now, durationMs))

        fun remaining(controller: TimerController): Long? =
            controller.state.value?.let { clockState(it.clock, now.elapsedMs).remainingMs }
    }
}
