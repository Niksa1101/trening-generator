package dev.trening.data.prefs

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

/**
 * Svi ne-tajni ključevi Preferences DataStore-a (DB 1.10, D96). Tajni materijal (ključ baze, escrow, backup
 * lozinka) nije ovde nego u `noBackupFilesDir/keys/` i Keystore-u. Ključevi se samo dodaju, nikad ne preimenuju
 * (ime je deo trajnog formata). Podrazumevane vrednosti su u [AppPreferences].
 */
object PreferenceKeys {
    // Zaključavanje i izgled sesije
    val LOCK_TIMEOUT_MIN = intPreferencesKey("lock_timeout_min")
    val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
    val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
    val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")

    /** Signali tajmera kroz `USAGE_ALARM` (podrazumevano) ili `USAGE_ASSISTANCE_SONIFICATION` (T055, TECH 8.4). */
    val SOUND_USAGE_ALARM = booleanPreferencesKey("sound_usage_alarm")

    /** JSON [ReminderPlan]. */
    val REMINDER_PLAN = stringPreferencesKey("reminder_plan_json")

    /** JSON [ReminderSettings]. */
    val REMINDER_SETTINGS = stringPreferencesKey("reminder_settings_json")

    // Backup (TECH 7.3-7.5)
    val BACKUP_FOLDER_URI = stringPreferencesKey("backup_folder_uri")
    val BACKUP_MODE = stringPreferencesKey("backup_mode")
    val BACKUP_DUE = booleanPreferencesKey("backup_due")
    val LAST_BACKUP_SUCCESS_AT = longPreferencesKey("last_backup_success_at")
    val LAST_BACKUP_SUCCESS_FILE = stringPreferencesKey("last_backup_success_file")
    val LAST_BACKUP_ATTEMPT_AT = longPreferencesKey("last_backup_attempt_at")
    val LAST_BACKUP_ATTEMPT_OUTCOME = stringPreferencesKey("last_backup_attempt_outcome")
    val LAST_BACKUP_ATTEMPT_FILE = stringPreferencesKey("last_backup_attempt_file")
    val LAST_BACKUP_ATTEMPT_REASON = stringPreferencesKey("last_backup_attempt_reason")

    /** Automatski nedeljni backup (T069); odsustvo ključa znači uključeno. */
    val BACKUP_AUTO_ENABLED = booleanPreferencesKey("backup_auto_enabled")

    /** Poslednji dokument ili lokacija iz pickera "fajl po fajl" (`EXTRA_INITIAL_URI`, T069). */
    val BACKUP_LAST_LOCATION_URI = stringPreferencesKey("backup_last_location_uri")

    /** Od kada se prati backup (prvi "Danas" posle onboarding-a); osnova za upozorenje kad backup nikad nije pravljen. */
    val BACKUP_TRACKING_SINCE = longPreferencesKey("backup_tracking_since")

    /** Poslednji nedeljni prolaz retencije (DB 7.1, T069). */
    val RETENTION_LAST_RUN_AT = longPreferencesKey("retention_last_run_at")

    /** Posle većeg brisanja `VACUUM` čeka punjač (DB 7.1, T069). */
    val VACUUM_PENDING = booleanPreferencesKey("vacuum_pending")

    /** JSON [TimerState]; odsustvo ključa znači da tajmer ne radi. */
    val TIMER_STATE = stringPreferencesKey("timer_state_json")

    /** Prikaz formula u planu (PRD F11 "Napredno", T081); uređajski izbor prikaza, ne ide u backup. */
    val SHOW_FORMULAS = booleanPreferencesKey("show_formulas")

    /** Svi ključevi; test proverava da svaki ima podrazumevanu vrednost i čitanje/upis. */
    val ALL: List<Preferences.Key<*>> =
        listOf(
            LOCK_TIMEOUT_MIN,
            SOUND_ENABLED,
            VIBRATION_ENABLED,
            KEEP_SCREEN_ON,
            REMINDER_PLAN,
            BACKUP_FOLDER_URI,
            BACKUP_MODE,
            BACKUP_DUE,
            LAST_BACKUP_SUCCESS_AT,
            LAST_BACKUP_SUCCESS_FILE,
            LAST_BACKUP_ATTEMPT_AT,
            LAST_BACKUP_ATTEMPT_OUTCOME,
            LAST_BACKUP_ATTEMPT_FILE,
            LAST_BACKUP_ATTEMPT_REASON,
            BACKUP_AUTO_ENABLED,
            BACKUP_LAST_LOCATION_URI,
            BACKUP_TRACKING_SINCE,
            RETENTION_LAST_RUN_AT,
            VACUUM_PENDING,
            TIMER_STATE,
            SOUND_USAGE_ALARM,
            SHOW_FORMULAS,
            REMINDER_SETTINGS,
        )

    /**
     * Ključevi koji idu u backup kao `preferences` (DB 7.2, D96, D99). SAF URI, režim odredišta, `backupDue`,
     * status izvoza i stanje tajmera su uređajska stanja i ne vraćaju se na drugom telefonu.
     */
    val BACKED_UP: Set<Preferences.Key<*>> =
        setOf(
            LOCK_TIMEOUT_MIN,
            SOUND_ENABLED,
            VIBRATION_ENABLED,
            KEEP_SCREEN_ON,
            REMINDER_PLAN,
            SOUND_USAGE_ALARM,
            REMINDER_SETTINGS,
        )
}
