package dev.trening.app.feature.backup

import dev.trening.data.prefs.AppPreferences
import dev.trening.data.prefs.BackupMode
import dev.trening.data.prefs.BackupOutcome
import dev.trening.data.prefs.LastBackupAttempt
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.Instant

/** Sve što pravila backupa (T069) znaju bez baze: DataStore plus da li backup lozinka postoji (TECH 7.5). */
data class BackupSnapshot(
    val mode: BackupMode = BackupMode.DEFAULT,
    val folderUri: String? = null,
    val autoEnabled: Boolean = true,
    /** Dospeo je dok je baza bila zaključana (TECH 7.4). */
    val due: Boolean = false,
    val lastSuccessAtMs: Long? = null,
    val lastAttempt: LastBackupAttempt? = null,
    val hasPassword: Boolean = false,
    /** Od kada se prati backup (posle onboarding-a); `null` dok wizard nije gotov. */
    val trackingSinceMs: Long? = null,
    val lastLocationUri: String? = null,
    val remindersEnabled: Boolean = true,
)

/** Čita [BackupSnapshot]; `hasPassword` je upit na fajl, pa ide na pozivaočevu nit (`io`). */
class BackupStatusReader(
    private val preferences: AppPreferences,
    private val hasPassword: () -> Boolean,
) {
    suspend fun read(): BackupSnapshot =
        BackupSnapshot(
            mode = preferences.backupMode.first(),
            folderUri = preferences.backupFolderUri.first(),
            autoEnabled = preferences.backupAutoEnabled.first(),
            due = preferences.backupDue.first(),
            lastSuccessAtMs = preferences.lastBackupSuccess.first()?.atEpochMs,
            lastAttempt = preferences.lastBackupAttempt.first(),
            hasPassword = hasPassword(),
            trackingSinceMs = preferences.backupTrackingSince.first(),
            lastLocationUri = preferences.backupLastLocationUri.first(),
            remindersEnabled = preferences.reminderSettings.first().backupEnabled,
        )
}

/**
 * Pravila backupa iz TECH 7.4–7.5 kao čiste funkcije nad [BackupSnapshot] i trenutkom (nema sata ni baze):
 * kad je izvoz dospeo, kad je upozorenje na 14 dana, koji je razlog poslednjeg neuspeha.
 */
object BackupPolicy {
    /** Nedeljni izvoz dospeva posle ovoliko dana od poslednjeg uspeha (TECH 7.4). */
    val INTERVAL: Duration = Duration.ofDays(7)

    /** Upozorenje na "Danas" i notifikacija posle ovoliko dana bez uspešnog backupa (PRD F12.5, AT34). */
    val OVERDUE_AFTER: Duration = Duration.ofDays(14)

    /** Lozinka je postavljena i odredište postoji (folder, ili režim "fajl po fajl" koji ga bira svaki put). */
    fun configured(snapshot: BackupSnapshot): Boolean =
        snapshot.hasPassword && (snapshot.mode == BackupMode.FILE_BY_FILE || snapshot.folderUri != null)

    /** Od poslednjeg uspeha prošlo je najmanje [minimum] (ili uspeha nema). */
    fun intervalElapsed(
        snapshot: BackupSnapshot,
        now: Instant,
        minimum: Duration = INTERVAL,
    ): Boolean {
        val last = snapshot.lastSuccessAtMs ?: return true
        return Duration.between(Instant.ofEpochMilli(last), now) >= minimum
    }

    /** Izvoz treba pokrenuti: automatika uključena, podešeno, i `backupDue` ili je prošla nedelja. */
    fun exportDue(
        snapshot: BackupSnapshot,
        now: Instant,
    ): Boolean = snapshot.autoEnabled && configured(snapshot) && (snapshot.due || intervalElapsed(snapshot, now))

    /** Kod razloga ako je poslednji pokušaj propao posle poslednjeg uspeha; inače `null`. */
    fun failureReason(snapshot: BackupSnapshot): FailureState? {
        val attempt = snapshot.lastAttempt ?: return null
        if (attempt.outcome != BackupOutcome.FAILURE) return null
        val success = snapshot.lastSuccessAtMs
        if (success != null && attempt.atEpochMs < success) return null
        return FailureState(attempt.reason)
    }

    /** Backup se prati (onboarding gotov ili backup već pravljen), a poslednji uspeh je star ili ga nema. */
    fun overdue(
        snapshot: BackupSnapshot,
        now: Instant,
    ): Boolean {
        val last = snapshot.lastSuccessAtMs
        if (last == null) return snapshot.trackingSinceMs != null
        return Duration.between(Instant.ofEpochMilli(last), now) > OVERDUE_AFTER
    }

    /** Sačuvan ručni izvoz ili restore ne podešava trajno odredište. */
    fun setupReminder(
        snapshot: BackupSnapshot,
        now: Instant,
    ): Boolean =
        snapshot.remindersEnabled &&
            snapshot.trackingSinceMs != null &&
            !configured(snapshot) &&
            !overdue(snapshot, now)

    /** Kartica "Sačuvaj nedeljni backup" na "Danas": samo u režimu "fajl po fajl" kad je izvoz dospeo. */
    fun fileDue(
        snapshot: BackupSnapshot,
        now: Instant,
    ): Boolean =
        snapshot.mode == BackupMode.FILE_BY_FILE &&
            (snapshot.trackingSinceMs != null || snapshot.lastSuccessAtMs != null) &&
            exportDue(snapshot, now)
}

/** Neuspeo poslednji pokušaj; [reason] je kod iz `BackupFailureReason` ili `null` (nepoznat zapis). */
data class FailureState(
    val reason: String?,
)
