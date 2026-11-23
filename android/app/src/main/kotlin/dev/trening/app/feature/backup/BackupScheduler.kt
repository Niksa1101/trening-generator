package dev.trening.app.feature.backup

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.trening.app.log.Logx
import dev.trening.app.time.AppClock
import dev.trening.data.prefs.BackupMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Raspored nedeljnog backupa (TECH 7.4–7.5): jedinstven `PeriodicWorkRequest` od 7 dana (fleks 1 dan) sa uslovima
 * "baterija nije slaba" i "ima mesta", bez mrežnog uslova, i jednokratan izvoz pri otključavanju.
 *
 * `KEEP` znači da ponovno uključivanje ne pomera prozor; isključivanje otkazuje jedinstveni posao.
 */
class BackupScheduler(
    private val workManager: () -> WorkManager,
    private val status: BackupStatusReader,
    private val maintenance: BackupMaintenance,
    private val clock: AppClock,
    private val io: CoroutineDispatcher,
) {
    /** Uključuje ili isključuje nedeljni posao (prekidač u Podešavanjima). */
    fun setAutomaticEnabled(enabled: Boolean) {
        val manager = workManager()
        if (!enabled) {
            manager.cancelUniqueWork(WEEKLY_WORK)
            return
        }
        val request =
            PeriodicWorkRequestBuilder<BackupWorker>(PERIOD_DAYS, TimeUnit.DAYS, FLEX_DAYS, TimeUnit.DAYS)
                .setConstraints(
                    Constraints
                        .Builder()
                        .setRequiresBatteryNotLow(true)
                        .setRequiresStorageNotLow(true)
                        .build(),
                ).setBackoffCriteria(BackoffPolicy.LINEAR, BACKOFF_MINUTES, TimeUnit.MINUTES)
                .setInputData(inputOf(BackupRun.WEEKLY))
                .build()
        manager.enqueueUniquePeriodicWork(WEEKLY_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /**
     * Zove se pri **svakom** otključavanju: obnavlja nedeljni raspored, pa pokreće jednokratan izvoz (`expedited`, uz
     * rezervu na običan posao) kad je backup dospeo (`backupDue` ili poslednji uspeh star najmanje 7 dana) ili je
     * održavanje baze na redu. Korisnik ništa ne radi. Režim "fajl po fajl" ne piše sam: njega pokreće kartica.
     */
    suspend fun onUnlocked() {
        val snapshot = withContext(io) { status.read() }
        val now = clock.now()
        try {
            setAutomaticEnabled(snapshot.autoEnabled)
            val export = snapshot.mode == BackupMode.FOLDER && BackupPolicy.exportDue(snapshot, now)
            if (export || maintenance.due(now)) enqueueUnlockRun()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalStateException) {
            // WorkManager nije inicijalizovan (npr. test okruženje); raspored se obnavlja pri sledećem otključavanju.
            Logx.w(TAG, "work_manager_unavailable", e)
        }
    }

    private fun enqueueUnlockRun() {
        val request =
            OneTimeWorkRequestBuilder<BackupWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setInputData(inputOf(BackupRun.UNLOCK))
                .build()
        workManager().enqueueUniqueWork(UNLOCK_WORK, ExistingWorkPolicy.KEEP, request)
    }

    /** Briše sve zakazano (brisanje svih podataka, TECH 6.7). */
    fun cancelAll() {
        val manager = workManager()
        manager.cancelUniqueWork(WEEKLY_WORK)
        manager.cancelUniqueWork(UNLOCK_WORK)
    }

    companion object {
        const val WEEKLY_WORK = "backup-weekly"
        const val UNLOCK_WORK = "backup-unlock"
        const val KEY_RUN = "run"
        private const val PERIOD_DAYS = 7L
        private const val FLEX_DAYS = 1L
        private const val BACKOFF_MINUTES = 30L
        private const val TAG = "BackupScheduler"

        fun inputOf(run: BackupRun): Data = workDataOf(KEY_RUN to run.code)
    }
}

/**
 * Posao backupa: ništa ne radi sam, sve je u [BackupJobs]. Uvek vraća uspeh (TECH 7.4: zatvorena sesija je
 * `backupDue`, ne greška), a neočekivana greška se samo beleži kodom i ne ponavlja se do sledećeg prozora.
 */
class BackupWorker(
    context: Context,
    params: WorkerParameters,
    private val jobs: BackupJobRunner,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val run = BackupRun.fromCode(inputData.getString(BackupScheduler.KEY_RUN))
        try {
            jobs.run(run)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logx.w("BackupWorker", "job_failed", e)
        }
        return Result.success()
    }
}

/**
 * `WorkerFactory` koja pravi [BackupWorker] sa pristupom sesiji (TECH 5.2): [jobs] se razrešava tek pri pokretanju
 * posla, kad je `AppContainer` već tu. Nepoznate klase prepušta podrazumevanoj fabrici.
 */
class BackupWorkerFactory(
    private val jobs: () -> BackupJobRunner,
) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? =
        if (workerClassName == BackupWorker::class.java.name) {
            BackupWorker(appContext, workerParameters, jobs())
        } else {
            null
        }
}
