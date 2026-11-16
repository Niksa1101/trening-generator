package dev.trening.app.di

import android.content.Context
import dev.trening.app.notification.NotificationChannels
import dev.trening.app.time.AppClock
import dev.trening.app.time.SystemAppClock
import dev.trening.data.prefs.AppPreferences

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
) {
    val appContext: Context = context.applicationContext

    /** Preferences DataStore (T006); otvara se tek pri prvom pristupu. */
    val preferences: AppPreferences by lazy { preferencesFactory(appContext) }

    /** Kanali notifikacija (TECH 8.5); `TreningApp` ih pravi pri startu. */
    val notificationChannels: NotificationChannels = NotificationChannels(appContext)

    // region Slotovi za kasnije tikete (D105). Tip pripada tiketu u zagradi; ovde se dodaje jedno polje.
    // T019: `val keyManager: KeyManager` (`:data` security/)
    // T034: `val sessionManager: SessionManager` (otvara/zatvara SessionContainer, lock listeneri)
    // T044: `val timerController: TimerController` (stanje tajmera kao Flow)
    // T084: `val alarmScheduler: AlarmScheduler` (podsetnici)
    // endregion
}
