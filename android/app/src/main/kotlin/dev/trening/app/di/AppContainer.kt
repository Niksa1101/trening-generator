package dev.trening.app.di

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.work.WorkManager
import dev.trening.app.BuildConfig
import dev.trening.app.feature.backup.BackupStorage
import dev.trening.app.feature.backup.ChangeBackupPasswordUseCase
import dev.trening.app.feature.backup.ExportBackupUseCase
import dev.trening.app.feature.backup.KeyManagerDbKeyProvider
import dev.trening.app.feature.backup.KeyManagerRestoreKeys
import dev.trening.app.feature.backup.ManagerBackupSessionAccess
import dev.trening.app.feature.backup.ManagerRestoreSessionGate
import dev.trening.app.feature.backup.RestoreBackupUseCase
import dev.trening.app.feature.backup.SafBackupStorage
import dev.trening.app.feature.kljuc.AppDataEraser
import dev.trening.app.feature.kljuc.DataEraser
import dev.trening.app.feature.kljuc.KljucNevaziUseCase
import dev.trening.app.feature.kljuc.ManagerKljucNevaziSessions
import dev.trening.app.feature.podesavanja.DeleteAllDataUseCase
import dev.trening.app.lock.ElapsedTime
import dev.trening.app.lock.KeyguardScreenLockCheck
import dev.trening.app.lock.KeystoreSessionOpener
import dev.trening.app.lock.SessionManager
import dev.trening.app.lock.TrainingLockDeferral
import dev.trening.app.notification.NotificationChannels
import dev.trening.app.time.AppClock
import dev.trening.app.time.SystemAppClock
import dev.trening.app.timer.logic.Moment
import dev.trening.app.timer.service.TimerController
import dev.trening.app.timer.service.TimerService
import dev.trening.app.timer.service.TimerSound
import dev.trening.app.timer.service.TimerVibration
import dev.trening.app.timer.sound.AlarmTimerSound
import dev.trening.app.timer.sound.PreferenceSignalSettings
import dev.trening.app.timer.sound.SignalSettings
import dev.trening.app.timer.sound.WaveformTimerVibration
import dev.trening.data.db.TreningDatabase
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.restore.RestoreFiles
import dev.trening.data.restore.RestoreStaging
import dev.trening.data.restore.RestoreSwap
import dev.trening.data.restore.SqlCipherRestoreDatabases
import dev.trening.data.security.BackupPasswordStore
import dev.trening.data.security.DatabaseOpener
import dev.trening.data.security.DbKeyEscrowStore
import dev.trening.data.security.KeyManager
import dev.trening.data.security.KeystoreSecretWrapper
import dev.trening.data.security.LocalDataWipe
import dev.trening.data.security.MigrationCopies
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.util.UUID

/**
 * Ručni DI za ceo proces (TECH 5.2, D84). Živi u [dev.trening.app.TreningApp] koliko i proces;
 * ne sadrži ništa što zavisi od otključane baze (to je [SessionContainer]).
 *
 * Deljeni fajl, **samo dodavanje** (README §5): svaki tiket dodaje svoje polje u svoj slot ispod,
 * bez menjanja ostalih. Pri konfliktu se zadržavaju obe strane.
 */
class AppContainer(
    context: Context,
    /** Sat i zona; testovi prosleđuju lažni sat. */
    val clock: AppClock = SystemAppClock(),
    preferencesFactory: (Context) -> AppPreferences = AppPreferences::from,
    /** Testovi prosleđuju `SessionManager` sa lažnim opener-om (Keystore ne postoji u JVM testovima). */
    sessionManagerFactory: ((AppContainer) -> SessionManager)? = null,
    /** Testovi prosleđuju lažne signale; bez njih rade pravi SoundPool i vibrator (T055). */
    timerSound: TimerSound? = null,
    timerVibration: TimerVibration? = null,
    /** Testovi prosleđuju kontroler sa lažnim satom i servisom (T062). */
    controllerOverride: TimerController? = null,
) {
    val appContext: Context = context.applicationContext

    /** Preferences DataStore (T006); otvara se tek pri prvom pristupu. */
    val preferences: AppPreferences by lazy { preferencesFactory(appContext) }

    /** Kanali notifikacija (TECH 8.5); `TreningApp` ih pravi pri startu. */
    val notificationChannels: NotificationChannels = NotificationChannels(appContext)

    /** Ključ baze (T019): `noBackupFilesDir/keys/db_key.bin` + Keystore KEK. */
    val keyManager: KeyManager by lazy { KeyManager.production(appContext) }

    /** Fajlovi restore-a: živa baza, `db_key.bin` i privremeni fajlovi pored njih (T061, D127). */
    val restoreFiles: RestoreFiles by lazy {
        RestoreFiles(appContext.getDatabasePath(TreningDatabase.FILE_NAME), keyManager.keyFile)
    }

    /** Zamena baze i ključa otporna na pad; `KeystoreSessionOpener` sređuje prekinut restore pri startu (T061). */
    val restoreSwap: RestoreSwap by lazy { RestoreSwap(restoreFiles) }

    private val sessionOpener: KeystoreSessionOpener by lazy {
        KeystoreSessionOpener(keyManager, DatabaseOpener(appContext), Dispatchers.IO, restoreSwap = restoreSwap)
    }

    /** Otvara i zatvara sesiju, auto-lock (T034, TECH 6.2); `AutoLockObserver` ga hrani događajima procesa. */
    val sessionManager: SessionManager by lazy {
        val manager =
            sessionManagerFactory?.invoke(this) ?: SessionManager(
                opener = sessionOpener,
                screenLock = KeyguardScreenLockCheck(appContext),
                lockTimeouts = preferences.lockTimeout,
                elapsedTime = ElapsedTime.System,
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            )
        // Dok tajmer servis aktivnog treninga radi, auto-lock čeka kraj sesije, najviše 3 h (TECH 6.2, T062).
        val deferralScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        TrainingLockDeferral.install(manager, timerController.sessionRunning, deferralScope)
        manager
    }

    /** Podešavanja zvuka i vibracije za signale tajmera (T055); prate DataStore. */
    val signalSettings: SignalSettings by lazy {
        PreferenceSignalSettings(preferences, CoroutineScope(SupervisorJob() + Dispatchers.Default))
    }

    /** Zvuk signala tajmera; servis ga zove na 3-2-1, početku intervala i kraju (T044, T055). */
    val timerSound: TimerSound by lazy { timerSound ?: AlarmTimerSound.create(appContext, signalSettings) }

    /** Vibracija signala tajmera (T055). */
    val timerVibration: TimerVibration by lazy {
        timerVibration ?: WaveformTimerVibration.create(appContext, signalSettings)
    }

    /** Tajmer radi i kad je baza zaključana. Pokretanje treninga dolazi iz prvog plana (T062). */
    val timerController: TimerController by lazy {
        controllerOverride ?: TimerController(
            preferences,
            { Moment(SystemClock.elapsedRealtime(), clock.now().toEpochMilli()) },
        ) {
            val intent = Intent(appContext, TimerService::class.java).setAction(TimerService.ACTION_START_SESSION)
            ContextCompat.startForegroundService(appContext, intent)
        }
    }

    /** Backup lozinka umotana Keystore ključem (T053): `noBackupFilesDir/keys/backup_pw.bin`. */
    val backupPasswordStore: BackupPasswordStore by lazy { BackupPasswordStore.production(appContext) }

    /** `db_key_escrow.bin` pored `db_key.bin` (T053). */
    val dbKeyEscrowStore: DbKeyEscrowStore by lazy {
        DbKeyEscrowStore.forDbKeyFile(KeyManager.keyFile(appContext))
    }

    /** SAF odredište backupa (T053). */
    val backupStorage: BackupStorage by lazy { SafBackupStorage(appContext.contentResolver) }

    /**
     * Izvoz backupa (T053, TECH 7). Sam pozajmljuje sesiju, pa ga mogu pozvati i ekran i WorkManager (T069)
     * bez ikakvog ekrana.
     */
    val exportBackup: ExportBackupUseCase by lazy {
        ExportBackupUseCase(
            sessions = ManagerBackupSessionAccess(sessionManager),
            readPassword = backupPasswordStore::read,
            storage = backupStorage,
            preferences = preferences,
            clock = clock,
            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            io = Dispatchers.IO,
            deleteMigrationCopies = {
                MigrationCopies.deleteAll(appContext.getDatabasePath(TreningDatabase.FILE_NAME))
            },
        )
    }

    /** Postavljanje i promena backup lozinke sa escrow-om (T053). */
    val changeBackupPassword: ChangeBackupPasswordUseCase by lazy {
        ChangeBackupPasswordUseCase(
            dbKeys = KeyManagerDbKeyProvider(keyManager, Dispatchers.IO),
            passwordStore = backupPasswordStore,
            escrowStore = dbKeyEscrowStore,
            clock = clock,
            io = Dispatchers.IO,
        )
    }

    /**
     * Restore iz backupa (T061, TECH 7.6). Radi u opsegu procesa, jer zatvaranje sesije briše ViewModel-e ekrana
     * koji ga je pokrenuo.
     */
    val restoreBackup: RestoreBackupUseCase by lazy {
        RestoreBackupUseCase(
            storage = backupStorage,
            stager =
                RestoreStaging(
                    databases = SqlCipherRestoreDatabases(appContext, restoreFiles),
                    schemas = { path -> appContext.assets.open(path) },
                    newInstallationId = { UUID.randomUUID().toString() },
                ),
            swap = restoreSwap,
            keys = KeyManagerRestoreKeys(keyManager, restoreSwap),
            sessions = ManagerRestoreSessionGate(sessionManager),
            openSession = sessionOpener::openWithKey,
            preferences = preferences,
            pendingPasswordStore = BackupPasswordStore(restoreFiles.pendingPassword, KeystoreSecretWrapper()),
            pendingEscrowStore = DbKeyEscrowStore(restoreFiles.pendingEscrow),
            endTimer = timerController::endSession,
            newDbKey = keyManager::generateDbKey,
            clock = clock,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            io = Dispatchers.IO,
        )
    }

    /**
     * Brisanje svih lokalnih podataka (T070, DB 7.3): "Obriši sve podatke" i `KljucNevazi` "Počni od nule".
     * Prvo prekida poslove u pozadini (tajmer, notifikacije, WorkManager). T069 i T084 dodaju ovde svoje korake
     * (alarmi podsetnika, zakazan backup), ako ih `cancelAllWork` i `cancelAll` ne pokrivaju.
     */
    val dataEraser: DataEraser by lazy {
        AppDataEraser(
            cancelSteps =
                listOf(
                    { timerController.endSession() },
                    { WorkManager.getInstance(appContext).cancelAllWork() },
                    { appContext.getSystemService(NotificationManager::class.java)?.cancelAll() },
                ),
            wipe =
                LocalDataWipe(
                    database = appContext.getDatabasePath(TreningDatabase.FILE_NAME),
                    keysDir = KeyManager.keysDir(appContext),
                    deleteKeystoreKeys = {
                        keyManager.deleteKek()
                        KeystoreSecretWrapper().delete()
                    },
                ),
            clearPreferences = { preferences.clearAll() },
            releaseUriPermissions = {
                val resolver = appContext.contentResolver
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                resolver.persistedUriPermissions.forEach { resolver.releasePersistableUriPermission(it.uri, flags) }
            },
            io = Dispatchers.IO,
        )
    }

    /** Ekran `KljucNevazi` bez sesije (T070, TECH 6.4). */
    val kljucNevazi: KljucNevaziUseCase by lazy {
        KljucNevaziUseCase(
            escrow = dbKeyEscrowStore,
            databaseExists = { appContext.getDatabasePath(TreningDatabase.FILE_NAME).isFile },
            sessions = ManagerKljucNevaziSessions(sessionManager),
            eraser = dataEraser,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            io = Dispatchers.IO,
        )
    }

    /** Podešavanja, "Obriši sve podatke" (T070, TECH 6.7). */
    val deleteAllData: DeleteAllDataUseCase by lazy {
        DeleteAllDataUseCase(
            dbKeys = KeyManagerDbKeyProvider(keyManager, Dispatchers.IO),
            sessions = ManagerRestoreSessionGate(sessionManager),
            eraser = dataEraser,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        )
    }

    // region Slotovi za kasnije tikete (D105). Tip pripada tiketu u zagradi; ovde se dodaje jedno polje.
    // T084: `val alarmScheduler: AlarmScheduler` (podsetnici)
    // endregion
}
