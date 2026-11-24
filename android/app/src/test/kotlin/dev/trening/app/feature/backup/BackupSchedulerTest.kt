package dev.trening.app.feature.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import dev.trening.app.time.FakeAppClock
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.prefs.BackupMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.util.concurrent.TimeUnit

/** WorkManager raspored backupa (TECH 7.5) i pokretanje izvoza pri otključavanju (TECH 7.4), sa test pomoćnicima. */
@RunWith(RobolectricTestRunner::class)
class BackupSchedulerTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val ran = mutableListOf<BackupRun>()
    private lateinit var preferences: AppPreferences
    private lateinit var clock: FakeAppClock
    private lateinit var scheduler: BackupScheduler
    private lateinit var workManager: WorkManager

    @Before
    fun setUp() {
        val factory = BackupWorkerFactory { BackupJobRunner { kind -> ran += kind } }
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration
                .Builder()
                .setExecutor(SynchronousExecutor())
                .setWorkerFactory(factory)
                .build(),
        )
        workManager = WorkManager.getInstance(context)
        preferences = AppPreferences(InMemoryPreferencesStore())
        clock = FakeAppClock()
        val maintenance =
            BackupMaintenance(
                sessions = FakeSessionAccess(null),
                preferences = preferences,
                isCharging = { false },
                io = Dispatchers.Unconfined,
            )
        scheduler =
            BackupScheduler(
                workManager = { workManager },
                status = BackupStatusReader(preferences) { true },
                maintenance = maintenance,
                clock = clock,
                io = Dispatchers.Unconfined,
            )
    }

    private fun infos(name: String): List<WorkInfo> = workManager.getWorkInfosForUniqueWork(name).get()

    private fun configure(
        mode: BackupMode = BackupMode.FOLDER,
        lastSuccessDaysAgo: Long? = null,
        due: Boolean = false,
        retentionRecent: Boolean = true,
    ) = runBlocking {
        preferences.setBackupMode(mode)
        if (mode == BackupMode.FOLDER) preferences.setBackupFolderUri("content://tree/x")
        lastSuccessDaysAgo?.let {
            preferences.recordBackupSuccess(clock.instant.minus(Duration.ofDays(it)).toEpochMilli(), "a.tgbak")
        }
        preferences.setBackupDue(due)
        if (retentionRecent) preferences.setRetentionLastRunAt(clock.instant.toEpochMilli())
    }

    @Test
    fun `nedeljni posao je jedinstven, 7 dana sa 1 danom fleksa, bez mreznog uslova`() {
        scheduler.ensureWeekly()

        val info = infos(BackupScheduler.WEEKLY_WORK).single()
        assertEquals("backup-weekly", BackupScheduler.WEEKLY_WORK)
        assertEquals(TimeUnit.DAYS.toMillis(7), info.periodicityInfo?.repeatIntervalMillis)
        assertEquals(TimeUnit.DAYS.toMillis(1), info.periodicityInfo?.flexIntervalMillis)
        assertTrue(info.constraints.requiresBatteryNotLow())
        assertTrue(info.constraints.requiresStorageNotLow())
        assertEquals(NetworkType.NOT_REQUIRED, info.constraints.requiredNetworkType)
        assertFalse(info.constraints.requiresCharging())
    }

    @Test
    fun `iskljucivanje automatike zadrzava isti nedeljni posao (KEEP)`() {
        scheduler.ensureWeekly()
        val first = infos(BackupScheduler.WEEKLY_WORK).single().id

        runBlocking { preferences.setBackupAutoEnabled(false) }
        scheduler.ensureWeekly()

        val info = infos(BackupScheduler.WEEKLY_WORK).single()
        assertEquals(first, info.id)
        assertEquals(WorkInfo.State.ENQUEUED, info.state)
    }

    @Test
    fun `otkljucavanje sa dospelim backupom pokrece jednokratan izvoz`() {
        configure(due = true)

        runBlocking { scheduler.onUnlocked() }

        assertEquals(listOf(BackupRun.UNLOCK), ran)
        assertEquals(WorkInfo.State.SUCCEEDED, infos(BackupScheduler.UNLOCK_WORK).single().state)
    }

    @Test
    fun `otkljucavanje pokrece izvoz i kad je poslednji uspeh star sedam dana`() {
        configure(lastSuccessDaysAgo = 7)

        runBlocking { scheduler.onUnlocked() }

        assertEquals(listOf(BackupRun.UNLOCK), ran)
    }

    @Test
    fun `otkljucavanje sa svezim backupom ne pokrece nista, ali obnavlja nedeljni raspored`() {
        configure(lastSuccessDaysAgo = 2)

        runBlocking { scheduler.onUnlocked() }

        assertTrue(ran.isEmpty())
        assertTrue(infos(BackupScheduler.UNLOCK_WORK).isEmpty())
        assertEquals(WorkInfo.State.ENQUEUED, infos(BackupScheduler.WEEKLY_WORK).single().state)
    }

    @Test
    fun `fajl po fajl pri otkljucavanju ne pokrece izvoz`() {
        configure(mode = BackupMode.FILE_BY_FILE, lastSuccessDaysAgo = 30, due = true)

        runBlocking { scheduler.onUnlocked() }

        assertTrue(ran.isEmpty())
    }

    @Test
    fun `otkljucavanje sa iskljucenom automatikom zakazuje nedeljni posao bez izvoza`() {
        configure(due = true)
        runBlocking { preferences.setBackupAutoEnabled(false) }

        runBlocking { scheduler.onUnlocked() }

        assertTrue(ran.isEmpty())
        assertTrue(infos(BackupScheduler.UNLOCK_WORK).isEmpty())
        assertEquals(WorkInfo.State.ENQUEUED, infos(BackupScheduler.WEEKLY_WORK).single().state)
    }

    @Test
    fun `odrzavanje baze na redu pokrece posao i bez dospelog backupa`() {
        configure(lastSuccessDaysAgo = 1, retentionRecent = false)

        runBlocking { scheduler.onUnlocked() }

        assertEquals(listOf(BackupRun.UNLOCK), ran)
    }

    @Test
    fun `cancelAll otkazuje nedeljni i jednokratan posao`() {
        configure(due = true)
        scheduler.ensureWeekly()
        runBlocking { scheduler.onUnlocked() }

        scheduler.cancelAll()

        assertEquals(WorkInfo.State.CANCELLED, infos(BackupScheduler.WEEKLY_WORK).single().state)
    }

    @Test
    fun `posao prosledjuje vrstu iz ulaznih podataka i uvek vraca uspeh`() {
        val recorded = mutableListOf<BackupRun>()
        val factory = BackupWorkerFactory { BackupJobRunner { kind -> recorded += kind } }
        val worker =
            TestListenableWorkerBuilder<BackupWorker>(context)
                .setWorkerFactory(factory)
                .setInputData(BackupScheduler.inputOf(BackupRun.UNLOCK))
                .build()

        val result = runBlocking { worker.doWork() }

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(listOf(BackupRun.UNLOCK), recorded)
    }

    @Test
    fun `posao koji baci gresku se ne ponavlja i ne ruši`() {
        val factory = BackupWorkerFactory { BackupJobRunner { error("neocekivano") } }
        val worker = TestListenableWorkerBuilder<BackupWorker>(context).setWorkerFactory(factory).build()

        val result = runBlocking { worker.doWork() }

        assertEquals(ListenableWorker.Result.success(), result)
        assertNotNull(worker)
    }
}
