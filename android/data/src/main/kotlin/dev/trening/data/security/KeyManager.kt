package dev.trening.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec

/**
 * Parametri Keystore ključa koji umotava ključ baze (KEK). [PRODUCTION] je tačno TECH 6.3 / D86.
 * Ključ bez potvrde ([userAuthenticationRequired] = `false`) postoji samo za instrumentovane testove,
 * jer emulator bez korisnika ne može da prođe `BiometricPrompt`.
 */
data class KekPolicy(
    val alias: String,
    val userAuthenticationRequired: Boolean,
    val unlockedDeviceRequired: Boolean,
    val preferStrongBox: Boolean = true,
) {
    companion object {
        const val PRODUCTION_ALIAS = "trening.db.kek.v1"

        val PRODUCTION =
            KekPolicy(
                alias = PRODUCTION_ALIAS,
                userAuthenticationRequired = true,
                unlockedDeviceRequired = true,
            )
    }
}

/**
 * Ključ baze (TECH 6.3, D86): generiše 32 B `dbKey`, pravi Keystore KEK i umotava/odmotava ključ kroz
 * [Cipher] koji T034 prosleđuje `BiometricPrompt`-u kao `CryptoObject`.
 *
 * Tok "Počni od nule": [createKek] → [encryptCipher] → potvrda → [wrap].
 * Tok otključavanja: [decryptCipher] → potvrda → [unwrap] → `DatabaseOpener.open`.
 *
 * Ključevi se nikad ne loguju; greške su [OpenResult.Failure], nikad izuzetak ka pozivaocu.
 */
class KeyManager(
    private val keyFileStore: DbKeyFileStore,
    val policy: KekPolicy = KekPolicy.PRODUCTION,
    private val random: SecureRandom = SecureRandom(),
) {
    /** Novi nasumični ključ baze (32 B). Pozivalac ga briše ([wipe]) kad završi. */
    fun generateDbKey(): ByteArray = ByteArray(DbKeyFile.DB_KEY_SIZE).also { random.nextBytes(it) }

    fun hasKek(): Boolean = runCatching { keyStore().containsAlias(policy.alias) }.getOrDefault(false)

    fun hasWrappedKey(): Boolean = keyFileStore.exists()

    /** Putanja `db_key.bin` (restore T061 odatle izvodi `db_key.bin.new`). */
    val keyFile: File get() = keyFileStore.file

    /**
     * Pravi (ili zamenjuje) KEK sa parametrima iz [policy]. StrongBox ako postoji, inače TEE.
     * Zahteva postavljeno zaključavanje ekrana kad je potvrda obavezna (`KeyguardManager.isDeviceSecure`).
     */
    fun createKek(): OpenResult<Unit> =
        try {
            if (policy.preferStrongBox) {
                try {
                    generateKek(strongBox = true)
                } catch (_: StrongBoxUnavailableException) {
                    generateKek(strongBox = false)
                }
            } else {
                generateKek(strongBox = false)
            }
            OpenResult.Success(Unit)
        } catch (e: GeneralSecurityException) {
            OpenResult.Failure(DbOpenFailures.fromKeystore(e))
        } catch (e: IllegalStateException) {
            // Npr. nema sigurnog zaključavanja ekrana: ključ sa potvrdom ne može da nastane.
            OpenResult.Failure(DbOpenFailures.fromKeystore(e))
        } catch (e: ProviderException) {
            OpenResult.Failure(DbOpenFailures.fromKeystore(e))
        }

    /** [Cipher] za umotavanje novog ključa; posle potvrde ide u [wrap]. */
    fun encryptCipher(): OpenResult<Cipher> =
        keystoreCall {
            val kek = kek() ?: return OpenResult.Failure(DbOpenFailure.KeyInvalidated)
            Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, kek) }
        }

    /**
     * Umotava [dbKey] potvrđenim [cipher]-om i atomski upisuje `db_key.bin` ([target] je `db_key.bin.new` pri
     * restore-u, T061). Ne briše [dbKey].
     */
    fun wrap(
        cipher: Cipher,
        dbKey: ByteArray,
        target: DbKeyFileStore = keyFileStore,
    ): OpenResult<Unit> {
        require(dbKey.size == DbKeyFile.DB_KEY_SIZE) { "Ključ baze mora imati ${DbKeyFile.DB_KEY_SIZE} B" }
        return keystoreCall {
            cipher.updateAAD(DbKeyFile.AAD)
            val ciphertext = cipher.doFinal(dbKey)
            val keyFile = DbKeyFile(iv = cipher.iv, ciphertext = ciphertext)
            try {
                target.write(keyFile)
            } catch (_: IOException) {
                return OpenResult.Failure(DbOpenFailure.KeyFileWriteFailed)
            }
        }
    }

    /**
     * [Cipher] za odmotavanje postojećeg `db_key.bin` ([source] je `db_key.bin.new` pri oporavku restore-a);
     * posle potvrde ide u [unwrap].
     */
    fun decryptCipher(source: DbKeyFileStore = keyFileStore): OpenResult<Cipher> {
        val keyFile =
            when (val read = readKeyFile(source)) {
                is OpenResult.Success -> read.value
                is OpenResult.Failure -> return read
            }
        return keystoreCall {
            val kek = kek() ?: return OpenResult.Failure(DbOpenFailure.KeyInvalidated)
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, kek, GCMParameterSpec(TAG_BITS, keyFile.iv))
            }
        }
    }

    /** Odmotava ključ baze potvrđenim [cipher]-om. Pozivalac predaje rezultat `DatabaseOpener.open`-u (on ga briše). */
    fun unwrap(
        cipher: Cipher,
        source: DbKeyFileStore = keyFileStore,
    ): OpenResult<ByteArray> {
        val keyFile =
            when (val read = readKeyFile(source)) {
                is OpenResult.Success -> read.value
                is OpenResult.Failure -> return read
            }
        return keystoreCall {
            cipher.updateAAD(DbKeyFile.AAD)
            val dbKey = cipher.doFinal(keyFile.ciphertext)
            if (dbKey.size != DbKeyFile.DB_KEY_SIZE) {
                dbKey.wipe()
                return OpenResult.Failure(DbOpenFailure.KeyFileCorrupt)
            }
            dbKey
        }
    }

    /** Svojstva KEK-a iz Keystore-a (za proveru zastavica u testovima i dijagnostiku); `null` ako ne postoji. */
    fun kekInfo(): KeyInfo? {
        val kek = runCatching { kek() }.getOrNull() ?: return null
        val factory = SecretKeyFactory.getInstance(kek.algorithm, ANDROID_KEYSTORE)
        return factory.getKeySpec(kek, KeyInfo::class.java) as KeyInfo
    }

    /** Briše KEK (npr. "Počni od nule", brisanje svih podataka). */
    fun deleteKek() {
        runCatching { keyStore().deleteEntry(policy.alias) }
    }

    fun deleteKeyFile() {
        keyFileStore.delete()
    }

    private fun readKeyFile(source: DbKeyFileStore): OpenResult<DbKeyFile> =
        try {
            source.read()?.let { OpenResult.Success(it) } ?: OpenResult.Failure(DbOpenFailure.KeyFileMissing)
        } catch (_: DbKeyFileCorruptException) {
            OpenResult.Failure(DbOpenFailure.KeyFileCorrupt)
        } catch (_: IOException) {
            // I/O greška pri čitanju, ne format: fajl nije dokazano oštećen, pa nema ponude brisanja.
            OpenResult.Failure(DbOpenFailure.KeyFileReadFailed)
        }

    private inline fun <T> keystoreCall(block: () -> T): OpenResult<T> =
        try {
            OpenResult.Success(block())
        } catch (e: GeneralSecurityException) {
            OpenResult.Failure(DbOpenFailures.fromKeystore(e))
        } catch (e: IllegalStateException) {
            OpenResult.Failure(DbOpenFailures.fromKeystore(e))
        } catch (e: ProviderException) {
            OpenResult.Failure(DbOpenFailures.fromKeystore(e))
        }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun kek(): SecretKey? = keyStore().getKey(policy.alias, null) as? SecretKey

    private fun generateKek(strongBox: Boolean) {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(kekSpec(policy, strongBox))
        generator.generateKey()
    }

    companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_SIZE_BITS = 256
        const val TAG_BITS = DbKeyFile.TAG_SIZE * 8

        /** Produkcijski menadžer: `noBackupFilesDir/keys/db_key.bin`, alias `trening.db.kek.v1`. */
        fun production(context: Context): KeyManager = KeyManager(DbKeyFileStore(keyFile(context)))

        fun keyFile(context: Context): File = File(keysDir(context), DbKeyFile.FILE_NAME)

        /** `noBackupFilesDir/keys/`: ovde su `db_key.bin`, escrow, `backup_pw.bin` i njihovi `.new` fajlovi. */
        fun keysDir(context: Context): File = File(context.noBackupFilesDir, DbKeyFile.DIR_NAME)

        /** Parametri KEK-a (TECH 6.3). Javno radi testa koji poredi spec sa [KeyInfo]. */
        fun kekSpec(
            policy: KekPolicy,
            strongBox: Boolean,
        ): KeyGenParameterSpec =
            KeyGenParameterSpec
                .Builder(policy.alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(KEY_SIZE_BITS)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .apply {
                    if (policy.userAuthenticationRequired) {
                        setUserAuthenticationRequired(true)
                        // 0 s: svaka upotreba traži potvrdu kroz CryptoObject.
                        setUserAuthenticationParameters(
                            0,
                            KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
                        )
                        setInvalidatedByBiometricEnrollment(false)
                    }
                    setUnlockedDeviceRequired(policy.unlockedDeviceRequired)
                    setIsStrongBoxBacked(strongBox)
                }.build()
    }
}
