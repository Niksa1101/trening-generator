package dev.trening.app.notification

import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import dev.trening.data.backup.BackupFailureReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Obaveštenja backupa (TECH 7.5, 8.5): kanal `reminders`, opšti tekst, bez zdravstvenih podataka. */
@RunWith(RobolectricTestRunner::class)
class BackupNotifierTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val manager: NotificationManager = context.getSystemService(NotificationManager::class.java)
    private val notifier = BackupNotifier(context)

    @Before
    fun createChannels() {
        NotificationChannels(context).ensureCreated()
    }

    private fun posted() = shadowOf(manager).allNotifications

    private fun text(notification: android.app.Notification): String =
        listOf(
            notification.extras.getCharSequence(NotificationCompat.EXTRA_TITLE),
            notification.extras.getCharSequence(NotificationCompat.EXTRA_TEXT),
            notification.extras.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT),
        ).joinToString(" ")

    @Test
    fun `neuspeh ide na kanal reminders sa razlogom`() {
        notifier.failed(BackupFailureReason.FOLDER_UNAVAILABLE.code)

        val notification = posted().single()
        assertEquals(NotificationChannels.Channel.REMINDERS.id, notification.channelId)
        assertEquals("Backup nije uspeo", notification.extras.getCharSequence(NotificationCompat.EXTRA_TITLE))
        assertTrue(text(notification).contains("Folder za backup nije dostupan"))
        assertNotNull(notification.contentIntent)
        assertEquals(android.app.Notification.VISIBILITY_PRIVATE, notification.visibility)
        assertNotNull(notification.publicVersion)
    }

    @Test
    fun `upozorenje razlikuje nikad napravljen backup od starog`() {
        notifier.overdue(neverMade = true)
        assertTrue(text(posted().single()).contains("Backup još nije napravljen."))

        notifier.overdue(neverMade = false)
        assertEquals("zamenjuje istu notifikaciju", 1, posted().size)
        assertTrue(text(posted().single()).contains("duže od 14 dana"))
    }

    @Test
    fun `kartica fajl po fajl ima tacan naslov`() {
        notifier.fileDue()

        assertEquals(
            "Sačuvaj nedeljni backup",
            posted().single().extras.getCharSequence(NotificationCompat.EXTRA_TITLE),
        )
    }

    @Test
    fun `tap na karticu salje samo akciju sacuvaj backup, bez extras i data, ostala obavestenja nemaju akciju`() {
        notifier.fileDue()
        notifier.failed(null)

        val intents =
            posted().associate {
                it.extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString() to
                    shadowOf(it.contentIntent).savedIntent
            }
        val save = intents.getValue("Sačuvaj nedeljni backup")
        assertEquals(ACTION_SAVE_BACKUP, save.action)
        assertEquals(null, save.extras)
        assertEquals(null, save.data)
        assertEquals(null, intents.getValue("Backup nije uspeo").action)
    }

    @Test
    fun `clear brise sva obavestenja o backupu`() {
        notifier.failed(null)
        notifier.overdue(neverMade = false)
        notifier.fileDue()
        assertEquals(3, posted().size)

        notifier.clear()

        assertTrue(posted().isEmpty())
    }

    @Test
    fun `nijedno obavestenje ne sadrzi zdravstvene podatke ni lozinku`() {
        for (reason in BackupFailureReason.entries) notifier.failed(reason.code)
        notifier.overdue(neverMade = true)
        notifier.fileDue()

        val forbidden = listOf("bol", "lakat", "povred", "puls", "zdravl", "lozinka:")
        for (notification in posted()) {
            val lower = text(notification).lowercase()
            for (word in forbidden) assertFalse("$word u: $lower", lower.contains(word))
        }
    }

    @Test
    fun `bez dozvole za obavestenja ne objavljuje nista`() {
        shadowOf(manager).setNotificationsEnabled(false)

        notifier.failed(null)

        assertTrue(posted().isEmpty())
    }
}
