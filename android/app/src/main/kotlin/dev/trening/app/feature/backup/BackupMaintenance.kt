package dev.trening.app.feature.backup

import dev.trening.app.di.SessionContainer
import dev.trening.app.log.Logx
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.repo.RetentionRunner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant

/**
 * Nedeljno održavanje baze uz backup (DB 7.1, TECH 7.5): retencija revizija plana i `VACUUM` kad je uređaj na punjaču.
 * Radi samo u otvorenoj sesiji ([BackupSessionAccess]); zatvorena sesija znači "sledeći put" (posao pri otključavanju
 * proverava [due]). `VACUUM` ide tek posle brisanja i samo na punjaču, pa je zastavica `vacuum_pending` u DataStore-u.
 */
class BackupMaintenance(
    private val sessions: BackupSessionAccess,
    private val preferences: AppPreferences,
    private val isCharging: () -> Boolean,
    private val io: CoroutineDispatcher,
    private val retentionOf: (SessionContainer) -> RetentionRunner = { it.retentionJob },
) {
    /** Retencija je na redu (poslednji prolaz stariji od [MIN_INTERVAL]) ili `VACUUM` čeka. */
    suspend fun due(now: Instant): Boolean = pruneDue(now) || preferences.vacuumPending.first()

    /** `true` kad je posao radio u otvorenoj sesiji; `false` kad nije ništa trebalo ili je sesija zaključana. */
    suspend fun runIfDue(now: Instant): Boolean {
        val prune = pruneDue(now)
        val vacuum = preferences.vacuumPending.first() && isCharging()
        if (!prune && !vacuum) return false
        return try {
            sessions.withSession { session -> work(retentionOf(session), now, prune) } != null
        } catch (e: CancellationException) {
            if (currentCoroutineContext().isActive) false else throw e
        } catch (e: Exception) {
            // Greška ne sme da obori backup; razlog je samo kod, bez sadržaja baze.
            Logx.w(TAG, "maintenance_failed", e)
            false
        }
    }

    private suspend fun work(
        job: RetentionRunner,
        now: Instant,
        prune: Boolean,
    ) {
        if (prune) {
            val result = job.pruneRevisions(now)
            preferences.setRetentionLastRunAt(now.toEpochMilli())
            if (result.daysDeleted > 0) preferences.setVacuumPending(true)
        }
        if (preferences.vacuumPending.first() && isCharging() && withContext(io) { job.vacuum() }) {
            preferences.setVacuumPending(false)
        }
    }

    private suspend fun pruneDue(now: Instant): Boolean {
        val last = preferences.retentionLastRunAt.first() ?: return true
        return Duration.between(Instant.ofEpochMilli(last), now) >= MIN_INTERVAL
    }

    companion object {
        /** Retencija je nedeljna; šest dana ostavlja prostor za kašnjenje WorkManager prozora. */
        val MIN_INTERVAL: Duration = Duration.ofDays(6)
        private const val TAG = "Retention"
    }
}
