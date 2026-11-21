package dev.trening.app.timer.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.timer.logic.CueTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Duration

private class RecordingPlayer(
    val alarmUsage: Boolean,
    private val works: Boolean = true,
) : BeepPlayer {
    val played = mutableListOf<Beep>()
    var released = false

    override fun play(beep: Beep): Boolean {
        played += beep
        return works
    }

    override fun release() {
        released = true
    }
}

@RunWith(RobolectricTestRunner::class)
class AlarmTimerSoundTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val audioManager = requireNotNull(context.getSystemService(AudioManager::class.java))
    private val settings = FakeSettings()
    private val players = mutableListOf<RecordingPlayer>()
    private lateinit var sound: AlarmTimerSound

    @Before
    fun prepare() {
        sound =
            AlarmTimerSound(settings, DuckingAudioFocus(audioManager)) { alarmUsage ->
                RecordingPlayer(alarmUsage).also { players += it }
            }
    }

    private fun lastRequest() = shadowOf(audioManager).lastAudioFocusRequest?.audioFocusRequest

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test
    fun `signali pustaju zvuk svoje vrste`() {
        sound.play(CueTone.TICK)
        sound.play(CueTone.START)
        sound.play(CueTone.END)

        assertEquals(1, players.size)
        assertEquals(listOf(Beep.SHORT, Beep.LONG, Beep.TRIPLE), players.single().played)
    }

    @Test
    fun `iskljucen zvuk ne pusta zvuk i ne trazi fokus`() {
        settings.soundEnabled = false
        sound.play(CueTone.END)

        assertTrue(players.isEmpty())
        assertNull(lastRequest())
    }

    @Test
    fun `iskljucena vibracija ne utice na zvuk`() {
        settings.vibrationEnabled = false
        sound.play(CueTone.START)

        assertEquals(listOf(Beep.LONG), players.single().played)
    }

    @Test
    fun `fokus utisava muziku i oslobadja se posle poslednjeg signala`() {
        sound.play(CueTone.TICK)
        val request = requireNotNull(lastRequest())
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, request.focusGain)
        assertEquals(AudioAttributes.USAGE_ALARM, request.audioAttributes.usage)
        assertNull(shadowOf(audioManager).lastAbandonedAudioFocusRequest)

        // 3-2-1: svaki signal produzava drzanje fokusa, a jedan zahtev ostaje na snazi.
        idle(1_000)
        sound.play(CueTone.TICK)
        idle(1_000)
        sound.play(CueTone.TICK)
        assertSame(request, lastRequest())
        assertNull(shadowOf(audioManager).lastAbandonedAudioFocusRequest)

        idle(DuckingAudioFocus.HOLD_MS + 1)
        assertSame(request, shadowOf(audioManager).lastAbandonedAudioFocusRequest)

        sound.play(CueTone.END)
        assertNotNull(lastRequest())
        assertFalse(request === lastRequest())
    }

    @Test
    fun `izbor zvuka interfejsa pravi nov player i nov fokus`() {
        sound.play(CueTone.TICK)
        val first = requireNotNull(lastRequest())
        settings.soundUsageAlarm = false
        sound.play(CueTone.TICK)

        assertEquals(listOf(true, false), players.map { it.alarmUsage })
        assertTrue(players.first().released)
        val second = requireNotNull(lastRequest())
        assertEquals(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION, second.audioAttributes.usage)
        assertSame(first, shadowOf(audioManager).lastAbandonedAudioFocusRequest)
    }

    @Test
    fun `release oslobadja player i fokus`() {
        sound.play(CueTone.END)
        val request = lastRequest()
        sound.release()

        assertTrue(players.single().released)
        assertSame(request, shadowOf(audioManager).lastAbandonedAudioFocusRequest)
    }

    @Test
    fun `rezerva se koristi samo kad SoundPool ne uspe`() {
        val backup = RecordingPlayer(true)
        var created = 0
        val player =
            FallbackBeepPlayer(RecordingPlayer(true, works = false)) {
                created++
                backup
            }

        assertTrue(player.play(Beep.SHORT))
        assertEquals(1, created)
        assertEquals(listOf(Beep.SHORT), backup.played)

        var backupCreated = false
        val healthy =
            FallbackBeepPlayer(RecordingPlayer(true)) {
                backupCreated = true
                backup
            }
        assertTrue(healthy.play(Beep.TRIPLE))
        assertFalse(backupCreated)
    }

    @Test
    fun `proizvodna instanca ucitava zvukove i ne pada bez uredjaja`() {
        val real = AlarmTimerSound.create(context, settings)
        CueTone.entries.forEach { real.play(it) }
        real.release()
        assertNotNull(lastRequest())
    }

    @Test
    fun `atributi prate izbor upotrebe`() {
        assertEquals(AudioAttributes.USAGE_ALARM, audioAttributes(true).usage)
        assertEquals(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION, audioAttributes(false).usage)
    }
}
