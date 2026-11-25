package dev.trening.app.feature.backup

import dev.trening.app.notification.BackupAlerts
import dev.trening.app.time.AppClock
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.prefs.BackupMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.time.Duration

/** Zašto posao radi: nedeljni prozor WorkManager-a ili otključavanje (TECH 7.4). */
enum class BackupRun(
    val code: String,
) {
    WEEKLY("weekly"),
    UNLOCK("unlock"),
    ;

    companion object {
        fun fromCode(code: String?): BackupRun = entries.firstOrNull { it.code == code } ?: WEEKLY
    }
}

/** Ono što poziva WorkManager posao ([BackupWorker]); odvojeno da se posao proveri i bez celog backup sklopa. */
fun interface BackupJobRunner {
    suspend fun run(kind: BackupRun)
}

/**
 * Šta radi posao u pozadini (TECH 7.4–7.5), odvojeno od WorkManager-a da se proverava običnim testom:
 * 1. održavanje baze ([BackupMaintenance]) kad je sesija otvorena;
 * 2. izvoz: folder režim izvozi kroz [BackupExportRunner] (zatvorena sesija znači `backupDue`, baza se ne otvara);
 *    režim "fajl po fajl" ne može sam da piše, pa samo postavlja `backupDue` (kartica na "Danas");
 * 3. nedeljni prolaz javlja obaveštenja: kartica za "fajl po fajl" i upozorenje posle 14 dana bez backupa.
 *
 * Nikad ne baca zbog nepodešenog backupa; neuspeh izvoza je status, ne greška posla.
 */
class BackupJobs(
    private val status: BackupStatusReader,
    private val runner: BackupExportRunner,
    private val maintenance: BackupMaintenance,
    private val alerts: BackupAlerts,
    private val preferences: AppPreferences,
    private val clock: AppClock,
    private val io: CoroutineDispatcher,
) : BackupJobRunner {
    override suspend fun run(kind: BackupRun) {
        maintenance.runIfDue(clock.now())
        val before = read()
        if (before.autoEnabled && BackupPolicy.configured(before)) {
            when (before.mode) {
                BackupMode.FOLDER -> if (shouldExport(kind, before)) runner.run(null, BackupTrigger.SCHEDULED)
                BackupMode.FILE_BY_FILE ->
                    if (BackupPolicy.intervalElapsed(before, clock.now(), minimum(kind))) {
                        preferences.setBackupDue(true)
                    }
            }
        }
        if (kind == BackupRun.WEEKLY) notifyStale()
    }

    private fun shouldExport(
        kind: BackupRun,
        snapshot: BackupSnapshot,
    ): Boolean =
        when (kind) {
            BackupRun.WEEKLY -> snapshot.due || BackupPolicy.intervalElapsed(snapshot, clock.now(), WEEKLY_MINIMUM)
            BackupRun.UNLOCK -> BackupPolicy.exportDue(snapshot, clock.now())
        }

    private fun minimum(kind: BackupRun): Duration =
        when (kind) {
            BackupRun.WEEKLY -> WEEKLY_MINIMUM
            BackupRun.UNLOCK -> BackupPolicy.INTERVAL
        }

    private suspend fun notifyStale() {
        val snapshot = read()
        if (!snapshot.remindersEnabled) return
        val now = clock.now()
        if (BackupPolicy.fileDue(snapshot, now)) alerts.fileDue()
        when {
            BackupPolicy.overdue(snapshot, now) -> alerts.overdue(neverMade = snapshot.lastSuccessAtMs == null)
            BackupPolicy.setupReminder(snapshot, now) -> alerts.setupNeeded()
        }
    }

    private suspend fun read(): BackupSnapshot = withContext(io) { status.read() }

    private companion object {
        /** Nedeljni prozor može da stigne nešto pre sedmog dana; šest dana ne preskače nedelju. */
        val WEEKLY_MINIMUM: Duration = Duration.ofDays(6)
    }
}
