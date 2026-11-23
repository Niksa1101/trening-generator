package dev.trening.app.feature.danas

import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.backup.BackupDocuments
import dev.trening.app.feature.backup.BackupExportRunner
import dev.trening.app.domain.checkin.ReapplyCheckInUseCase

/**
 * Fabrika zavisnosti feature-a (D105): use case-ovi feature-a se prave ovde iz [session]
 * (baza, repozitorijumi) i [app] (sat, preferences), a ViewModel ih dobija kroz
 * `viewModel { ... }`. Pravi se jednom po otvorenoj sesiji (`danasDestinations`).
 *
 * Vlasnik: T060. [loader] prvo primenjuje prelaze koji zavise od datuma, pa čita činjenice (nikad ne generiše plan).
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
        )
    }

    /** Kartica "Sačuvaj nedeljni backup" (režim "fajl po fajl", T069): predlog imena i čuvanje u izabrani dokument. */
    internal val documents: BackupDocuments by lazy { BackupDocuments(app.preferences, app.clock) }

    internal val runner: BackupExportRunner get() = app.backupRunner
}
