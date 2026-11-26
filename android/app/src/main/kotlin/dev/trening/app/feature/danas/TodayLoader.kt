package dev.trening.app.feature.danas

import dev.trening.app.feature.backup.BackupPolicy
import dev.trening.app.feature.backup.BackupStatusReader
import dev.trening.app.time.AppClock
import dev.trening.data.prefs.ReminderKind
import dev.trening.data.repo.BackupFacts
import dev.trening.data.repo.TodayReader
import dev.trening.data.repo.TodayState
import dev.trening.data.tx.StateReconciler
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.today.NextAction
import dev.trening.engine.today.TodaySnapshot
import dev.trening.engine.today.resolveNextAction
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate

/** Činjenice o backupu (DataStore) za dati dan; zaseban šav da testovi ne trebaju prave preference. */
internal fun interface BackupFactsSource {
    suspend fun facts(today: LocalDate): BackupFacts
}

/**
 * Backup činjenice iz DataStore-a (T053, T069): datum poslednjeg uspeha, razlog neuspeha i da li kartica "fajl po
 * fajl" treba da se prikaže. Pravila su u [BackupPolicy], pa se isto računa u pozadini i na ekranu.
 */
internal class PreferenceBackupFacts(
    private val status: BackupStatusReader,
    private val clock: AppClock,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : BackupFactsSource {
    override suspend fun facts(today: LocalDate): BackupFacts {
        // Fajl lozinke se proverava van glavne niti.
        val snapshot = withContext(io) { status.read() }
        val failure = BackupPolicy.failureReason(snapshot)
        val now = clock.now()
        return BackupFacts(
            lastSuccess =
                snapshot.lastSuccessAtMs?.let { LocalDate.ofInstant(Instant.ofEpochMilli(it), clock.zone()) },
            lastAttemptFailed = failure != null,
            failureReason = failure?.reason,
            fileDue = BackupPolicy.fileDue(snapshot, now),
            setupReminder = BackupPolicy.setupReminder(snapshot, now),
        )
    }
}

/** Jedna slika "Danas": činjenice, prikaz i odluka (`resolveNextAction`). */
internal data class DanasData(
    val state: TodayState,
    val action: NextAction,
    /** Činjenice o backupu iz iste učitane slike: razlog za baner i kartica "fajl po fajl" (T069). */
    val backup: BackupFacts = BackupFacts(),
    val reminders: Set<ReminderKind> = emptySet(),
)

/**
 * Učitavanje ekrana "Danas" (TECH 5.6): prvo [StateReconciler] (prelazi po datumu), pa [TodayReader] (jedna read
 * transakcija), pa čista funkcija `resolveNextAction`. Baza se dodiruje tek u [load] (zatvorena
 * sesija baca `IllegalStateException`, koji ViewModel hvata), a ne pri pravljenju.
 */
internal class TodayLoader(
    private val reconciler: () -> StateReconciler,
    private val reader: () -> TodayReader,
    private val clock: AppClock,
    private val backup: BackupFactsSource,
    /** Zove se kad je onboarding gotov (prvi put upisuje početak praćenja backupa, T069). */
    private val onOnboarded: suspend (Instant) -> Unit = {},
    /** Ponovo računa sačuvanu proveru spremnosti kad je revizija plana uklonila snapshot (T071). */
    private val reapplyCheckIn: suspend () -> Unit = {},
    private val resumeSafetyRevision: suspend (Instant, LocalDate) -> Unit = { _, _ -> },
    private val loadReminders: suspend () -> Set<ReminderKind> = { emptySet() },
    private val proposeAccessories: suspend (LocalDate, Instant) -> Unit = { _, _ -> },
) {
    suspend fun load(): DanasData {
        val now = clock.now()
        val today = LocalDate.ofInstant(now, clock.zone())
        reconciler().reconcile(today, now)
        resumeSafetyRevision(now, today)
        proposeAccessories(today, now)
        reapplyCheckIn()
        val facts = backup.facts(today)
        val state = reader().read(today, facts)
        if (state.snapshot.isOnboarded()) onOnboarded(now)
        return DanasData(state, resolveNextAction(state.snapshot, today), facts, loadReminders())
    }

    /** Wizard je završen i makrociklus je aktivan (ili na pregledu): od tada upozorenje o backupu ima smisla. */
    private fun TodaySnapshot.isOnboarded(): Boolean =
        wizardStep == null &&
            (macrocycleStatus == MacrocycleStatus.ACTIVE || macrocycleStatus == MacrocycleStatus.REVIEW)
}
