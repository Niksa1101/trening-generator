package dev.trening.app.feature.danas

import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.domain.checkin.ReapplyCheckInUseCase
import dev.trening.app.feature.backup.BackupDocuments
import dev.trening.app.feature.backup.BackupExportRunner
import dev.trening.data.repo.PlanRepository

/**
 * Fabrika zavisnosti feature-a (D105): use case-ovi feature-a se prave ovde iz [session]
 * (baza, repozitorijumi) i [app] (sat, preferences), a ViewModel ih dobija kroz
 * `viewModel { ... }`. Pravi se jednom po otvorenoj sesiji (`danasDestinations`).
 *
 * Vlasnik: T060. [loader] primenjuje prelaze po datumu i dovršava prekinutu bezbednosnu reviziju pre čitanja.
 */
class DanasDependencies internal constructor(
    val app: AppContainer,
    val session: SessionContainer,
    private val backupOverride: BackupFactsSource?,
) {
    constructor(app: AppContainer, session: SessionContainer) : this(app, session, null)

    internal val loader: TodayLoader by lazy {
        TodayLoader(
            reconciler = { session.stateReconciler },
            reader = { session.todayReader },
            clock = app.clock,
            backup = backupOverride ?: PreferenceBackupFacts(app.backupStatus, app.clock),
            onOnboarded = { now -> app.preferences.markBackupTrackingStart(now.toEpochMilli()) },
            reapplyCheckIn = { ReapplyCheckInUseCase(session, app.clock)() },
            resumeSafetyRevision = { now, today -> session.reportProblemRepository.replanPending(now, today) },
            loadReminders = { app.reminderCoordinator.dueInApp(app.reminderCoordinator.refresh(session)) },
            proposeAccessories = { today, now -> session.accessoryRepository.proposeProgress(today, now) },
        )
    }

    /** Kartica "Sačuvaj nedeljni backup" (režim "fajl po fajl", T069): predlog imena i čuvanje u izabrani dokument. */
    internal val documents: BackupDocuments by lazy { BackupDocuments(app.preferences, app.clock) }

    internal val runner: BackupExportRunner get() = app.backupRunner

    /** Nedeljna traka i vežbe današnjeg dana (D236), samo čitanje. */
    internal val planRepository: PlanRepository by lazy { session.planRepository }
}
