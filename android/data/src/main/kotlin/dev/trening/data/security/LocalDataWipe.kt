package dev.trening.data.security

import java.io.File
import java.io.IOException
import java.nio.file.Files

/** Ishod [LocalDataWipe.wipe]: koji deo brisanja nije uspeo (prazno = sve obrisano). */
data class WipeResult(
    val databaseFailed: Boolean = false,
    val keyFilesFailed: Boolean = false,
) {
    val complete: Boolean get() = !databaseFailed && !keyFilesFailed
}

/**
 * Brisanje lokalnih fajlova baze i ključeva (DB 7.3, TECH 6.7, 6.4 "Počni od nule").
 *
 * Redosled je bitan: prvo baza sa svim pratećim fajlovima (`-journal`, `-wal`, `-shm`, privremeni i
 * `.pre-restore`, kopije pre migracije), pa tek onda folder ključeva (`db_key.bin`, escrow, `backup_pw.bin`, `.new`
 * i `.tmp` fajlovi), pa Keystore alias-i. Ako baza ne može da se obriše, ključevi **ostaju**: baza bez ključa bi
 * bila trajno nečitljiva, a korisnik bi izgubio podatke bez brisanja koje je tražio ([WipeResult.databaseFailed]).
 *
 * Ne dira DataStore (to radi `AppPreferences.clearAll`) ni SAF dozvole (to je `:app`). Ne loguje ništa.
 */
class LocalDataWipe(
    /** Fajl žive baze; svaki fajl istog foldera čije ime počinje njegovim imenom je deo baze. */
    private val database: File,
    /** Folder `noBackupFilesDir/keys/`: briše se ceo. */
    private val keysDir: File,
    /** Briše Keystore alias-e (ključ baze, backup lozinka); ne sme da baci izuzetak. */
    private val deleteKeystoreKeys: () -> Unit,
    /** Brisanje jednog fajla (`true` = nestao); zamenjuje se u testovima da simulira fajl koji se ne briše. */
    private val deleter: (File) -> Boolean = ::deleteFile,
) {
    fun wipe(): WipeResult {
        if (!deleteDatabaseFiles()) return WipeResult(databaseFailed = true)
        val keysDeleted = deleteKeyFiles()
        // Alias-i se brišu i kad fajlovi nisu: umotan ključ bez alias-a je ionako neupotrebljiv.
        deleteKeystoreKeys()
        return WipeResult(keyFilesFailed = !keysDeleted)
    }

    private fun deleteDatabaseFiles(): Boolean {
        val parent = database.parentFile ?: return true
        val related = parent.listFiles { file -> file.name.startsWith(database.name) }.orEmpty()
        return related.map(deleter).all { it }
    }

    private fun deleteKeyFiles(): Boolean {
        if (!keysDir.exists()) return true
        val files = keysDir.listFiles().orEmpty()
        val filesDeleted = files.map(deleter).all { it }
        // Folder se pravi ponovo pri sledećem upisu ključa ([AtomicFiles]).
        return filesDeleted && (keysDir.delete() || !keysDir.exists())
    }

    private companion object {
        fun deleteFile(file: File): Boolean =
            try {
                if (file.isDirectory) {
                    file.deleteRecursively()
                } else {
                    Files.deleteIfExists(file.toPath()) ||
                        !file.exists()
                }
            } catch (_: IOException) {
                false
            } catch (_: SecurityException) {
                false
            }
    }
}
