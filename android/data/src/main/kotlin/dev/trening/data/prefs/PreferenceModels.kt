package dev.trening.data.prefs

import kotlinx.serialization.Serializable

/** Vreme do auto-lock-a (D104): odmah, 1, 5 ili 15 min; podrazumevano 5. */
enum class LockTimeout(
    val minutes: Int,
) {
    IMMEDIATELY(0),
    ONE_MINUTE(1),
    FIVE_MINUTES(5),
    FIFTEEN_MINUTES(15),
    ;

    companion object {
        val DEFAULT: LockTimeout = FIVE_MINUTES

        /** Nepoznata sačuvana vrednost vraća podrazumevanu, nikad ne baca (nije bezbednosno osetljivo). */
        fun fromMinutes(minutes: Int): LockTimeout = entries.firstOrNull { it.minutes == minutes } ?: DEFAULT
    }
}

/** Režim odredišta backupa (TECH 7.3): folder (automatski) ili fajl po fajl (rezerva). */
enum class BackupMode(
    val code: String,
) {
    FOLDER("folder"),
    FILE_BY_FILE("file_by_file"),
    ;

    companion object {
        val DEFAULT: BackupMode = FOLDER

        fun fromCode(code: String?): BackupMode = entries.firstOrNull { it.code == code } ?: DEFAULT
    }
}

/** Ishod pokušaja backupa. */
enum class BackupOutcome(
    val code: String,
) {
    SUCCESS("success"),
    FAILURE("failure"),
    ;

    companion object {
        fun fromCode(code: String?): BackupOutcome? = entries.firstOrNull { it.code == code }
    }
}

/** Poslednji uspešan backup (PRD F12.5); ime fajla je datirano, bez zdravstvenih podataka. */
data class LastBackupSuccess(
    val atEpochMs: Long,
    val fileName: String,
)

/** Poslednji pokušaj backupa; [reason] je kratak razlog neuspeha (bez zdravstvenih podataka). */
data class LastBackupAttempt(
    val atEpochMs: Long,
    val outcome: BackupOutcome,
    val fileName: String? = null,
    val reason: String? = null,
)

/** Vrsta podsetnika (TECH 8.6). */
@Serializable
enum class ReminderKind {
    CHECK_IN,
    MORNING_PAIN,
    BACKUP_OVERDUE,
}

/** Jedan zakazan podsetnik: samo vrsta i vreme, bez zdravstvenih vrednosti. */
@Serializable
data class ReminderEntry(
    val kind: ReminderKind,
    val atEpochMs: Long,
)

@Serializable
data class ReminderTime(
    val enabled: Boolean,
    val minuteOfDay: Int,
) {
    init {
        require(minuteOfDay in 0 until 24 * 60)
    }
}

@Serializable
data class ReminderSettings(
    val checkIn: ReminderTime = ReminderTime(enabled = true, minuteOfDay = 18 * 60),
    val morningPain: ReminderTime = ReminderTime(enabled = true, minuteOfDay = 8 * 60),
    val backupEnabled: Boolean = true,
) {
    fun timeFor(kind: ReminderKind): ReminderTime? =
        when (kind) {
            ReminderKind.CHECK_IN -> checkIn
            ReminderKind.MORNING_PAIN -> morningPain
            ReminderKind.BACKUP_OVERDUE -> null
        }
}

/** Plan podsetnika za sedam lokalnih datuma. Zona služi da se isti datumi zadrže posle promene zone. */
@Serializable
data class ReminderPlan(
    val generatedAtEpochMs: Long? = null,
    val entries: List<ReminderEntry> = emptyList(),
    val zoneId: String? = null,
)

/**
 * Stanje aktivnog tajmera (TECH 8.2), da preživi ubijen proces i reboot (`startWallMs` je rezervni sat).
 * [kind] je kod vrste tajmera koji definiše port tajmera (T035); [eventId] je za idempotentan alarm.
 */
@Serializable
data class TimerState(
    val kind: String,
    val label: String,
    val eventId: String,
    val startWallMs: Long,
    val startElapsedMs: Long,
    val durationMs: Long,
    val pausedMs: Long = 0,
    val pausedSinceElapsedMs: Long? = null,
    val intervalMs: Long? = null,
    val rounds: Int? = null,
    val activeTimerJson: String? = null,
    val idleSinceElapsedMs: Long? = null,
    val idleSinceWallMs: Long? = null,
    val finished: Boolean = false,
)
