package dev.trening.data.restore

import dev.trening.data.security.DbKeyFileStore
import dev.trening.data.security.MigrationCopies
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/**
 * Fajlovi restore-a (TECH 7.6, D127): živa baza [database] i `db_key.bin` ([keyFile]) plus privremeni fajlovi
 * pored njih (isti folder, pa je preimenovanje atomsko).
 */
class RestoreFiles(
    val database: File,
    val keyFile: File,
) {
    /** Nova baza dok se pravi i proverava; posle preimenovanja postaje [database]. */
    val temp: File = File(database.parentFile, database.name + TEMP_SUFFIX)

    /** Stara baza do kraja zamene ([RestoreSwap.swap]); iz nje se vraća ako zamena ne uspe. */
    val preRestore: File = File(database.parentFile, database.name + PRE_RESTORE_SUFFIX)

    /** Novi ključ baze umotan Keystore ključem; posle zamene baze preimenuje se u [keyFile]. */
    val pendingKey: File = File(keyFile.path + NEW_KEY_SUFFIX)

    val pendingKeyStore: DbKeyFileStore = DbKeyFileStore(pendingKey)

    companion object {
        const val TEMP_SUFFIX = ".restore-tmp"
        const val PRE_RESTORE_SUFFIX = ".pre-restore"
        const val NEW_KEY_SUFFIX = ".new"
    }
}

/** Koraci zamene posle kojih može da se desi prekid procesa (testovi ubacuju pad kroz [RestoreSwap] hook). */
enum class SwapStep {
    /** Stara baza je preimenovana u `.pre-restore`. */
    OLD_MOVED,

    /** Nova baza je preimenovana u živu. */
    NEW_MOVED,

    /** `db_key.bin.new` je preimenovan u `db_key.bin`. */
    KEY_PROMOTED,
}

/** Šta je ostalo posle [RestoreSwap.settle]. */
enum class SettleResult {
    /** Nema nedovršenog restore-a (ili je očišćen / vraćen). */
    CLEAN,

    /**
     * `db_key.bin.new` i `.pre-restore` postoje, a živa baza je nova (zamena je stala posle preimenovanja
     * baze): proba se nova baza ključem iz `.new` ([confirmNew] ako se otvori, inače [rollback]).
     */
    NEEDS_KEY_PROBE,
}

/**
 * Redosled zamene baze i ključa otporan na pad (TECH 7.6.6, D127). Ključ i baza se ne menjaju atomski zajedno,
 * pa se prave ovim redom, a stanje na disku uvek govori šta je sledeće:
 * 1. pozivalac upisuje `db_key.bin.new` (novi ključ umotan Keystore ključem);
 * 2. [swap]: živa baza → `.pre-restore`, privremena → živa, `db_key.bin.new` → `db_key.bin`, brisanje `.pre-restore`.
 *
 * Pri sledećem startu [settle] čita stanje:
 * - nema `.new`: ostaje samo otpad (privremena baza ili stari `.pre-restore` posle uspele zamene) i briše se;
 * - `.new` bez `.pre-restore`: pad pre zamene, `.new` i privremena baza se brišu, živi fajlovi su netaknuti;
 * - `.new` + `.pre-restore`, živa baza nema: pad između dva preimenovanja, `.pre-restore` se vraća;
 * - `.new` + `.pre-restore`, živa baza postoji: nova je na mestu, ključ još nije: [SettleResult.NEEDS_KEY_PROBE].
 * Ništa od ovoga ne traži ključ osim poslednjeg slučaja, koji proba bazu ključem iz `.new` pri otključavanju.
 *
 * Dok proces sam radi restore ([markActive]), [settle] ne radi ništa: fajlovi su tada u međustanju namerno.
 */
class RestoreSwap(
    val files: RestoreFiles,
    private val afterStep: (SwapStep) -> Unit = {},
) {
    private val monitor = Any()

    @Volatile private var active = false

    /** Ovaj proces trenutno priprema ili izvršava restore: [settle] ne sme da dira njegove fajlove. */
    fun markActive(value: Boolean) {
        active = value
    }

    /** Briše privremenu bazu (i `.pre-v<n>` kopije koje je Room napravio pri migraciji) i `db_key.bin.new`. */
    fun discardPrepared() {
        synchronized(monitor) {
            deleteTemp()
            deletePendingKey()
        }
    }

    /** Briše samo `db_key.bin.new` (umotavanje ključa nije uspelo ili je odloženo); privremena baza ostaje. */
    fun discardPendingKey() {
        synchronized(monitor) { deletePendingKey() }
    }

    /**
     * Zamena (koraci 2-4): `db_key.bin.new` i privremena baza već postoje. Greška I/O pre preimenovanja ključa
     * vraća staro stanje ([rollbackInternal]) i baca izuzetak; posle preimenovanja ključa više nema nazad.
     */
    fun swap() {
        synchronized(monitor) {
            if (!files.pendingKey.isFile || !files.temp.isFile || !files.database.isFile) {
                throw IOException("Nedostaje fajl za zamenu baze")
            }
            try {
                deleteSet(files.preRestore)
                moveSet(files.database, files.preRestore)
                afterStep(SwapStep.OLD_MOVED)
                moveSet(files.temp, files.database)
                afterStep(SwapStep.NEW_MOVED)
            } catch (e: IOException) {
                rollbackInternal()
                throw e
            }
            try {
                move(files.pendingKey, files.keyFile)
            } catch (e: IOException) {
                // Ključ je još stari, pa je vraćanje stare baze ispravno stanje.
                rollbackInternal()
                throw e
            }
            afterStep(SwapStep.KEY_PROMOTED)
            deleteSet(files.preRestore)
            deleteTemp()
        }
    }

    /** Pri startu (i pre svakog otvaranja): vidi klasu. */
    fun settle(): SettleResult =
        synchronized(monitor) {
            if (active) return SettleResult.CLEAN
            val pending = files.pendingKey.isFile
            val old = files.preRestore.isFile
            val live = files.database.isFile
            when {
                pending && old && live -> return SettleResult.NEEDS_KEY_PROBE
                pending && old -> {
                    moveSet(files.preRestore, files.database)
                    deletePendingKey()
                }
                pending -> deletePendingKey()
                old && live -> deleteSet(files.preRestore)
                old -> moveSet(files.preRestore, files.database)
                else -> Unit
            }
            deleteTemp()
            deleteOrphans()
            SettleResult.CLEAN
        }

    /** Nova baza se otvorila ključem iz `.new`: ključ postaje važeći, stara baza se briše. */
    fun confirmNew() {
        synchronized(monitor) {
            move(files.pendingKey, files.keyFile)
            deleteSet(files.preRestore)
            deleteTemp()
        }
    }

    /** Nova baza se ne otvara: vraća se `.pre-restore`, a `.new` i privremeni fajlovi se brišu. */
    fun rollback() {
        synchronized(monitor) { rollbackInternal() }
    }

    private fun rollbackInternal() {
        if (files.preRestore.isFile) {
            deleteSet(files.database)
            moveSet(files.preRestore, files.database)
        }
        deletePendingKey()
        deleteTemp()
    }

    private fun deleteTemp() {
        deleteSet(files.temp)
        MigrationCopies.deleteAll(files.temp)
        File(files.temp.path + ".new").delete()
    }

    private fun deletePendingKey() {
        files.pendingKey.delete()
        File(files.pendingKey.path + ".tmp").delete()
    }

    /** Privremeni fajlovi atomskog upisa ključeva koje je pad ostavio ([dev.trening.data.security.AtomicFiles]). */
    private fun deleteOrphans() {
        File(files.keyFile.path + ".tmp").delete()
        File(files.pendingKey.path + ".tmp").delete()
    }

    /** Preimenuje [from] i njegove prateće fajlove (`-journal`, `-wal`, `-shm`) u [to]. */
    private fun moveSet(
        from: File,
        to: File,
    ) {
        for (suffix in SIBLINGS) {
            val source = File(from.path + suffix)
            if (source.exists()) move(source, File(to.path + suffix))
        }
    }

    private fun deleteSet(file: File) {
        for (suffix in SIBLINGS) File(file.path + suffix).delete()
    }

    private fun move(
        from: File,
        to: File,
    ) {
        Files.move(from.toPath(), to.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }

    private companion object {
        val SIBLINGS = listOf("", "-journal", "-wal", "-shm")
    }
}
