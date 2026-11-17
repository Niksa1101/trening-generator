package dev.trening.data.security

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/**
 * Sadržaj `db_key.bin` (TECH 6.3): ključ baze umotan Keystore ključem `trening.db.kek.v1` (AES-GCM).
 *
 * Format (v1), sve dužine fiksne:
 * ```
 * 0..3   magic "TGDK"
 * 4      verzija = 1
 * 5      dužina IV-a = 12
 * 6..17  IV (GCM nonce koji je izabrao Keystore)
 * 18..65 ciphertext = AES-GCM(dbKey 32 B) + tag 16 B
 * ```
 * GCM AAD je [AAD] (vezuje ciphertext za namenu i verziju formata).
 */
class DbKeyFile(
    val iv: ByteArray,
    val ciphertext: ByteArray,
) {
    init {
        require(iv.size == IV_SIZE) { "IV mora imati $IV_SIZE B" }
        require(ciphertext.size == CIPHERTEXT_SIZE) { "Ciphertext mora imati $CIPHERTEXT_SIZE B" }
    }

    fun encode(): ByteArray {
        val out = ByteArray(FILE_SIZE)
        MAGIC.copyInto(out, 0)
        out[MAGIC.size] = VERSION.toByte()
        out[MAGIC.size + 1] = IV_SIZE.toByte()
        iv.copyInto(out, HEADER_SIZE)
        ciphertext.copyInto(out, HEADER_SIZE + IV_SIZE)
        return out
    }

    companion object {
        val MAGIC: ByteArray = "TGDK".toByteArray(Charsets.US_ASCII)
        const val VERSION = 1
        const val IV_SIZE = 12
        const val DB_KEY_SIZE = 32
        const val TAG_SIZE = 16
        const val CIPHERTEXT_SIZE = DB_KEY_SIZE + TAG_SIZE
        const val HEADER_SIZE = 6
        const val FILE_SIZE = HEADER_SIZE + IV_SIZE + CIPHERTEXT_SIZE
        const val FILE_NAME = "db_key.bin"
        const val DIR_NAME = "keys"

        /** GCM AAD za umotavanje ključa baze. */
        val AAD: ByteArray = "trening.db.key.v1".toByteArray(Charsets.US_ASCII)

        /** Parsira sadržaj fajla; svako odstupanje od formata je [DbKeyFileCorruptException]. */
        fun decode(bytes: ByteArray): DbKeyFile {
            if (bytes.size != FILE_SIZE) throw DbKeyFileCorruptException("dužina ${bytes.size}")
            if (!bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) throw DbKeyFileCorruptException("magic")
            val version = bytes[MAGIC.size].toInt() and 0xFF
            if (version != VERSION) throw DbKeyFileCorruptException("verzija $version")
            val ivSize = bytes[MAGIC.size + 1].toInt() and 0xFF
            if (ivSize != IV_SIZE) throw DbKeyFileCorruptException("IV $ivSize")
            return DbKeyFile(
                iv = bytes.copyOfRange(HEADER_SIZE, HEADER_SIZE + IV_SIZE),
                ciphertext = bytes.copyOfRange(HEADER_SIZE + IV_SIZE, FILE_SIZE),
            )
        }
    }
}

/** `db_key.bin` postoji, ali nije u formatu [DbKeyFile] (poruka ne sadrži bajtove ključa). */
class DbKeyFileCorruptException(
    reason: String,
) : IOException("db_key.bin nije ispravan: $reason")

/**
 * Čitanje i atomski upis `db_key.bin`: privremeni fajl + `fsync` + preimenovanje + best-effort `fsync` foldera
 * (da preimenovanje preživi pad napajanja). Privremeni fajl se briše kad upis ne uspe.
 */
class DbKeyFileStore(
    val file: File,
) {
    fun exists(): Boolean = file.isFile

    /** `null` ako fajl ne postoji; [DbKeyFileCorruptException] ako je oštećen. */
    fun read(): DbKeyFile? {
        if (!file.exists()) return null
        if (file.length() > DbKeyFile.FILE_SIZE * 2L) throw DbKeyFileCorruptException("dužina ${file.length()}")
        return DbKeyFile.decode(file.readBytes())
    }

    fun write(keyFile: DbKeyFile) {
        val dir = file.parentFile ?: throw IOException("db_key.bin nema roditeljski folder")
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("folder ključeva ne može da se napravi")
        val tmp = File(dir, file.name + ".tmp")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(keyFile.encode())
                out.fd.sync()
            }
            Files.move(
                tmp.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } finally {
            // Posle uspešnog preimenovanja fajla više nema (delete je bez efekta); posle greške ne ostaje otpad.
            tmp.delete()
        }
        syncDirectory(dir)
    }

    /** `fsync` foldera; best-effort, jer neke platforme (npr. Windows JVM) ne dozvoljavaju otvaranje foldera. */
    private fun syncDirectory(dir: File) {
        try {
            FileChannel.open(dir.toPath(), StandardOpenOption.READ).use { it.force(true) }
        } catch (_: IOException) {
            // Preimenovanje je već atomsko; samo trajnost posle pada napajanja nije zagarantovana.
        } catch (_: UnsupportedOperationException) {
        }
    }

    fun delete() {
        file.delete()
    }
}
