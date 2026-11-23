package dev.trening.app.feature.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import dev.trening.app.di.SessionContainer
import dev.trening.app.lock.LockState
import dev.trening.app.time.FakeAppClock
import dev.trening.data.prefs.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Pri svakom prelasku u "otključano" (TECH 7.4) proverava se da li je backup dospeo. */
@RunWith(RobolectricTestRunner::class)
class BackupUnlockHookTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val ran = mutableListOf<BackupRun>()
    private val scope = CoroutineScope(Job() + Dispatchers.Unconfined)
    private val state = MutableStateFlow<LockState>(LockState.Locked())
    private lateinit var preferences: AppPreferences
    private lateinit var job: Job

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration
                .Builder()
                .setExecutor(SynchronousExecutor())
                .setWorkerFactory(BackupWorkerFactory { BackupJobRunner { kind -> ran += kind } })
                .build(),
        )
        val workManager = WorkManager.getInstance(context)
        preferences = AppPreferences(InMemoryPreferencesStore())
        val scheduler =
            BackupScheduler(
                workManager = { workManager },
                status = BackupStatusReader(preferences) { true },
                maintenance =
                    BackupMaintenance(FakeSessionAccess(null), preferences, { false }, Dispatchers.Unconfined),
                clock = FakeAppClock(),
                io = Dispatchers.Unconfined,
            )
        runBlocking {
            preferences.setBackupFolderUri("content://tree/x")
            preferences.setBackupDue(true)
            preferences.setRetentionLastRunAt(FakeAppClock().now().toEpochMilli())
        }
        job = BackupUnlockHook.install(state, scope, scheduler)
    }

    @After
    fun tearDown() {
        job.cancel()
        scope.coroutineContext[Job]?.cancel()
    }

    @Test
    fun `zakljucano stanje ne pokrece izvoz, otkljucavanje pokrece`() {
        assertTrue(ran.isEmpty())

        state.value = LockState.Unlocked(SessionContainer())

        assertEquals(listOf(BackupRun.UNLOCK), ran)
    }

    @Test
    fun `svako novo otkljucavanje ponovo proverava dospeli backup`() {
        state.value = LockState.Unlocked(SessionContainer())
        state.value = LockState.Locked()
        state.value = LockState.Unlocked(SessionContainer())

        assertEquals(listOf(BackupRun.UNLOCK, BackupRun.UNLOCK), ran)
    }
}
