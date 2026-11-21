package dev.trening.data.backup

/**
 * Razlog neuspelog izvoza (TECH 7.5, PRD F12.5). [code] se upisuje u DataStore (`last_backup_attempt_reason`),
 * pa je deo trajnog formata: kodovi se samo dodaju. Nema zdravstvenih podataka ni lozinke.
 */
enum class BackupFailureReason(
    val code: String,
) {
    /** Folder ne postoji ili provajder nije dostupan. */
    FOLDER_UNAVAILABLE("folder_unavailable"),

    /** Dozvola za folder je opozvana. */
    PERMISSION_REVOKED("permission_revoked"),

    /** Nema mesta na odredištu. */
    NO_SPACE("no_space"),

    /** Fajl je upisan, ali ponovno čitanje ne prolazi (header ili GCM tag). */
    VERIFICATION_FAILED("verification_failed"),

    /** Backup lozinka nije postavljena ili se ne može otvoriti. */
    NO_PASSWORD("no_password"),

    /** Odredište (folder) nije izabrano. */
    NO_DESTINATION("no_destination"),

    /** Zaključavanje je prekinulo izvoz posle čekanja (TECH 7.4); ponavlja se posle otključavanja. */
    INTERRUPTED("interrupted"),

    /** Izabrani dokument nije prazan; postojeći fajl se nikad ne prepisuje (PRD F12.4). */
    FILE_NOT_EMPTY("file_not_empty"),

    /** Baza se ne može pročitati. */
    READ_FAILED("read_failed"),

    /** Ostalo (neočekivana greška upisa). */
    UNKNOWN("unknown"),
    ;

    companion object {
        fun fromCode(code: String?): BackupFailureReason? = entries.firstOrNull { it.code == code }
    }
}
