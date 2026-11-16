package dev.trening.app.notification

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NotificationChannelsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val manager: NotificationManager = context.getSystemService(NotificationManager::class.java)

    @Test
    fun kanaliPostojePosleStartaAplikacije() {
        // TreningApp.onCreate ih pravi; Robolectric pokrece aplikaciju iz manifesta
        assertEquals(
            setOf("timer_ongoing", "timer_alert", "reminders"),
            manager.notificationChannels.map { it.id }.toSet(),
        )
    }

    @Test
    fun vaznostPoTech85() {
        NotificationChannels(context).ensureCreated()
        assertEquals(NotificationManager.IMPORTANCE_LOW, manager.getNotificationChannel("timer_ongoing").importance)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, manager.getNotificationChannel("timer_alert").importance)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, manager.getNotificationChannel("reminders").importance)
    }

    @Test
    fun ponovljenoPravljenjeJeIdempotentno() {
        val channels = NotificationChannels(context)
        channels.ensureCreated()
        channels.ensureCreated()
        channels.ensureCreated()
        assertEquals(3, manager.notificationChannels.size)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, manager.getNotificationChannel("timer_alert").importance)
    }

    @Test
    fun kanaliSuPrivatniNaZakljucanomEkranuAAlarmJeBezZvuka() {
        NotificationChannels(context).ensureCreated()
        manager.notificationChannels.forEach {
            assertEquals(it.id, Notification.VISIBILITY_PRIVATE, it.lockscreenVisibility)
        }
        assertNull(manager.getNotificationChannel("timer_alert").sound)
    }

    @Test
    fun imenaSuNaSrpskom() {
        NotificationChannels(context).ensureCreated()
        assertEquals("Trening u toku", manager.getNotificationChannel("timer_ongoing").name)
        assertEquals("Kraj pauze", manager.getNotificationChannel("timer_alert").name)
        assertEquals("Podsetnici", manager.getNotificationChannel("reminders").name)
    }
}
