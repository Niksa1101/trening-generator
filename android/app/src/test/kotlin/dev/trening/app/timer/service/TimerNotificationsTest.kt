package dev.trening.app.timer.service

import android.app.Notification
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.timer.logic.Moment
import dev.trening.app.timer.logic.RestTimerState
import dev.trening.app.timer.logic.TimerClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TimerNotificationsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun ongoingKoristiSistemskoOdbrojavanjeIAkcije() {
        val start = Moment(60_000, 1_700_000_060_000)
        val timer = RestTimerState("timer-1", 1, SENSITIVE_LABEL, TimerClock.countdown(start, 30_000))
        val now = Moment(start.elapsedMs + 5_000, start.wallMs + 5_000)
        val notification = TimerNotifications(context).ongoing(timer, now, "test-event")

        assertEquals("timer_ongoing", notification.channelId)
        assertEquals(start.wallMs + 30_000, notification.`when`)
        assertTrue(notification.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertTrue(notification.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
        assertEquals(listOf("+15 s", "Preskoči", "Pauza"), notification.actions.map { it.title.toString() })
        assertTrue(notification.actions.all { it.actionIntent.isImmutable })
        assertGenericPrivateVersion(notification)
    }

    @Test
    fun krajPauzeImaGenerickuJavnuVerziju() {
        val notification = TimerNotifications(context).alert()

        assertEquals("timer_alert", notification.channelId)
        assertGenericPrivateVersion(notification)
    }

    private fun assertGenericPrivateVersion(notification: Notification) {
        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
        val public = requireNotNull(notification.publicVersion)
        assertEquals("Trening u toku", public.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertNull(public.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertTrue(public.actions.isNullOrEmpty())
        assertNotNull(public.smallIcon)
        for (key in listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT)) {
            val text = notification.extras.getCharSequence(key).toString()
            assertFalse(text.contains(SENSITIVE_LABEL))
        }
    }

    private companion object {
        const val SENSITIVE_LABEL = "Bol u laktu 8/10"
    }
}
