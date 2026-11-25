package dev.trening.app.feature.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import dev.trening.app.di.SessionContainer
import dev.trening.app.notification.BackupAlerts
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.prefs.BackupMode
import dev.trening.data.repo.RetentionJob
import dev.trening.data.security.BackupPasswordStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.time.Duration

/** Zapisuje šta je posao javio korisniku (bez Androida). */
class RecordingAlerts : BackupAlerts {
    val events = mutableListOf<String>()

    override fun failed(reasonCode: String?) {
        events += "failed:$reasonCode"
    }

    override fun overdue(neverMade: Boolean) {
        events += "overdue:$neverMade"
    }

    override fun setupNeeded() {
        events += "setupNeeded"
    }

    override fun fileDue() {
        events += "fileDue"
    }

    override fun clear() {
        events += "clear"
    }
}

/**
 * Posao backupa bez WorkManager-a (T069, TECH 7.4–7.5): zatvorena sesija postavlja `backupDue` i nikad ne otvara
 * bazu, otključavanje izvozi, "fajl po fajl" ne piše sam, a neuspeh i kašnjenje daju obaveštenja.
 */
@RunWith(RobolectricTestRunner::class)
class BackupJobsTest {
    @get:Rule
    val directory = TemporaryFolder()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val password = "tačna konjska baterija"
    private val folder = "content://fake/tree/backup"

    private lateinit var db: TreningDatabase
    private lateinit var storage: FakeBackupStorage
    private lateinit var preferences: AppPreferences
    private lateinit var clock: FakeAppClock
    private lateinit var passwordStore: BackupPasswordStore
    private lateinit var sessions: FakeSessionAccess
    private lateinit var alerts: RecordingAlerts
    private lateinit var jobs: BackupJobs
    private val scope = CoroutineScope(Job() + Dispatchers.Unconfined)
    private var snapshotReads = 0
    private var retentionLookups = 0

    @Before
    fun setUp() {
        db = inMemoryDatabase(context)
        storage = FakeBackupStorage()
        preferences = AppPreferences(InMemoryPreferencesStore())
        clock = FakeAppClock()
        passwordStore = BackupPasswordStore(File(directory.root, "keys/backup_pw.bin"), TestSecretWrapper())
        passwordStore.set(password)
        sessions = FakeSessionAccess(SessionContainer(db))
        alerts = RecordingAlerts()
        runBlocking {
            preferences.setBackupFolderUri(folder)
            preferences.markBackupTrackingStart(clock.instant.minus(Duration.ofDays(40)).toEpochMilli())
        }
        val export =
            ExportBackupUseCase(
                sessions = sessions,
                readPassword = passwordStore::read,
                storage = storage,
                preferences = preferences,
                clock = clock,
                appVersion = "0.1.0 (1)",
                io = Dispatchers.Unconfined,
                kdf = FAST_KDF,
                readSnapshot = { session ->
                    snapshotReads++
                    session.backupReader().read()
                },
            )
        val runner = BackupExportRunner(export, preferences, alerts, scope)
        val maintenance =
            BackupMaintenance(
                sessions = sessions,
                preferences = preferences,
                isCharging = { false },
                io = Dispatchers.Unconfined,
                retentionOf = { session ->
                    retentionLookups++
                    RetentionJob(db).also { check(session.isClosed.not()) }
                },
            )
        jobs =
            BackupJobs(
                status = BackupStatusReader(preferences, passwordStore::exists),
                runner = runner,
                maintenance = maintenance,
                alerts = alerts,
                preferences = preferences,
                clock = clock,
                io = Dispatchers.Unconfined,
            )
    }

    @After
    fun tearDown() {
        scope.coroutineContext[Job]?.cancel()
        db.close()
    }

    private fun run(kind: BackupRun) = runBlocking { jobs.run(kind) }

    private fun lastSuccessDaysAgo(days: Long) =
        runBlocking {
            preferences.recordBackupSuccess(clock.instant.minus(Duration.ofDays(days)).toEpochMilli(), "stari.tgbak")
        }

    @Test
    fun `zatvorena sesija postavlja backupDue i nikad ne otvara bazu`() {
        sessions.session = null

        run(BackupRun.WEEKLY)

        runBlocking {
            assertTrue(preferences.backupDue.first())
            // Nema pokušaja ni statusa neuspeha: zaključano nije greška (TECH 7.4).
            assertNull(preferences.lastBackupAttempt.first())
        }
        assertEquals("baza se ne čita", 0, snapshotReads)
        assertEquals("retencija ne dira bazu", 0, retentionLookups)
        assertTrue(storage.files.isEmpty())
    }

    @Test
    fun `WorkManager posao sa zatvorenom sesijom uspeva, postavlja backupDue i ne cita bazu`() {
        sessions.session = null
        val worker =
            TestListenableWorkerBuilder<BackupWorker>(context)
                .setWorkerFactory(BackupWorkerFactory { jobs })
                .setInputData(BackupScheduler.inputOf(BackupRun.WEEKLY))
                .build()

        val result = runBlocking { worker.doWork() }

        assertEquals(ListenableWorker.Result.success(), result)
        assertTrue(runBlocking { preferences.backupDue.first() })
        assertEquals(0, snapshotReads)
    }

    @Test
    fun `otkljucavanje posle zatvorene sesije izvozi i skida backupDue`() {
        sessions.session = null
        run(BackupRun.WEEKLY)
        assertTrue(runBlocking { preferences.backupDue.first() })

        sessions.session = SessionContainer(db)
        run(BackupRun.UNLOCK)

        assertEquals(1, snapshotReads)
        assertEquals(1, storage.files.size)
        runBlocking {
            assertFalse(preferences.backupDue.first())
            assertEquals(clock.instant.toEpochMilli(), preferences.lastBackupSuccess.first()?.atEpochMs)
        }
        assertTrue("posle uspeha obaveštenja se brišu", "clear" in alerts.events)
    }

    @Test
    fun `otkljucavanje ne izvozi kad je backup svez i nije dospeo`() {
        lastSuccessDaysAgo(2)

        run(BackupRun.UNLOCK)

        assertEquals(0, snapshotReads)
        assertTrue(storage.files.isEmpty())
    }

    @Test
    fun `nedeljni prolaz izvozi i kad je prozor stigao dan ranije`() {
        lastSuccessDaysAgo(6)

        run(BackupRun.WEEKLY)

        assertEquals(1, storage.files.size)
    }

    @Test
    fun `nedeljni prolaz ne pravi drugi backup istog dana kad je ručni tek urađen`() {
        lastSuccessDaysAgo(1)

        run(BackupRun.WEEKLY)

        assertTrue(storage.files.isEmpty())
    }

    @Test
    fun `iskljucena automatika ne izvozi i ne postavlja backupDue`() {
        runBlocking { preferences.setBackupAutoEnabled(false) }

        run(BackupRun.WEEKLY)

        assertTrue(storage.files.isEmpty())
        assertFalse(runBlocking { preferences.backupDue.first() })
    }

    @Test
    fun `fajl po fajl ne pise sam, nego postavlja backupDue i javlja karticu`() {
        runBlocking {
            preferences.setBackupMode(BackupMode.FILE_BY_FILE)
            preferences.setBackupFolderUri(null)
        }
        lastSuccessDaysAgo(8)

        run(BackupRun.WEEKLY)

        assertTrue(storage.files.isEmpty())
        assertTrue(runBlocking { preferences.backupDue.first() })
        assertTrue("fileDue" in alerts.events)
    }

    @Test
    fun `fajl po fajl pri otkljucavanju ne javlja obaveštenje, kartica je na Danas`() {
        runBlocking {
            preferences.setBackupMode(BackupMode.FILE_BY_FILE)
            preferences.setBackupFolderUri(null)
        }
        lastSuccessDaysAgo(8)

        run(BackupRun.UNLOCK)

        assertTrue(alerts.events.isEmpty())
        assertTrue(runBlocking { preferences.backupDue.first() })
    }

    @Test
    fun `nepodeseno nista ne izvozi, ne pise neuspeh, a nikad napravljen backup daje upozorenje`() {
        passwordStore.delete()

        run(BackupRun.WEEKLY)

        assertTrue(storage.files.isEmpty())
        assertNull(runBlocking { preferences.lastBackupAttempt.first() })
        assertEquals(listOf("overdue:true"), alerts.events)
    }

    @Test
    fun `iskljucen podsetnik ne sprecava nedeljni posao`() {
        sessions.session = null
        lastSuccessDaysAgo(20)
        runBlocking { preferences.updateReminderSettings { it.copy(backupEnabled = false) } }

        run(BackupRun.WEEKLY)

        assertTrue(runBlocking { preferences.backupDue.first() })
        assertTrue(alerts.events.isEmpty())
    }

    @Test
    fun `svez rucni backup ne zamenjuje podesen cilj backupa`() {
        lastSuccessDaysAgo(2)
        runBlocking { preferences.setBackupFolderUri(null) }

        run(BackupRun.WEEKLY)

        assertEquals(listOf("setupNeeded"), alerts.events)
    }

    @Test
    fun `nedeljni posao upozorava posle 15 dana i kad je automatski izvoz iskljucen`() {
        lastSuccessDaysAgo(15)
        runBlocking { preferences.setBackupAutoEnabled(false) }
        val lastAttempt = runBlocking { preferences.lastBackupAttempt.first() }

        run(BackupRun.WEEKLY)

        assertTrue(storage.files.isEmpty())
        assertEquals(lastAttempt, runBlocking { preferences.lastBackupAttempt.first() })
        assertEquals(listOf("overdue:false"), alerts.events)
    }

    @Test
    fun `neuspeh zakazanog izvoza javlja razlog, a stari backup javlja i upozorenje`() {
        storage.listFailure = FileNotFoundException("folder nestao")
        lastSuccessDaysAgo(20)

        run(BackupRun.WEEKLY)

        assertEquals(listOf("failed:folder_unavailable", "overdue:false"), alerts.events)
        runBlocking {
            assertEquals("folder_unavailable", preferences.lastBackupAttempt.first()?.reason)
            // Neuspeh ne dira poslednji uspeh, pa upozorenje na 14 dana ostaje.
            assertEquals(
                clock.instant.minus(Duration.ofDays(20)).toEpochMilli(),
                preferences.lastBackupSuccess.first()?.atEpochMs,
            )
        }
    }

    @Test
    fun `svez uspesan backup ne daje nikakvo upozorenje`() {
        run(BackupRun.WEEKLY)

        assertEquals(1, storage.files.size)
        assertEquals(listOf("clear"), alerts.events)
    }

    @Test
    fun `retencija radi samo u otvorenoj sesiji i pamti vreme poslednjeg prolaza`() {
        lastSuccessDaysAgo(1)

        run(BackupRun.WEEKLY)

        assertEquals(1, retentionLookups)
        assertEquals(
            clock.instant.toEpochMilli(),
            runBlocking { preferences.retentionLastRunAt.first() },
        )
    }

    @Test
    fun `retencija se ne ponavlja pre isteka nedelje`() {
        lastSuccessDaysAgo(1)
        run(BackupRun.WEEKLY)
        clock.advance(Duration.ofDays(2))

        run(BackupRun.UNLOCK)

        assertEquals(1, retentionLookups)
    }

    @Test
    fun `nikad ne baca zbog prazne baze ili nepodesenog backupa`() {
        sessions.session = null
        passwordStore.delete()
        runBlocking { preferences.setBackupFolderUri(null) }

        run(BackupRun.WEEKLY)
        run(BackupRun.UNLOCK)

        assertEquals(0, snapshotReads)
    }
}
