package dev.trening.data.security

import android.app.KeyguardManager
import android.content.Context
import android.security.keystore.KeyProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * Keystore umotavanje na uređaju (TECH 10.6). Tok sa potvrdom se ne može proći bez korisnika, pa testovi
 * koriste alias bez zahteva za potvrdom ([testPolicy]); produkcijske zastavice proveravaju spec i `KeyInfo`.
 */
@RunWith(AndroidJUnit4::class)
class KeyManagerTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var dir: File
    private lateinit var testPolicy: KekPolicy
    private lateinit var manager: KeyManager

    @Before
    fun setUp() {
        dir = File(context.noBackupFilesDir, "test-keys-${UUID.randomUUID()}")
        testPolicy =
            KekPolicy(
                alias = "trening.db.kek.test.${UUID.randomUUID()}",
                userAuthenticationRequired = false,
                unlockedDeviceRequired = false,
            )
        manager = KeyManager(DbKeyFileStore(File(dir, DbKeyFile.FILE_NAME)), testPolicy)
    }

    @After
    fun tearDown() {
        manager.deleteKek()
        dir.deleteRecursively()
    }

    private fun <T> OpenResult<T>.value(): T {
        assertTrue("očekivan uspeh, a dobijeno $this", this is OpenResult.Success)
        return (this as OpenResult.Success).value
    }

    private fun wrapNewKey(): ByteArray {
        manager.createKek().value()
        val dbKey = manager.generateDbKey()
        manager.wrap(manager.encryptCipher().value(), dbKey).value()
        return dbKey
    }

    @Test
    fun umotavanjeIOdmotavanjeVracajuIstiKljuc() {
        val dbKey = wrapNewKey()
        assertTrue(manager.hasKek())
        assertTrue(manager.hasWrappedKey())
        assertEquals(DbKeyFile.FILE_SIZE.toLong(), File(dir, DbKeyFile.FILE_NAME).length())

        val unwrapped = manager.unwrap(manager.decryptCipher().value()).value()
        assertArrayEquals(dbKey, unwrapped)
        assertFalse(unwrapped.isWiped())
    }

    @Test
    fun neuspeoUpisFajlaKljucaDajeKeyFileWriteFailedBezBrisanjaPostojecegFajla() {
        manager.createKek().value()
        // Cilj upisa je neprazan folder: preimenovanje ne može da uspe, a Keystore deo prolazi.
        val target = File(dir, DbKeyFile.FILE_NAME)
        assertTrue(target.mkdirs())
        File(target, "stranac").writeBytes(ByteArray(1))
        val broken = KeyManager(DbKeyFileStore(target), testPolicy)

        val dbKey = broken.generateDbKey()
        val result = broken.wrap(broken.encryptCipher().value(), dbKey)

        assertEquals(OpenResult.Failure(DbOpenFailure.KeyFileWriteFailed), result)
        assertFalse(DbOpenFailure.KeyFileWriteFailed.needsRecovery)
        assertFalse(File(dir, DbKeyFile.FILE_NAME + ".tmp").exists())
        assertTrue(File(target, "stranac").exists())
    }

    @Test
    fun obrisanAliasDajeKeyInvalidatedBezPada() {
        wrapNewKey()
        manager.deleteKek()

        assertEquals(OpenResult.Failure(DbOpenFailure.KeyInvalidated), manager.decryptCipher())
        assertEquals(OpenResult.Failure(DbOpenFailure.KeyInvalidated), manager.encryptCipher())
    }

    @Test
    fun zamenjenKekDajeKeyFileCorrupt() {
        wrapNewKey()
        // Novi ključ pod istim aliasom: stari db_key.bin više ne prolazi GCM tag.
        manager.createKek().value()
        assertEquals(OpenResult.Failure(DbOpenFailure.KeyFileCorrupt), manager.unwrap(manager.decryptCipher().value()))
    }

    @Test
    fun nedostajeIliOstecenFajlKljuca() {
        manager.createKek().value()
        assertEquals(OpenResult.Failure(DbOpenFailure.KeyFileMissing), manager.decryptCipher())

        dir.mkdirs()
        File(dir, DbKeyFile.FILE_NAME).writeBytes(ByteArray(10))
        assertEquals(OpenResult.Failure(DbOpenFailure.KeyFileCorrupt), manager.decryptCipher())
    }

    @Test
    fun izmenjenCiphertextDajeKeyFileCorrupt() {
        wrapNewKey()
        val file = File(dir, DbKeyFile.FILE_NAME)
        val bytes = file.readBytes()
        bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 1).toByte()
        file.writeBytes(bytes)
        assertEquals(OpenResult.Failure(DbOpenFailure.KeyFileCorrupt), manager.unwrap(manager.decryptCipher().value()))
    }

    @Test
    fun produkcijskiSpecImaZastaviceIzTech63() {
        val spec = KeyManager.kekSpec(KekPolicy.PRODUCTION, strongBox = true)
        assertEquals("trening.db.kek.v1", spec.keystoreAlias)
        assertEquals(256, spec.keySize)
        assertArrayEquals(arrayOf(KeyProperties.BLOCK_MODE_GCM), spec.blockModes)
        assertArrayEquals(arrayOf(KeyProperties.ENCRYPTION_PADDING_NONE), spec.encryptionPaddings)
        assertTrue(spec.isUserAuthenticationRequired)
        assertEquals(0, spec.userAuthenticationValidityDurationSeconds)
        assertEquals(
            KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
            spec.userAuthenticationType,
        )
        assertFalse(spec.isInvalidatedByBiometricEnrollment)
        assertTrue(spec.isUnlockedDeviceRequired)
        assertTrue(spec.isStrongBoxBacked)
        assertFalse(KeyManager.kekSpec(KekPolicy.PRODUCTION, strongBox = false).isStrongBoxBacked)
    }

    /** `KeyInfo` pravog ključa sa potvrdom; ključ sa potvrdom zahteva zaključavanje ekrana na uređaju. */
    @Test
    fun produkcijskiKljucKeyInfo() {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        assumeTrue("uređaj nema zaključavanje ekrana", keyguard.isDeviceSecure)
        val production =
            KeyManager(
                DbKeyFileStore(File(dir, DbKeyFile.FILE_NAME)),
                KekPolicy.PRODUCTION.copy(alias = "trening.db.kek.keyinfo.${UUID.randomUUID()}"),
            )
        try {
            production.createKek().value()
            val info = production.kekInfo()
            assertNotNull(info)
            checkNotNull(info)
            assertTrue(info.isUserAuthenticationRequired)
            assertEquals(0, info.userAuthenticationValidityDurationSeconds)
            assertEquals(
                KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
                info.userAuthenticationType,
            )
            assertFalse(info.isInvalidatedByBiometricEnrollment)
            assertEquals(256, info.keySize)
            // KeyInfo nema getter za "unlocked device required"; zastavicu proverava spec test iznad.
            // Bez potvrde Cipher.init prolazi, ali doFinal mora da padne (svaka upotreba traži potvrdu).
            val cipher = production.encryptCipher().value()
            assertEquals(
                OpenResult.Failure(DbOpenFailure.NotAuthenticated),
                production.wrap(cipher, production.generateDbKey()),
            )
        } finally {
            production.deleteKek()
        }
    }
}
