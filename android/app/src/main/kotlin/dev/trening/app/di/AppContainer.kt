package dev.trening.app.di

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.ContextCompat
import dev.trening.app.lock.ElapsedTime
import dev.trening.app.lock.KeyguardScreenLockCheck
import dev.trening.app.lock.KeystoreSessionOpener
import dev.trening.app.lock.SessionManager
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
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.security.DatabaseOpener
import dev.trening.data.security.KeyManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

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
) {
    val appContext: Context = context.applicationContext

    /** Preferences DataStore (T006); otvara se tek pri prvom pristupu. */
    val preferences: AppPreferences by lazy { preferencesFactory(appContext) }

    /** Kanali notifikacija (TECH 8.5); `TreningApp` ih pravi pri startu. */
    val notificationChannels: NotificationChannels = NotificationChannels(appContext)

    /** Ključ baze (T019): `noBackupFilesDir/keys/db_key.bin` + Keystore KEK. */
    val keyManager: KeyManager by lazy { KeyManager.production(appContext) }

    /** Otvara i zatvara sesiju, auto-lock (T034, TECH 6.2); `AutoLockObserver` ga hrani događajima procesa. */
    val sessionManager: SessionManager by lazy {
        sessionManagerFactory?.invoke(this) ?: SessionManager(
            opener = KeystoreSessionOpener(keyManager, DatabaseOpener(appContext), Dispatchers.IO),
            screenLock = KeyguardScreenLockCheck(appContext),
            lockTimeouts = preferences.lockTimeout,
            elapsedTime = ElapsedTime.System,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        )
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
        TimerController(preferences, { Moment(SystemClock.elapsedRealtime(), clock.now().toEpochMilli()) }) {
            val intent = Intent(appContext, TimerService::class.java).setAction(TimerService.ACTION_START_SESSION)
            ContextCompat.startForegroundService(appContext, intent)
        }
    }

    // region Slotovi za kasnije tikete (D105). Tip pripada tiketu u zagradi; ovde se dodaje jedno polje.
    // T084: `val alarmScheduler: AlarmScheduler` (podsetnici)
    // endregion
}
