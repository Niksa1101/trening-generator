package dev.trening.app.feature.backup

import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.data.prefs.AppPreferences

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
    /** Trajna dozvola foldera; testovi zamenjuju SAF. */
    val folderAccess: FolderAccess = SafFolderAccess(app.appContext.contentResolver),
) {
    /** Izvoz i promena lozinke žive u `AppContainer`-u (rade i bez ekrana); ovde su za ViewModel-e T069. */
    val exportBackup: ExportBackupUseCase get() = app.exportBackup
    val changeBackupPassword: ChangeBackupPasswordUseCase get() = app.changeBackupPassword

    /** Restore iz backupa (T061); radi u opsegu procesa i preživljava zamenu sesije. */
    val restoreBackup: RestoreBackupUseCase get() = app.restoreBackup

    val preferences: AppPreferences get() = app.preferences

    /** Činjenice o backupu i jedini ulaz za izvoz (T069). */
    val status: BackupStatusReader get() = app.backupStatus
    val runner: BackupExportRunner get() = app.backupRunner

    /** Uključuje i isključuje nedeljni WorkManager posao. */
    val scheduler: BackupScheduler get() = app.backupScheduler

    val documents: BackupDocuments by lazy { BackupDocuments(app.preferences, app.clock) }
}
