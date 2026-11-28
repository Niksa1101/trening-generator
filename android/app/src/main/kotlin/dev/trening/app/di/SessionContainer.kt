package dev.trening.app.di

import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import dev.trening.app.format.PhaseProposalText
import dev.trening.app.format.ReactiveDeloadText
import dev.trening.data.backup.BackupDatabaseReader
import dev.trening.data.db.RecordSet
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.dao.AuditDao
import dev.trening.data.db.dao.BackupDao
import dev.trening.data.db.dao.CycleDao
import dev.trening.data.db.dao.InjuryDao
import dev.trening.data.db.dao.MacrocycleDao
import dev.trening.data.db.dao.PlanDao
import dev.trening.data.db.dao.ProfileDao
import dev.trening.data.db.dao.ProgressDao
import dev.trening.data.db.dao.SessionDao
import dev.trening.data.db.dao.TestDao
import dev.trening.data.db.dao.TodayDao
import dev.trening.data.repo.AbortContinuationRepository
import dev.trening.data.repo.AccessoryRepository
import dev.trening.data.repo.CheckInRepository
import dev.trening.data.repo.CycleContinuationRepository
import dev.trening.data.repo.CycleEvaluationReader
import dev.trening.data.repo.CycleLifecycleRepository
import dev.trening.data.repo.CyclePlanRepository
import dev.trening.data.repo.ElbowRepository
import dev.trening.data.repo.HistoryRepository
import dev.trening.data.repo.LockInitialTestBatteryRepository
import dev.trening.data.repo.MacrocycleTimelineRepository
import dev.trening.data.repo.PlanRepository
import dev.trening.data.repo.PlanRevisionRepository
import dev.trening.data.repo.PostWorkoutRepository
import dev.trening.data.repo.ProgressReader
import dev.trening.data.repo.ReactiveDeloadRepository
import dev.trening.data.repo.ReminderCalendarReader
import dev.trening.data.repo.ReportProblemRepository
import dev.trening.data.repo.RetentionJob
import dev.trening.data.repo.RetentionRunner
import dev.trening.data.repo.RetestRepository
import dev.trening.data.repo.TestObservationRepository
import dev.trening.data.repo.TodayReader
import dev.trening.data.repo.TrainingMaxRevisionRepository
import dev.trening.data.repo.TrainingSettingsRepository
import dev.trening.data.repo.WizardCompletionRepository
import dev.trening.data.repo.WizardDraftRepository
import dev.trening.data.tx.StateReconciler
import dev.trening.data.tx.TransitionRunner
import java.time.Instant

/**
 * Zavisnosti koje postoje samo dok je app otključana (TECH 5.2): otvorena baza, DAO-i,
 * repozitorijumi, use case-ovi. Pravi ga `SessionManager` posle otključavanja, a uništava ga pri
 * zaključavanju ([destroyViewModels] odmah, [closeDatabase] kad nema pozajmica, D159).
 *
 * Isto je i [ViewModelStoreOwner] sesije: `LockGate` ga postavlja kao `LocalViewModelStoreOwner`
 * ispod kapije, pa svi ViewModel-i (i NavController) žive tačno koliko sesija, preživljavaju rotaciju,
 * a zaključavanje ih sve briše pre zatvaranja baze.
 *
 * [database] je `null` samo u UI testovima (`SessionContainer()`); pristup DAO-u tada baca
 * [IllegalStateException]. Deljeni fajl, **samo dodavanje** (README §5): T043 dopunjuje DAO-e,
 * repozitorijume dodaju tiketi oblasti. Feature-i ne čitaju polja odavde direktno u ekranima, nego kroz
 * svoju fabriku zavisnosti (`feature/<x>/<X>Dependencies`).
 */
class SessionContainer(
    private val database: TreningDatabase? = null,
) : ViewModelStoreOwner {
    override val viewModelStore: ViewModelStore = ViewModelStore()

    @Volatile
    private var closed = false

    val isClosed: Boolean get() = closed

    val transitionRunner: TransitionRunner get() = TransitionRunner(requireDatabase())

    // region DAO-i (DB 3); T043 proverava da je lista potpuna
    val profileDao: ProfileDao get() = requireDatabase().profileDao()
    val macrocycleDao: MacrocycleDao get() = requireDatabase().macrocycleDao()
    val cycleDao: CycleDao get() = requireDatabase().cycleDao()
    val testDao: TestDao get() = requireDatabase().testDao()
    val planDao: PlanDao get() = requireDatabase().planDao()
    val sessionDao: SessionDao get() = requireDatabase().sessionDao()
    val injuryDao: InjuryDao get() = requireDatabase().injuryDao()
    val auditDao: AuditDao get() = requireDatabase().auditDao()
    val backupDao: BackupDao get() = requireDatabase().backupDao()
    val todayDao: TodayDao get() = requireDatabase().todayDao()
    val progressDao: ProgressDao get() = requireDatabase().progressDao()
    // endregion

    val recordSet: RecordSet get() = RecordSet(requireDatabase())

    /** Čitanje svih tabela za izvoz u jednoj transakciji (T053, DB 7.2). */
    fun backupReader(): BackupDatabaseReader = BackupDatabaseReader(requireDatabase())

    /** Briše sve ViewModel-e sesije (zaključavanje); idempotentno. */
    fun destroyViewModels() {
        viewModelStore.clear()
    }

    /** Zatvara bazu (briše se i SQLCipher kontekst); idempotentno. Zove ga `SessionManager`, nikad ekran. */
    fun closeDatabase() {
        closed = true
        database?.close()
    }

    val planRepository: PlanRepository get() = PlanRepository(requireDatabase())

    /** Istorija završenih ciklusa, samo čitanje (T065). */
    val historyRepository: HistoryRepository get() = HistoryRepository(requireDatabase())

    val cycleEvaluationReader: CycleEvaluationReader get() = CycleEvaluationReader(requireDatabase())

    val cycleContinuationRepository: CycleContinuationRepository get() = CycleContinuationRepository(requireDatabase())

    val accessoryRepository: AccessoryRepository get() = AccessoryRepository(requireDatabase())

    /** Predlog, potvrda i odbijanje revizije plana (T059); use case-ovi su u `domain/revision/`. */
    val planRevisionRepository: PlanRevisionRepository get() = PlanRevisionRepository(requireDatabase())

    val trainingMaxRevisionRepository: TrainingMaxRevisionRepository
        get() = TrainingMaxRevisionRepository(requireDatabase())

    /** Činjenice za "Danas" iz jedne read transakcije (T060). */
    val todayReader: TodayReader get() = TodayReader(requireDatabase())

    /** Statistika za tab Napredak iz jedne read transakcije (T066). */
    val progressReader: ProgressReader get() = ProgressReader(requireDatabase())

    /** Prelazi stanja koji zavise od datuma, pre čitanja "Danas" (T060). */
    val stateReconciler: StateReconciler get() = StateReconciler(requireDatabase())

    /** Vremenska linija makrociklusa za tab Plan (T067). */
    val macrocycleTimelineRepository: MacrocycleTimelineRepository get() =
        MacrocycleTimelineRepository(
            requireDatabase(),
        )

    /** Prekid ciklusa i odbacivanje okvirnih ciklusa kroz reviziju makrociklusa (T067). */
    val cycleLifecycleRepository: CycleLifecycleRepository get() = CycleLifecycleRepository(requireDatabase())

    val abortContinuationRepository: AbortContinuationRepository get() = AbortContinuationRepository(requireDatabase())

    /** Autosave wizarda (T057); [now] je sat aplikacije (`AppClock.now`). */
    fun wizardDraftRepository(now: () -> Instant): WizardDraftRepository = WizardDraftRepository(requireDatabase(), now)

    val wizardCompletionRepository: WizardCompletionRepository get() = WizardCompletionRepository(requireDatabase())

    /** Nedeljna retencija revizija plana i `VACUUM` uz backup (T069, DB 7.1). */
    val retentionJob: RetentionRunner get() = RetentionJob(requireDatabase())

    /** Upis rezultata test nedelje (T063, DB 3.4). */
    val testObservationRepository: TestObservationRepository get() = TestObservationRepository(requireDatabase())

    val retestRepository: RetestRepository get() = RetestRepository(requireDatabase())

    /** Dnevni check-in i session snapshot (T071, DB 5.2). */
    val checkInRepository: CheckInRepository get() = CheckInRepository(requireDatabase())

    /** Unos posle treninga i trend reaktivnog deloada (T076, PRD F16.1, F16.3). */
    val postWorkoutRepository: PostWorkoutRepository get() {
        val database = requireDatabase()
        val checkIns = CheckInRepository(database)
        val reactive =
            ReactiveDeloadRepository(database, PlanRevisionRepository(database), checkIns, ReactiveDeloadText)
        return PostWorkoutRepository(database, checkIns, reactive)
    }

    /** "Prijavi problem": hard stop, lakat režim i bezbednosna revizija (T079, DB 5.5). */
    val reportProblemRepository: ReportProblemRepository get() = ReportProblemRepository(requireDatabase())

    /** Baseline plan ciklusa iz zaključane baterije (T078, DB 5.4). */
    val cyclePlanRepository: CyclePlanRepository get() = CyclePlanRepository(requireDatabase())

    /** Bol log lakta, ekran Lakat i odluke o L/P fazi (T080). */
    val elbowRepository: ElbowRepository get() {
        val database = requireDatabase()
        return ElbowRepository(database, PlanRevisionRepository(database)) { proposal, today ->
            PhaseProposalText.reason(proposal, today)
        }
    }

    /** Podešavanja treninga sa pregledom posledica i predlogom revizije (T081). */
    val trainingSettingsRepository: TrainingSettingsRepository get() = TrainingSettingsRepository(requireDatabase())

    val lockInitialTestBatteryRepository: LockInitialTestBatteryRepository
        get() = LockInitialTestBatteryRepository(requireDatabase())

    val reminderCalendarReader: ReminderCalendarReader get() = ReminderCalendarReader(requireDatabase())

    private fun requireDatabase(): TreningDatabase {
        check(!closed) { "Sesija je zatvorena (app je zaključana)" }
        return checkNotNull(database) { "SessionContainer bez baze (samo za UI testove)" }
    }
}
