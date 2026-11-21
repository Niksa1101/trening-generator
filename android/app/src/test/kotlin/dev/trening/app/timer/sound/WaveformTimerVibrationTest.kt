package dev.trening.app.timer.sound

import dev.trening.app.timer.logic.CueTone
import dev.trening.data.prefs.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class FakeSettings(
    override var soundEnabled: Boolean = true,
    override var vibrationEnabled: Boolean = true,
    override var soundUsageAlarm: Boolean = true,
) : SignalSettings

class WaveformTimerVibrationTest {
    private val settings = FakeSettings()
    private val played = mutableListOf<VibrationPattern>()
    private val vibration = WaveformTimerVibration(settings) { played += it }

    @Test
    fun `signal pokrece talas za svoju vrstu`() {
        vibration.vibrate(CueTone.TICK)
        vibration.vibrate(CueTone.END)

        assertEquals(2, played.size)
        assertEquals(vibrationFor(CueTone.TICK).timingsMs.toList(), played[0].timingsMs.toList())
        assertEquals(vibrationFor(CueTone.END).timingsMs.toList(), played[1].timingsMs.toList())
    }

    @Test
    fun `iskljucena vibracija ne vibrira a zvuk ostaje nezavisan`() {
        settings.vibrationEnabled = false
        settings.soundEnabled = true
        vibration.vibrate(CueTone.END)

        assertEquals(0, played.size)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `podesavanja prate tokove iz preferences`() {
        val sound = MutableStateFlow(true)
        val vibrationFlow = MutableStateFlow(true)
        val alarm = MutableStateFlow(true)
        val scope: CoroutineScope = TestScope(UnconfinedTestDispatcher())
        val live = PreferenceSignalSettings(sound, vibrationFlow, alarm, scope)

        assertTrue(live.soundEnabled && live.vibrationEnabled && live.soundUsageAlarm)
        assertTrue(AppPreferences.DEFAULT_SOUND_USAGE_ALARM)
        sound.value = false
        alarm.value = false
        assertFalse(live.soundEnabled)
        assertTrue(live.vibrationEnabled)
        assertFalse(live.soundUsageAlarm)
        vibrationFlow.value = false
        assertFalse(live.vibrationEnabled)
    }
}
