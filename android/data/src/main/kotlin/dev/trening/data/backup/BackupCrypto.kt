package dev.trening.data.backup

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Argon2id (Bouncy Castle, čista Java) i AES-256-GCM (JCA). Lozinka se ne čuva ni ne loguje. */
internal object BackupCrypto {
    private const val TAG_BITS = BackupFormat.TAG_BYTES * 8
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    /** Izvodi 32 B ključ. Pozivalac je dužan da ga obriše (`fill(0)`) kad završi. */
    fun deriveKey(
        passwordBytes: ByteArray,
        salt: ByteArray,
        params: KdfParams,
    ): ByteArray {
        val argon =
            Argon2Parameters
                .Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withIterations(params.iterations)
                .withMemoryAsKB(params.memoryKiB)
                .withParallelism(params.parallelism)
                .withSalt(salt)
                .build()
        val generator = Argon2BytesGenerator()
        generator.init(argon)
        val key = ByteArray(BackupFormat.KEY_BYTES)
        generator.generateBytes(passwordBytes, key, 0, key.size)
        return key
    }

    /** Vraća ciphertext sa nalepljenim GCM tagom (16 B). */
    fun encrypt(
        key: ByteArray,
        nonce: ByteArray,
        aad: ByteArray,
        plaintext: ByteArray,
    ): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad)
        return cipher.doFinal(plaintext)
    }

    /**
     * `ciphertext || tag` (bajtovi `input[offset, offset + length)`) u plaintext, bez kopije ulaza;
     * pogrešan ključ, AAD ili bajt daju [BackupException.WrongPasswordOrCorrupt].
     */
    fun decrypt(
        key: ByteArray,
        nonce: ByteArray,
        aad: ByteArray,
        input: ByteArray,
        offset: Int = 0,
        length: Int = input.size - offset,
    ): ByteArray =
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(aad)
            cipher.doFinal(input, offset, length)
        } catch (_: GeneralSecurityException) {
            throw BackupException.WrongPasswordOrCorrupt()
        }
}
