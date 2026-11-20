package dev.trening.app.timer.service

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import dev.trening.app.timer.logic.Moment
import dev.trening.app.timer.logic.RestTimerState
import dev.trening.app.timer.logic.TimerClock
import dev.trening.data.prefs.AppPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException

class TimerAlarmPersistenceTest {
    @Test
    fun `alarm salje signal tek posle trajnog upisa zavrsetka`() =
        runTest {
            val store = FailingStore()
            val preferences = AppPreferences(store)
            var now = Moment(elapsedMs = 1_000, wallMs = 61_000)
            val controller = TimerController(preferences, { now }, {})
            controller.start(RestTimerState("rest", 1, "Pauza", TimerClock.countdown(now, 1_000)))
            val eventId = requireNotNull(controller.alarmEventId)

            now = Moment(elapsedMs = 2_000, wallMs = 62_000)
            store.failWrites = true
            assertFalse(controller.fire(eventId))
            assertTrue(controller.runtime.value.finished)

            store.failWrites = false
            val recovered = TimerController(preferences, { now }, {})
            recovered.restore()
            assertTrue(recovered.fire(eventId))
            assertFalse(recovered.fire(eventId))
        }

    private class FailingStore : DataStore<Preferences> {
        private val state = MutableStateFlow<Preferences>(emptyPreferences())
        override val data: Flow<Preferences> = state
        var failWrites = false

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            if (failWrites) throw IOException("Simulated write failure")
            return transform(state.value).also { state.value = it }
        }
    }
}
