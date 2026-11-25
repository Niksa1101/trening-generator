package dev.trening.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import java.io.IOException

private const val STORE_NAME = "trening_prefs"

private val Context.treningDataStore: DataStore<Preferences> by preferencesDataStore(
    name = STORE_NAME,
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/**
 * Tipizovan pristup uređajskim podešavanjima i stanjima (DB 1.10, D96). Nema zdravstvenih podataka.
 * Čitanja su `Flow` sa podrazumevanim vrednostima; neispravan sačuvan JSON vraća podrazumevanu vrednost.
 */
class AppPreferences(
    private val store: DataStore<Preferences>,
) {
    /** Greška čitanja (`IOException`) daje prazna podešavanja, tj. podrazumevane vrednosti; ostalo se propagira. */
    private val data: Flow<Preferences> =
        store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

    val lockTimeout: Flow<LockTimeout> =
        data
            .map { LockTimeout.fromMinutes(it[PreferenceKeys.LOCK_TIMEOUT_MIN] ?: LockTimeout.DEFAULT.minutes) }
            .distinctUntilChanged()

    val soundEnabled: Flow<Boolean> = bool(PreferenceKeys.SOUND_ENABLED, DEFAULT_SOUND)

    val vibrationEnabled: Flow<Boolean> = bool(PreferenceKeys.VIBRATION_ENABLED, DEFAULT_VIBRATION)

    val keepScreenOn: Flow<Boolean> = bool(PreferenceKeys.KEEP_SCREEN_ON, DEFAULT_KEEP_SCREEN_ON)

    /** `true`: signali tajmera idu kao alarm (čuju se i u nečujnom režimu); `false`: kao zvuk interfejsa. */
    val soundUsageAlarm: Flow<Boolean> = bool(PreferenceKeys.SOUND_USAGE_ALARM, DEFAULT_SOUND_USAGE_ALARM)

    /** Formule uz stavke plana (T081); podrazumevano uključeno. */
    val showFormulas: Flow<Boolean> = bool(PreferenceKeys.SHOW_FORMULAS, DEFAULT_SHOW_FORMULAS)

    val reminderPlan: Flow<ReminderPlan> =
        data
            .map { decode(it[PreferenceKeys.REMINDER_PLAN], ReminderPlan.serializer()) ?: ReminderPlan() }
            .distinctUntilChanged()

    val reminderSettings: Flow<ReminderSettings> =
        data.map { decodeReminderSettings(it) }.distinctUntilChanged()

    /** Persistable SAF URI foldera za backup (kao tekst); null dok nije izabran. */
    val backupFolderUri: Flow<String?> = data.map { it[PreferenceKeys.BACKUP_FOLDER_URI] }.distinctUntilChanged()

    val backupMode: Flow<BackupMode> =
        data.map { BackupMode.fromCode(it[PreferenceKeys.BACKUP_MODE]) }.distinctUntilChanged()

    val backupDue: Flow<Boolean> = bool(PreferenceKeys.BACKUP_DUE, DEFAULT_BACKUP_DUE)

    val lastBackupSuccess: Flow<LastBackupSuccess?> =
        data
            .map { prefs ->
                val at = prefs[PreferenceKeys.LAST_BACKUP_SUCCESS_AT]
                val file = prefs[PreferenceKeys.LAST_BACKUP_SUCCESS_FILE]
                if (at != null && file != null) LastBackupSuccess(at, file) else null
            }.distinctUntilChanged()

    val lastBackupAttempt: Flow<LastBackupAttempt?> =
        data
            .map { prefs ->
                val at = prefs[PreferenceKeys.LAST_BACKUP_ATTEMPT_AT]
                val outcome = BackupOutcome.fromCode(prefs[PreferenceKeys.LAST_BACKUP_ATTEMPT_OUTCOME])
                if (at != null && outcome != null) {
                    LastBackupAttempt(
                        atEpochMs = at,
                        outcome = outcome,
                        fileName = prefs[PreferenceKeys.LAST_BACKUP_ATTEMPT_FILE],
                        reason = prefs[PreferenceKeys.LAST_BACKUP_ATTEMPT_REASON],
                    )
                } else {
                    null
                }
            }.distinctUntilChanged()

    /** Automatski nedeljni backup (TECH 7.5); podrazumevano uključen. */
    val backupAutoEnabled: Flow<Boolean> = bool(PreferenceKeys.BACKUP_AUTO_ENABLED, DEFAULT_BACKUP_AUTO)

    /** Poslednja lokacija iz pickera za "fajl po fajl" backup (kao `EXTRA_INITIAL_URI`); null dok je nema. */
    val backupLastLocationUri: Flow<String?> =
        data.map { it[PreferenceKeys.BACKUP_LAST_LOCATION_URI] }.distinctUntilChanged()

    /** Trenutak (epoch ms) od kojeg se prati backup posle onboarding-a; null dok onboarding nije gotov. */
    val backupTrackingSince: Flow<Long?> =
        data.map { it[PreferenceKeys.BACKUP_TRACKING_SINCE] }.distinctUntilChanged()

    val retentionLastRunAt: Flow<Long?> = data.map { it[PreferenceKeys.RETENTION_LAST_RUN_AT] }.distinctUntilChanged()

    val vacuumPending: Flow<Boolean> = bool(PreferenceKeys.VACUUM_PENDING, DEFAULT_VACUUM_PENDING)

    /** Stanje aktivnog tajmera; null kad tajmer ne radi. */
    val timerState: Flow<TimerState?> =
        data.map { decode(it[PreferenceKeys.TIMER_STATE], TimerState.serializer()) }.distinctUntilChanged()

    suspend fun setLockTimeout(value: LockTimeout) {
        store.edit { it[PreferenceKeys.LOCK_TIMEOUT_MIN] = value.minutes }
    }

    suspend fun setSoundEnabled(value: Boolean) {
        store.edit { it[PreferenceKeys.SOUND_ENABLED] = value }
    }

    suspend fun setVibrationEnabled(value: Boolean) {
        store.edit { it[PreferenceKeys.VIBRATION_ENABLED] = value }
    }

    suspend fun setKeepScreenOn(value: Boolean) {
        store.edit { it[PreferenceKeys.KEEP_SCREEN_ON] = value }
    }

    suspend fun setSoundUsageAlarm(value: Boolean) {
        store.edit { it[PreferenceKeys.SOUND_USAGE_ALARM] = value }
    }

    suspend fun setShowFormulas(value: Boolean) {
        store.edit { it[PreferenceKeys.SHOW_FORMULAS] = value }
    }

    suspend fun setReminderPlan(value: ReminderPlan) {
        store.edit { it[PreferenceKeys.REMINDER_PLAN] = JSON.encodeToString(ReminderPlan.serializer(), value) }
    }

    suspend fun updateReminderSettings(transform: (ReminderSettings) -> ReminderSettings) {
        store.edit {
            val updated = transform(decodeReminderSettings(it))
            it[PreferenceKeys.REMINDER_SETTINGS] = JSON.encodeToString(ReminderSettings.serializer(), updated)
        }
    }

    /** `null` briše izabrani folder (npr. posle opozvane dozvole). */
    suspend fun setBackupFolderUri(value: String?) {
        store.edit { setOrRemove(it, PreferenceKeys.BACKUP_FOLDER_URI, value) }
    }

    suspend fun setBackupMode(value: BackupMode) {
        store.edit { it[PreferenceKeys.BACKUP_MODE] = value.code }
    }

    suspend fun setBackupDue(value: Boolean) {
        store.edit { it[PreferenceKeys.BACKUP_DUE] = value }
    }

    suspend fun setBackupAutoEnabled(value: Boolean) {
        store.edit { it[PreferenceKeys.BACKUP_AUTO_ENABLED] = value }
    }

    suspend fun setBackupLastLocationUri(value: String?) {
        store.edit { setOrRemove(it, PreferenceKeys.BACKUP_LAST_LOCATION_URI, value) }
    }

    /** Upisuje početak praćenja samo prvi put; kasniji pozivi ne pomeraju trenutak. */
    suspend fun markBackupTrackingStart(atEpochMs: Long) {
        store.edit {
            if (it[PreferenceKeys.BACKUP_TRACKING_SINCE] == null) it[PreferenceKeys.BACKUP_TRACKING_SINCE] = atEpochMs
        }
    }

    suspend fun setRetentionLastRunAt(atEpochMs: Long) {
        store.edit { it[PreferenceKeys.RETENTION_LAST_RUN_AT] = atEpochMs }
    }

    suspend fun setVacuumPending(value: Boolean) {
        store.edit { it[PreferenceKeys.VACUUM_PENDING] = value }
    }

    /** Uspešan backup: upisuje i poslednji uspeh i poslednji pokušaj, i skida `backupDue`, u jednom upisu. */
    suspend fun recordBackupSuccess(
        atEpochMs: Long,
        fileName: String,
    ) {
        store.edit {
            it[PreferenceKeys.LAST_BACKUP_SUCCESS_AT] = atEpochMs
            it[PreferenceKeys.LAST_BACKUP_SUCCESS_FILE] = fileName
            writeAttempt(it, LastBackupAttempt(atEpochMs, BackupOutcome.SUCCESS, fileName))
            it[PreferenceKeys.BACKUP_DUE] = false
        }
    }

    /** Neuspeo backup: poslednji uspeh i `backupDue` ostaju netaknuti. */
    suspend fun recordBackupFailure(
        atEpochMs: Long,
        reason: String,
        fileName: String? = null,
    ) {
        store.edit { writeAttempt(it, LastBackupAttempt(atEpochMs, BackupOutcome.FAILURE, fileName, reason)) }
    }

    /** `null` znači da tajmer ne radi (briše stanje). */
    suspend fun setTimerState(value: TimerState?) {
        store.edit {
            if (value == null) {
                it.remove(PreferenceKeys.TIMER_STATE)
            } else {
                it[PreferenceKeys.TIMER_STATE] = JSON.encodeToString(TimerState.serializer(), value)
            }
        }
    }

    /**
     * Ne-tajni ključevi koji idu u backup kao `preferences` (DB 7.2, [PreferenceKeys.BACKED_UP]), sa
     * podrazumevanim vrednostima gde nisu upisani, da restore uvek dobije ceo skup. Ključ je ime DataStore
     * ključa; `reminder_plan_json` je sirov JSON string (kao što je sačuvan).
     */
    suspend fun backedUpSnapshot(): Map<String, JsonElement> {
        val prefs = data.first()
        return linkedMapOf(
            PreferenceKeys.LOCK_TIMEOUT_MIN.name to
                JsonPrimitive(
                    LockTimeout
                        .fromMinutes(
                            prefs[PreferenceKeys.LOCK_TIMEOUT_MIN] ?: LockTimeout.DEFAULT.minutes,
                        ).minutes,
                ),
            PreferenceKeys.SOUND_ENABLED.name to JsonPrimitive(prefs[PreferenceKeys.SOUND_ENABLED] ?: DEFAULT_SOUND),
            PreferenceKeys.VIBRATION_ENABLED.name to
                JsonPrimitive(prefs[PreferenceKeys.VIBRATION_ENABLED] ?: DEFAULT_VIBRATION),
            PreferenceKeys.KEEP_SCREEN_ON.name to
                JsonPrimitive(prefs[PreferenceKeys.KEEP_SCREEN_ON] ?: DEFAULT_KEEP_SCREEN_ON),
            PreferenceKeys.SOUND_USAGE_ALARM.name to
                JsonPrimitive(prefs[PreferenceKeys.SOUND_USAGE_ALARM] ?: DEFAULT_SOUND_USAGE_ALARM),
            PreferenceKeys.REMINDER_PLAN.name to
                JsonPrimitive(
                    prefs[PreferenceKeys.REMINDER_PLAN]
                        ?: JSON.encodeToString(ReminderPlan.serializer(), ReminderPlan()),
                ),
            PreferenceKeys.REMINDER_SETTINGS.name to
                JsonPrimitive(JSON.encodeToString(ReminderSettings.serializer(), decodeReminderSettings(prefs))),
        )
    }

    /**
     * Restore (T061, DB 7.2.6): primenjuje `preferences` iz backupa. Primaju se samo poznati ključevi iz
     * [PreferenceKeys.BACKED_UP] i samo ispravnog tipa i opsega (ostalo se preskače i ostaje kako jeste, pa
     * novija ili oštećena vrednost ne ruši restore). SAF dozvola ne prelazi na drugi telefon, pa se izabrani
     * folder za backup briše: korisnik ga bira ponovo.
     */
    suspend fun applyRestored(restored: Map<String, JsonElement>) {
        store.edit { prefs ->
            fun primitive(key: Preferences.Key<*>): JsonPrimitive? = restored[key.name] as? JsonPrimitive

            primitive(PreferenceKeys.LOCK_TIMEOUT_MIN)?.intOrNull?.let { minutes ->
                if (LockTimeout.entries.any { it.minutes == minutes }) prefs[PreferenceKeys.LOCK_TIMEOUT_MIN] = minutes
            }
            primitive(PreferenceKeys.SOUND_ENABLED)?.booleanOrNull?.let { prefs[PreferenceKeys.SOUND_ENABLED] = it }
            primitive(PreferenceKeys.VIBRATION_ENABLED)?.booleanOrNull?.let {
                prefs[PreferenceKeys.VIBRATION_ENABLED] = it
            }
            primitive(PreferenceKeys.KEEP_SCREEN_ON)?.booleanOrNull?.let { prefs[PreferenceKeys.KEEP_SCREEN_ON] = it }
            primitive(PreferenceKeys.SOUND_USAGE_ALARM)?.booleanOrNull?.let {
                prefs[PreferenceKeys.SOUND_USAGE_ALARM] = it
            }
            primitive(PreferenceKeys.REMINDER_PLAN)?.takeIf { it.isString }?.content?.let { raw ->
                if (decode(raw, ReminderPlan.serializer()) != null) prefs[PreferenceKeys.REMINDER_PLAN] = raw
            }
            primitive(PreferenceKeys.REMINDER_SETTINGS)?.takeIf { it.isString }?.content?.let { raw ->
                if (decode(raw, ReminderSettings.serializer()) != null) prefs[PreferenceKeys.REMINDER_SETTINGS] = raw
            }
            prefs.remove(PreferenceKeys.BACKUP_FOLDER_URI)
        }
    }

    /** Brisanje svih podešavanja (TECH 6.7 "Obriši sve podatke"). */
    suspend fun clearAll() {
        store.edit { it.clear() }
    }

    private fun bool(
        key: Preferences.Key<Boolean>,
        default: Boolean,
    ): Flow<Boolean> = data.map { it[key] ?: default }.distinctUntilChanged()

    private fun decodeReminderSettings(prefs: Preferences): ReminderSettings =
        decode(prefs[PreferenceKeys.REMINDER_SETTINGS], ReminderSettings.serializer()) ?: ReminderSettings()

    private fun writeAttempt(
        prefs: MutablePreferences,
        attempt: LastBackupAttempt,
    ) {
        prefs[PreferenceKeys.LAST_BACKUP_ATTEMPT_AT] = attempt.atEpochMs
        prefs[PreferenceKeys.LAST_BACKUP_ATTEMPT_OUTCOME] = attempt.outcome.code
        setOrRemove(prefs, PreferenceKeys.LAST_BACKUP_ATTEMPT_FILE, attempt.fileName)
        setOrRemove(prefs, PreferenceKeys.LAST_BACKUP_ATTEMPT_REASON, attempt.reason)
    }

    private fun setOrRemove(
        prefs: MutablePreferences,
        key: Preferences.Key<String>,
        value: String?,
    ) {
        if (value == null) prefs.remove(key) else prefs[key] = value
    }

    private fun <T> decode(
        raw: String?,
        serializer: KSerializer<T>,
    ): T? =
        raw?.let {
            try {
                JSON.decodeFromString(serializer, it)
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }

    companion object {
        const val DEFAULT_SOUND = true
        const val DEFAULT_VIBRATION = true
        const val DEFAULT_KEEP_SCREEN_ON = true
        const val DEFAULT_SOUND_USAGE_ALARM = true
        const val DEFAULT_SHOW_FORMULAS = true
        const val DEFAULT_BACKUP_DUE = false
        const val DEFAULT_BACKUP_AUTO = true
        const val DEFAULT_VACUUM_PENDING = false

        private val JSON = Json { ignoreUnknownKeys = true }

        /** Jedna instanca po procesu (DataStore to zahteva); delegat na nivou fajla garantuje singleton. */
        fun from(context: Context): AppPreferences = AppPreferences(context.applicationContext.treningDataStore)
    }
}
