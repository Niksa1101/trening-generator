package dev.trening.app.feature.podesavanja

import dev.trening.app.BuildConfig
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.backup.BackupDestination
import dev.trening.app.feature.backup.BackupResult
import dev.trening.app.feature.podesavanja.export.ExportJsonUseCase
import dev.trening.app.feature.podesavanja.export.JsonExportFileName
import dev.trening.app.feature.podesavanja.export.JsonExportSnapshot
import dev.trening.app.feature.podesavanja.export.SafJsonExportDestination
import dev.trening.app.feature.podesavanja.trening.TrainingSettingsActions
import dev.trening.app.feature.podesavanja.trening.TrainingSettingsUseCase
import dev.trening.data.backup.BackupFileName
import dev.trening.data.prefs.AppPreferences
import dev.trening.engine.ENGINE_VERSION

/**
 * Fabrika zavisnosti feature-a (D105): use case-ovi feature-a se prave ovde iz [session]
 * (baza, repozitorijumi) i [app] (sat, preferences), a ViewModel ih dobija kroz
 * `viewModel { ... }`. Pravi se jednom po otvorenoj sesiji (`podesavanjaDestinations`).
 *
 * Vlasnik: T056 (hub, bezbednost, zvuk, podaci, o aplikaciji); T081, T084, T085 dodaju svoje use case-ove.
 * [lockNow] i [exportJson] imaju podrazumevane vrednosti iz [app]; testovi ih zamenjuju.
 */
class PodesavanjaDependencies(
    val app: AppContainer,
    val session: SessionContainer,
    /** Ručno "Zaključaj" (T034): ekran se zaključava odmah. */
    val lockNow: () -> Unit = { app.sessionManager.lock() },
    /** Nešifrovan JSON izvoz svih tabela (PRD F10); sam pozajmljuje sesiju. */
    val exportJson: ExportJsonUseCase = defaultExportJson(app),
    /** Podešavanja treninga (T081); `null` = pravi use case nad bazom sesije (pravi se tek kad zatreba). */
    trainingSettingsActions: TrainingSettingsActions? = null,
) {
    /** Čitanje, pregled posledica i potvrda podešavanja treninga (T081). */
    internal val trainingSettings: TrainingSettingsActions by lazy {
        trainingSettingsActions ?: TrainingSettingsUseCase(session, app.clock)
    }

    val preferences: AppPreferences get() = app.preferences

    /** `"<versionName> (<versionCode>)"`, isto kao `app_version` u backup-u (D99). */
    val appVersion: String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    val engineVersion: String = ENGINE_VERSION

    /** Predlog imena fajla za sistemski picker. */
    fun suggestedExportName(): String = JsonExportFileName.generate(app.clock.now(), app.clock.zone())

    /** "Obriši sve podatke" (T070, TECH 6.7). */
    val deleteAllData: DeleteAllDataUseCase get() = app.deleteAllData

    /** Šifrovani backup u dokument koji je korisnik izabrao, pre brisanja (T070). */
    suspend fun exportBackupTo(uri: String): BackupResult = app.exportBackup.export(BackupDestination.Document(uri))

    fun suggestedBackupName(): String = BackupFileName.generate(app.clock.now(), app.clock.zone(), emptySet())

    private companion object {
        fun defaultExportJson(app: AppContainer): ExportJsonUseCase =
            ExportJsonUseCase(
                source = {
                    app.sessionManager.withSession { session ->
                        val snapshot = session.backupReader().read()
                        JsonExportSnapshot(snapshot.installationId, app.preferences.backedUpSnapshot(), snapshot.tables)
                    }
                },
                destination = SafJsonExportDestination(app.appContext.contentResolver),
                clock = app.clock,
                appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                engineVersion = ENGINE_VERSION,
            )
    }
}
