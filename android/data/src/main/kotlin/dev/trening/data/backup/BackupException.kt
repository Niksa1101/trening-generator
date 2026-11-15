package dev.trening.data.backup

/**
 * Tipizirane greške čitanja backup-a (D99). Poruke ne sadrže lozinku ni zdravstvene podatke.
 */
sealed class BackupException(
    message: String,
) : Exception(message) {
    /**
     * Pogrešna lozinka ili oštećen/izmenjen fajl. Namerno **jedna** greška za oba slučaja: GCM ne može
     * da ih razlikuje, a razlika bi napadaču dala informaciju. Strukturalna oštećenja (magic, dužina,
     * neispravan header ili payload) takođe završavaju ovde.
     */
    class WrongPasswordOrCorrupt : BackupException("Pogrešna lozinka ili oštećen fajl")

    /** Fajl je napravila novija verzija formata (bajt `format` ili `format_version` u payload-u). */
    class NewerFormat(
        val found: Int,
        val supported: Int,
    ) : BackupException("Backup format $found je noviji od podržanog $supported")

    /** Fajl ima šemu bazu noviju od podržane (proverava se iz header-a, pre dešifrovanja). */
    class NewerSchema(
        val found: Int,
        val supported: Int,
    ) : BackupException("Backup šema $found je novija od podržane $supported")

    /** `schemaVersion` u header-u se ne poklapa sa `schema_version` u payload-u. */
    class HeaderMismatch(
        val headerSchemaVersion: Int,
        val payloadSchemaVersion: Int,
    ) : BackupException("Header šema $headerSchemaVersion ne odgovara payload šemi $payloadSchemaVersion")
}
