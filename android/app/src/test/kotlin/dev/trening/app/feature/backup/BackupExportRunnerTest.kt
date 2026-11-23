package dev.trening.app.feature.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.SessionContainer
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.security.BackupPasswordStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileNotFoundException

/**
 * Jedini ulaz za izvoz (T069): jedan izvoz odjednom, obaveštenja posle ishoda i pamćenje lokacije za picker
 * "fajl po fajl" (TECH 7.3).
 */
@RunWith(RobolectricTestRunner::class)
class BackupExportRunnerTest {
    @get:Rule
    val directory = TemporaryFolder()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: TreningDatabase
    private lateinit var storage: FakeBackupStorage
    private lateinit var preferences: AppPreferences
    private lateinit var alerts: RecordingAlerts
    private lateinit var runner: BackupExportRunner
    private val scope = CoroutineScope(Job() + Dispatchers.Default)

    @Before
    fun setUp() {
        db = inMemoryDatabase(context)
        storage = FakeBackupStorage()
        preferences = AppPreferences(InMemoryPreferencesStore())
        alerts = RecordingAlerts()
        val passwordStore = BackupPasswordStore(File(directory.root, "keys/backup_pw.bin"), TestSecretWrapper())
        passwordStore.set("tačna konjska baterija")
        runBlocking { preferences.setBackupFolderUri("content://fake/tree/backup") }
        val export =
            ExportBackupUseCase(
                sessions = FakeSessionAccess(SessionContainer(db)),
                readPassword = passwordStore::read,
                storage = storage,
                preferences = preferences,
                clock = FakeAppClock(),
                appVersion = "0.1.0 (1)",
                io = Dispatchers.Unconfined,
                kdf = FAST_KDF,
            )
        runner = BackupExportRunner(export, preferences, alerts, scope)
    }

    @After
    fun tearDown() {
        scope.coroutineContext[Job]?.cancel()
        db.close()
    }

    @Test
    fun `uspeh brise obavestenja o backupu`() {
        val result = runBlocking { runner.run(null, BackupTrigger.SCHEDULED) }

        assertTrue(result is BackupResult.Success)
        assertEquals(listOf("clear"), alerts.events)
    }

    @Test
    fun `neuspeh zakazanog izvoza javlja razlog, a rucni neuspeh ne`() {
        storage.createFailure = FileNotFoundException("folder nestao")

        runBlocking { runner.run(null, BackupTrigger.SCHEDULED) }
        runBlocking { runner.run(null, BackupTrigger.MANUAL) }

        assertEquals(listOf("failed:folder_unavailable"), alerts.events)
    }

    @Test
    fun `izvoz u dokument pamti lokaciju za sledeci picker`() {
        val document = storage.add("novi.tgbak")

        val result = runBlocking { runner.run(BackupDestination.Document(document), BackupTrigger.MANUAL) }

        assertTrue(result is BackupResult.Success)
        assertEquals(document, runBlocking { preferences.backupLastLocationUri.first() })
    }

    @Test
    fun `izvoz u folder ne pamti lokaciju dokumenta`() {
        runBlocking { runner.run(null, BackupTrigger.MANUAL) }

        assertNull(runBlocking { preferences.backupLastLocationUri.first() })
    }

    @Test
    fun `dva istovremena izvoza idu jedan za drugim, sa dva razlicita fajla`() {
        val results =
            runBlocking {
                val first = async { runner.run(null, BackupTrigger.MANUAL) }
                val second = async { runner.run(null, BackupTrigger.MANUAL) }
                listOf(first.await(), second.await())
            }

        assertTrue(results.all { it is BackupResult.Success })
        assertEquals(2, storage.files.size)
        assertEquals(2, storage.namesInFolder().size)
        assertEquals(0, storage.overwrites)
    }

    @Test
    fun `running je tacan dok izvoz traje`() {
        assertEquals(false, runner.running.value)
        runBlocking {
            val job = launch { runner.run(null, BackupTrigger.MANUAL) }
            job.join()
        }
        assertEquals(false, runner.running.value)
    }
}
