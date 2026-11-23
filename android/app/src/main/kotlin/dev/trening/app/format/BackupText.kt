package dev.trening.app.format

import dev.trening.data.backup.BackupFailureReason
import dev.trening.engine.today.BACKUP_OVERDUE_DAYS

/**
 * Tekstovi backupa (PRD F12.5): razlog neuspeha, popravka i upozorenje na 14 dana. Koriste ih baner na "Danas",
 * status u podešavanjima i notifikacija, pa su na jednom mestu. Nema zdravstvenih podataka ni lozinke.
 */
object BackupText {
    private const val GENERIC_FAILURE = "Backup nije uspeo. Pokušaj ponovo."
    private const val MAKE_BACKUP = "Napravi backup"

    /** Kratka rečenica za razlog (kod iz `BackupFailureReason`); nepoznat ili prazan kod daje opšti tekst. */
    fun failureMessage(code: String?): String =
        when (BackupFailureReason.fromCode(code)) {
            BackupFailureReason.FOLDER_UNAVAILABLE, BackupFailureReason.PERMISSION_REVOKED ->
                "Folder za backup nije dostupan. Izaberi ga ponovo."
            BackupFailureReason.NO_DESTINATION -> "Folder za backup nije izabran."
            BackupFailureReason.NO_PASSWORD -> "Backup lozinka nije postavljena."
            BackupFailureReason.NO_SPACE -> "Na odredištu nema dovoljno mesta za backup."
            BackupFailureReason.VERIFICATION_FAILED -> "Backup fajl nije prošao proveru. Pokušaj ponovo."
            BackupFailureReason.INTERRUPTED -> "Backup je prekinulo zaključavanje. Pokušaj ponovo."
            BackupFailureReason.FILE_NOT_EMPTY -> "Izabrani fajl nije prazan. Izaberi novi fajl."
            BackupFailureReason.READ_FAILED, BackupFailureReason.UNKNOWN, null -> GENERIC_FAILURE
        }

    /** Tekst dugmeta koje vodi na popravku (ekran Backup). */
    fun failureFix(code: String?): String =
        when (BackupFailureReason.fromCode(code)) {
            BackupFailureReason.FOLDER_UNAVAILABLE,
            BackupFailureReason.PERMISSION_REVOKED,
            BackupFailureReason.NO_DESTINATION,
            -> "Izaberi folder"
            BackupFailureReason.NO_PASSWORD -> "Postavi lozinku"
            else -> MAKE_BACKUP
        }

    /** Upozorenje kad backup nije pravljen više od 14 dana, ili nikad posle onboarding-a ([neverMade]). */
    fun overdueMessage(neverMade: Boolean): String =
        if (neverMade) {
            "Backup još nije napravljen."
        } else {
            "Nisi pravio backup duže od $BACKUP_OVERDUE_DAYS dana."
        }

    fun overdueFix(neverMade: Boolean): String = if (neverMade) "Podesi backup" else MAKE_BACKUP

    /** Kartica na "Danas" za režim "fajl po fajl". */
    const val FILE_DUE_TITLE = "Sačuvaj nedeljni backup"
    const val FILE_DUE_BODY = "Dodirni dugme, izaberi gde da se sačuva, a aplikacija upisuje šifrovan fajl."
    const val FILE_DUE_ACTION = "Sačuvaj backup"
}
