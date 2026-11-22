package dev.trening.app.feature.backup

import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer

/**
 * Fabrika zavisnosti feature-a (D105): use case-ovi feature-a se prave ovde iz [session]
 * (baza, repozitorijumi) i [app] (sat, preferences), a ViewModel ih dobija kroz
 * `viewModel { ... }`. Pravi se jednom po otvorenoj sesiji (`backupDestinations`).
 *
 * Vlasnik: T053, T061, T069. Primer: `val nesto by lazy { NestoUseCase(session.repo, app.clock) }`.
 */
class BackupDependencies(
    val app: AppContainer,
    val session: SessionContainer,
) {
    /** Izvoz i promena lozinke žive u `AppContainer`-u (rade i bez ekrana); ovde su za ViewModel-e T069. */
    val exportBackup: ExportBackupUseCase get() = app.exportBackup
    val changeBackupPassword: ChangeBackupPasswordUseCase get() = app.changeBackupPassword

    /** Restore iz backupa (T061); radi u opsegu procesa i preživljava zamenu sesije. */
    val restoreBackup: RestoreBackupUseCase get() = app.restoreBackup
}
