package dev.trening.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import dev.trening.data.backup.BackupPasswordPolicy
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Umotava i odmotava male tajne (backup lozinka). Produkcija: [KeystoreSecretWrapper]; testovi: JCA ključ. */
interface SecretWrapper {
    /** `iv || ciphertext || tag`. Baca [GeneralSecurityException] ako Keystore ne radi. */
    fun wrap(
        plain: ByteArray,
        aad: ByteArray,
    ): ByteArray

    /** Obrnuto od [wrap]; pogrešan ključ, AAD ili oštećen niz baca [GeneralSecurityException]. */
    fun unwrap(
        wrapped: ByteArray,
        aad: ByteArray,
    ): ByteArray
}

/**
 * Keystore ključ `trening.backup.kek.v1` (TECH 7.2): AES-256-GCM bez potvrde pri upotrebi, samo
 * `setUnlockedDeviceRequired(true)` i `setInvalidatedByBiometricEnrollment(false)`. Backup lozinka se koristi
 * samo unutar otvorene sesije (izvoz ne sme ponovo da traži biometriju, TECH 7.4), pa potvrda nije potrebna.
 */
class KeystoreSecretWrapper(
    private val alias: String = ALIAS,
    private val unlockedDeviceRequired: Boolean = true,
) : SecretWrapper {
    override fun wrap(
        plain: ByteArray,
        aad: ByteArray,
    ): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keyOrCreate())
        cipher.updateAAD(aad)
        return cipher.iv + cipher.doFinal(plain)
    }

    override fun unwrap(
        wrapped: ByteArray,
        aad: ByteArray,
    ): ByteArray {
        if (wrapped.size <= IV_SIZE) throw GeneralSecurityException("kratak umotan niz")
        val key = existingKey() ?: throw GeneralSecurityException("ključ ne postoji")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, wrapped, 0, IV_SIZE))
        cipher.updateAAD(aad)
        return cipher.doFinal(wrapped, IV_SIZE, wrapped.size - IV_SIZE)
    }

    /** Briše ključ (brisanje svih podataka). */
    fun delete() {
        runCatching { keyStore().deleteEntry(alias) }
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(KeyManager.ANDROID_KEYSTORE).apply { load(null) }

    private fun existingKey(): SecretKey? = keyStore().getKey(alias, null) as? SecretKey

    private fun keyOrCreate(): SecretKey {
        existingKey()?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KeyManager.ANDROID_KEYSTORE)
        generator.init(spec(alias, unlockedDeviceRequired))
        return generator.generateKey()
    }

    companion object {
        const val ALIAS = "trening.backup.kek.v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_SIZE = 12
        private const val TAG_BITS = 128

        /** Parametri ključa (TECH 7.2). Javno radi testa zastavica. */
        fun spec(
            alias: String = ALIAS,
            unlockedDeviceRequired: Boolean = true,
        ): KeyGenParameterSpec =
            KeyGenParameterSpec
                .Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setUserAuthenticationRequired(false)
                .setUnlockedDeviceRequired(unlockedDeviceRequired)
                .setInvalidatedByBiometricEnrollment(false)
                .build()
    }
}

/** Ishod čitanja sačuvane backup lozinke. */
sealed interface PasswordRead {
    /** Lozinka je postavljena. Tekst nikad ne ulazi u `toString`, da ne procuri u log. */
    class Present(
        val password: String,
    ) : PasswordRead {
        override fun toString(): String = "Present(***)"
    }

    /** Lozinka nikad nije postavljena (ili je obrisana). */
    data object Missing : PasswordRead

    /** Keystore će dozvoliti čitanje posle otključavanja uređaja. */
    data object DeviceLocked : PasswordRead

    /** Fajl postoji, ali se ne otvara (Keystore ključ nestao, oštećen fajl): lozinku treba postaviti ponovo. */
    data object Unreadable : PasswordRead
}

/**
 * Backup lozinka za automatski izvoz (PRD F12.6, TECH 7.2): umotana Keystore ključem u
 * `noBackupFilesDir/keys/backup_pw.bin`. Format v1: `"TGBP" | verzija 1 | iv 12 B | ciphertext + tag`, AAD
 * [AAD]. Lozinka se nikad ne prikazuje ni loguje. Pravila (najmanje 12 znakova, dvaput) proverava
 * [BackupPasswordPolicy]; ovde se samo čuva već prihvaćena lozinka. Escrow (`db_key_escrow.bin`) pravi
 * [DbKeyEscrow] u istom koraku (use case u `:app`).
 */
class BackupPasswordStore(
    val file: File,
    private val wrapper: SecretWrapper,
) {
    fun exists(): Boolean = file.isFile

    /** Umotava i atomski upisuje [password] (NFC). Baca [IOException] ili [GeneralSecurityException]. */
    fun set(password: String) {
        val bytes = BackupPasswordPolicy.normalize(password).toByteArray(Charsets.UTF_8)
        try {
            val wrapped = wrapper.wrap(bytes, AAD)
            AtomicFiles.write(file, MAGIC + byteArrayOf(VERSION.toByte()) + wrapped)
        } finally {
            bytes.wipe()
        }
    }

    fun read(): PasswordRead {
        if (!file.exists()) return PasswordRead.Missing
        return try {
            if (file.length() > MAX_FILE_SIZE) return PasswordRead.Unreadable
            val raw = file.readBytes()
            val prefix = MAGIC.size + 1
            if (raw.size <= prefix || !raw.copyOfRange(0, MAGIC.size).contentEquals(MAGIC) ||
                raw[MAGIC.size].toInt() != VERSION
            ) {
                return PasswordRead.Unreadable
            }
            val plain = wrapper.unwrap(raw.copyOfRange(prefix, raw.size), AAD)
            try {
                PasswordRead.Present(String(plain, Charsets.UTF_8))
            } finally {
                plain.wipe()
            }
        } catch (_: IOException) {
            PasswordRead.Unreadable
        } catch (_: UserNotAuthenticatedException) {
            PasswordRead.DeviceLocked
        } catch (_: GeneralSecurityException) {
            PasswordRead.Unreadable
        } catch (_: ProviderException) {
            PasswordRead.Unreadable
        } catch (_: IllegalStateException) {
            PasswordRead.Unreadable
        }
    }

    /** Sirovi bajtovi fajla (za vraćanje prethodne lozinke ako promena ne uspe); `null` ako ne postoji. */
    fun snapshotBytes(): ByteArray? = if (file.isFile) file.readBytes() else null

    /** Vraća fajl na stanje iz [snapshotBytes] (`null` = nije postojao). */
    fun restoreBytes(bytes: ByteArray?) {
        if (bytes == null) file.delete() else AtomicFiles.write(file, bytes)
    }

    fun delete() {
        file.delete()
    }

    companion object {
        const val FILE_NAME = "backup_pw.bin"
        private const val VERSION = 1
        private const val MAX_FILE_SIZE = 4096L
        private val MAGIC: ByteArray = "TGBP".toByteArray(Charsets.US_ASCII)
        val AAD: ByteArray = "trening.backup.pw.v1".toByteArray(Charsets.US_ASCII)

        /** `noBackupFilesDir/keys/backup_pw.bin`, pored `db_key.bin`. */
        fun production(context: Context): BackupPasswordStore =
            BackupPasswordStore(
                File(File(context.noBackupFilesDir, DbKeyFile.DIR_NAME), FILE_NAME),
                KeystoreSecretWrapper(),
            )
    }
}
