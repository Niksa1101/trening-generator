package dev.trening.data.security

import java.io.File

/**
 * Zadržana kopija šifrovane baze pre migracije (`trening.db.pre-v<n>`, TECH 7.7, D167). Služi samo za povratak
 * ako migracija padne; posle prvog uspešnog, proverenog izvoza (T053) nema razloga da stoji pored žive baze.
 */
object MigrationCopies {
    /** Briše sve `<ime baze>.pre-v<n>` kopije pored [database]. Vraća koliko ih je obrisano. */
    fun deleteAll(database: File): Int {
        val prefix = "${database.name}.pre-v"
        val copies =
            database.parentFile?.listFiles().orEmpty().filter { file ->
                file.name.startsWith(prefix) && file.name.removePrefix(prefix).toIntOrNull() != null
            }
        return copies.count { it.delete() }
    }
}
