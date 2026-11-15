package dev.trening.data.backup

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Interop vektori: izračunati nezavisnom implementacijom (argon2-cffi / libargon2, Argon2id v1.3). */
class BackupCryptoTest {
    private val salt = ByteArray(16) { it.toByte() }

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    @Test
    fun `Argon2id sa produkcionim parametrima se poklapa sa referentnom implementacijom`() {
        val key = BackupCrypto.deriveKey(BackupPasswordPolicy.toKeyBytes(TEST_PASSWORD), salt, KdfParams.PRODUCTION)
        assertEquals("b079f94743148793cd9d904b2905cf62a4869893b4adf3874156cd04416b2611", hex(key))
    }

    @Test
    fun `Argon2id sa brzim parametrima se poklapa sa referentnom implementacijom`() {
        val key = BackupCrypto.deriveKey(BackupPasswordPolicy.toKeyBytes(TEST_PASSWORD), salt, FAST_KDF)
        assertEquals("1bc9f382df579f7a2fd2a158e449e887e8c6a8c0f4b6db7d497a83859af29210", hex(key))
    }

    @Test
    fun `GCM tag je 16 B i AAD je autentifikovan`() {
        val key = ByteArray(32) { 7 }
        val nonce = ByteArray(12) { 3 }
        val sealed = BackupCrypto.encrypt(key, nonce, byteArrayOf(1, 2, 3), byteArrayOf(9, 9, 9, 9))
        assertEquals(4 + 16, sealed.size)
        assertEquals(listOf<Byte>(9, 9, 9, 9), BackupCrypto.decrypt(key, nonce, byteArrayOf(1, 2, 3), sealed).toList())
        val error =
            try {
                BackupCrypto.decrypt(key, nonce, byteArrayOf(1, 2, 4), sealed)
                null
            } catch (e: BackupException) {
                e
            }
        assertTrue(error is BackupException.WrongPasswordOrCorrupt)
    }

    @Test
    fun `KDF opseg odbija ekstreme`() {
        assertTrue(KdfParams.PRODUCTION.isReadable)
        assertTrue(!KdfParams(memoryKiB = 7, iterations = 1, parallelism = 1).isReadable)
        assertTrue(!KdfParams(memoryKiB = 2_000_000, iterations = 3, parallelism = 1).isReadable)
        assertTrue(!KdfParams(memoryKiB = 65_536, iterations = 0, parallelism = 1).isReadable)
        assertTrue(!KdfParams(memoryKiB = 65_536, iterations = 3, parallelism = 0).isReadable)
    }
}
