package dev.trening.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.feature.backup.BackupDocumentRequest
import dev.trening.app.feature.backup.CreateBackupDocument
import dev.trening.app.lock.UnlockedAppRule
import dev.trening.app.notification.ACTION_SAVE_BACKUP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * Obaveštenje "Sačuvaj nedeljni backup" (T069) šalje samo akciju, bez extras i data (D139). `MainActivity` je pamti kao
 * zahtev koji "Danas" troši kad je kartica dospela.
 */
@RunWith(RobolectricTestRunner::class)
class MainActivityBackupActionTest {
    @get:Rule(order = 0)
    val unlocked = UnlockedAppRule()

    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val requests get() = (context as TreningApp).container.backupSaveRequests

    private fun saveIntent(): Intent = Intent(context, MainActivity::class.java).setAction(ACTION_SAVE_BACKUP)

    @Test
    fun obicanStartNeTrazi() {
        Robolectric.buildActivity(MainActivity::class.java).setup()

        assertFalse(requests.pending.value)
    }

    @Test
    fun akcijaPriStartuPamtiZahtev() {
        Robolectric.buildActivity(MainActivity::class.java, saveIntent()).setup()

        assertTrue(requests.pending.value)
    }

    @Test
    fun rekreacijaNePonavljaPotroseniZahtev() {
        val controller = Robolectric.buildActivity(MainActivity::class.java, saveIntent()).setup()
        assertTrue(requests.pending.value)
        requests.clear()

        controller.recreate()

        assertFalse(requests.pending.value)
    }

    @Test
    fun pokretanjeIzIstorijeNeTraziBackup() {
        val fromHistory = saveIntent().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)

        Robolectric.buildActivity(MainActivity::class.java, fromHistory).setup()

        assertFalse(requests.pending.value)
    }

    @Test
    fun akcijaUNovomIntentuPamtiZahtev() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertFalse(requests.pending.value)

        controller.newIntent(saveIntent())

        assertTrue(requests.pending.value)
    }

    @Test
    fun akcijaSaExtrasIDataSeCistiAliZahtevOstaje() {
        val dirty = saveIntent().putExtra("route", "KljucNevazi").setData(Uri.parse("dev.trening://kljuc"))

        val controller = Robolectric.buildActivity(MainActivity::class.java, dirty).setup()

        assertTrue(requests.pending.value)
        assertNull(controller.get().intent.extras)
        assertNull(controller.get().intent.data)
    }

    @Test
    fun glavniEkranOtvaraPickerKrozActivityResultRegistry() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val launcher = activity.activityResultRegistry.register("backup", CreateBackupDocument()) { }

        launcher.launch(BackupDocumentRequest("backup.tgbak", initialUri = null))

        val started = checkNotNull(shadowOf(activity).nextStartedActivityForResult)
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, started.intent.action)
        assertEquals("backup.tgbak", started.intent.getStringExtra(Intent.EXTRA_TITLE))
    }

    @Test
    fun tudjaAkcijaNeTrazi() {
        val other = Intent(context, MainActivity::class.java).setAction("dev.trening.action.NESTO_DRUGO")

        Robolectric.buildActivity(MainActivity::class.java, other).setup()

        assertFalse(requests.pending.value)
    }
}
