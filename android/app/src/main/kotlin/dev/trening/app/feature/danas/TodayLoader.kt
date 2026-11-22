package dev.trening.app.feature.danas

import dev.trening.app.time.AppClock
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.prefs.BackupOutcome
import dev.trening.data.repo.BackupFacts
import dev.trening.data.repo.TodayReader
import dev.trening.data.repo.TodayState
import dev.trening.data.tx.StateReconciler
import dev.trening.engine.today.NextAction
import dev.trening.engine.today.resolveNextAction
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Činjenice o backupu (DataStore) za dati dan; zaseban šav da testovi ne trebaju prave preference. */
internal fun interface BackupFactsSource {
    suspend fun facts(today: LocalDate): BackupFacts
}

/** Backup činjenice iz `AppPreferences` (T053); baneri i dugmad za backup dolaze iz T069. */
internal class PreferenceBackupFacts(
    private val preferences: AppPreferences,
    private val zone: () -> ZoneId,
) : BackupFactsSource {
    override suspend fun facts(today: LocalDate): BackupFacts {
        val success = preferences.lastBackupSuccess.first()
        val attempt = preferences.lastBackupAttempt.first()
        val failed =
            attempt != null && attempt.outcome == BackupOutcome.FAILURE &&
                (success == null || attempt.atEpochMs >= success.atEpochMs)
        return BackupFacts(
            lastSuccess = success?.let { LocalDate.ofInstant(Instant.ofEpochMilli(it.atEpochMs), zone()) },
            lastAttemptFailed = failed,
        )
    }
}

/** Jedna slika "Danas": činjenice, prikaz i odluka (`resolveNextAction`). */
internal data class DanasData(
    val state: TodayState,
    val action: NextAction,
)

/**
 * Učitavanje ekrana "Danas" (TECH 5.6): prvo [StateReconciler] (prelazi po datumu), pa [TodayReader] (jedna read
 * transakcija), pa čista funkcija `resolveNextAction`. Ne generiše plan. Baza se dodiruje tek u [load] (zatvorena
 * sesija baca `IllegalStateException`, koji ViewModel hvata), a ne pri pravljenju.
 */
internal class TodayLoader(
    private val reconciler: () -> StateReconciler,
    private val reader: () -> TodayReader,
    private val clock: AppClock,
    private val backup: BackupFactsSource,
) {
    suspend fun load(): DanasData {
        val now = clock.now()
        val today = LocalDate.ofInstant(now, clock.zone())
        reconciler().reconcile(today, now)
        val state = reader().read(today, backup.facts(today))
        return DanasData(state, resolveNextAction(state.snapshot, today))
    }
}
