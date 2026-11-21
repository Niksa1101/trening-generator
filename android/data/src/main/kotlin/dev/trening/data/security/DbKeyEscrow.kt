package dev.trening.data.security

import dev.trening.data.backup.BackupCrypto
import dev.trening.data.backup.BackupException
import dev.trening.data.backup.BackupFormat
import dev.trening.data.backup.BackupPasswordPolicy
import dev.trening.data.backup.KdfParams
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.security.SecureRandom

/**
 * `db_key_escrow.bin` (TECH 6.3, 6.4): `AES-GCM(Argon2id(backup lozinka, so), dbKey)`. Služi samo da backup
 * lozinka otvori **lokalni** ključ baze kad Keystore ključ nestane (`KljucNevazi`, T070); lozinka se i dalje ne
 * može povratiti. Format v1, fiksne dužine:
 * ```
 * 0..3   magic "TGEK"
 * 4      verzija = 1
 * 5..8   Argon2id m (KiB), u32 BE
 * 9      t
 * 10     p
 * 11..26 so (16 B)
 * 27..38 nonce (12 B)
 * 39..86 ciphertext = AES-GCM(dbKey 32 B) + tag 16 B
 * ```
 * GCM AAD je prvih 39 bajtova (parametri i so) plus [AAD_SUFFIX]. KDF parametri su u fajlu, pa se mogu
 * pojačati bez preloma starih fajlova; pri čitanju važe iste granice kao za backup ([KdfParams.isReadable]).
 */
object DbKeyEscrow {
    const val FILE_NAME = "db_key_escrow.bin"
    const val VERSION = 1
    const val HEADER_SIZE = 39
    const val FILE_SIZE = HEADER_SIZE + DbKeyFile.DB_KEY_SIZE + DbKeyFile.TAG_SIZE

    private val MAGIC: ByteArray = "TGEK".toByteArray(Charsets.US_ASCII)
    private val AAD_SUFFIX: ByteArray = "trening.db.escrow.v1".toByteArray(Charsets.US_ASCII)

    /**
     * Pravi sadržaj fajla. Argon2id traje sekundu ili više: ne zvati na glavnoj niti. [dbKey] se ne briše ovde
     * (to radi pozivalac, [useAndWipe]).
     */
    fun create(
        password: String,
        dbKey: ByteArray,
        kdf: KdfParams = KdfParams.PRODUCTION,
        random: SecureRandom = SecureRandom(),
    ): ByteArray {
        require(dbKey.size == DbKeyFile.DB_KEY_SIZE) { "Ključ baze mora imati ${DbKeyFile.DB_KEY_SIZE} B" }
        require(kdf.isReadable) { "KDF parametri van dozvoljenog opsega" }
        val salt = ByteArray(BackupFormat.SALT_BYTES).also(random::nextBytes)
        val nonce = ByteArray(BackupFormat.NONCE_BYTES).also(random::nextBytes)
        val header =
            ByteBuffer
                .allocate(HEADER_SIZE)
                .put(MAGIC)
                .put(VERSION.toByte())
                .putInt(kdf.memoryKiB)
                .put(kdf.iterations.toByte())
                .put(kdf.parallelism.toByte())
                .put(salt)
                .put(nonce)
                .array()
        val key = deriveKey(password, salt, kdf)
        val sealed =
            try {
                BackupCrypto.encrypt(key, nonce, aad(header), dbKey)
            } finally {
                key.wipe()
            }
        return header + sealed
    }

    /**
     * Otvara escrow lozinkom i vraća ključ baze (pozivalac ga briše). Pogrešna lozinka i oštećen fajl su isti
     * ishod: [BackupException.WrongPasswordOrCorrupt].
     */
    fun open(
        bytes: ByteArray,
        password: String,
    ): ByteArray {
        if (bytes.size != FILE_SIZE) throw BackupException.WrongPasswordOrCorrupt()
        val buffer = ByteBuffer.wrap(bytes)
        val magic = ByteArray(MAGIC.size).also(buffer::get)
        if (!magic.contentEquals(MAGIC) ||
            buffer.get().toInt() != VERSION
        ) {
            throw BackupException.WrongPasswordOrCorrupt()
        }
        val kdf = KdfParams(buffer.getInt(), buffer.get().toInt() and 0xFF, buffer.get().toInt() and 0xFF)
        if (!kdf.isReadable) throw BackupException.WrongPasswordOrCorrupt()
        val salt = ByteArray(BackupFormat.SALT_BYTES).also(buffer::get)
        val nonce = ByteArray(BackupFormat.NONCE_BYTES).also(buffer::get)
        val key =
            try {
                deriveKey(password, salt, kdf)
            } catch (_: OutOfMemoryError) {
                throw BackupException.WrongPasswordOrCorrupt()
            }
        val dbKey =
            try {
                BackupCrypto.decrypt(
                    key,
                    nonce,
                    aad(bytes.copyOfRange(0, HEADER_SIZE)),
                    bytes,
                    HEADER_SIZE,
                    bytes.size - HEADER_SIZE,
                )
            } finally {
                key.wipe()
            }
        if (dbKey.size != DbKeyFile.DB_KEY_SIZE) {
            dbKey.wipe()
            throw BackupException.WrongPasswordOrCorrupt()
        }
        return dbKey
    }

    private fun aad(header: ByteArray): ByteArray = header + AAD_SUFFIX

    private fun deriveKey(
        password: String,
        salt: ByteArray,
        kdf: KdfParams,
    ): ByteArray {
        val passwordBytes = BackupPasswordPolicy.toKeyBytes(password)
        return try {
            BackupCrypto.deriveKey(passwordBytes, salt, kdf)
        } finally {
            passwordBytes.wipe()
        }
    }
}

/** Čitanje i atomski upis `db_key_escrow.bin` ([AtomicFiles]); sadržaj pravi [DbKeyEscrow]. */
class DbKeyEscrowStore(
    val file: File,
) {
    fun exists(): Boolean = file.isFile

    /** `null` ako fajl ne postoji. */
    fun read(): ByteArray? {
        if (!file.exists()) return null
        if (file.length() > DbKeyEscrow.FILE_SIZE * 2L) throw IOException("escrow ima neočekivanu dužinu")
        return file.readBytes()
    }

    fun write(bytes: ByteArray) {
        AtomicFiles.write(file, bytes)
    }

    fun delete() {
        file.delete()
    }

    companion object {
        /** `noBackupFilesDir/keys/db_key_escrow.bin`, pored `db_key.bin`. */
        fun forDbKeyFile(dbKeyFile: File): DbKeyEscrowStore =
            DbKeyEscrowStore(File(dbKeyFile.parentFile, DbKeyEscrow.FILE_NAME))
    }
}
