package dev.trening.app.timer.sound

import dev.trening.data.prefs.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Podešavanja signala tajmera; čitaju se sinhrono u trenutku signala (servis ne sme da čeka DataStore). */
interface SignalSettings {
    val soundEnabled: Boolean
    val vibrationEnabled: Boolean

    /** `true`: `USAGE_ALARM`; `false`: `USAGE_ASSISTANCE_SONIFICATION`. */
    val soundUsageAlarm: Boolean
}

/**
 * Prati tokove iz [AppPreferences] u [scope] i drži poslednju vrednost. Do prvog učitavanja važe podrazumevane
 * vrednosti (zvuk i vibracija uključeni, alarm), a servis čita DataStore pre prvog signala.
 */
class PreferenceSignalSettings(
    sound: Flow<Boolean>,
    vibration: Flow<Boolean>,
    alarmUsage: Flow<Boolean>,
    scope: CoroutineScope,
) : SignalSettings {
    @Volatile override var soundEnabled: Boolean = AppPreferences.DEFAULT_SOUND
        private set

    @Volatile override var vibrationEnabled: Boolean = AppPreferences.DEFAULT_VIBRATION
        private set

    @Volatile override var soundUsageAlarm: Boolean = AppPreferences.DEFAULT_SOUND_USAGE_ALARM
        private set

    init {
        scope.launch { sound.collect { soundEnabled = it } }
        scope.launch { vibration.collect { vibrationEnabled = it } }
        scope.launch { alarmUsage.collect { soundUsageAlarm = it } }
    }

    constructor(preferences: AppPreferences, scope: CoroutineScope) : this(
        preferences.soundEnabled,
        preferences.vibrationEnabled,
        preferences.soundUsageAlarm,
        scope,
    )
}
