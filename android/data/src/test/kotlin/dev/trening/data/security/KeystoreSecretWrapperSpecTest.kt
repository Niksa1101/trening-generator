package dev.trening.data.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Zastavice Keystore ključa backup lozinke (TECH 7.2): proverava se spec koji se šalje Keystore-u. */
@RunWith(RobolectricTestRunner::class)
class KeystoreSecretWrapperSpecTest {
    @Test
    fun `produkcioni alias i zastavice`() {
        val spec = KeystoreSecretWrapper.spec()
        assertEquals("trening.backup.kek.v1", spec.keystoreAlias)
        assertEquals(256, spec.keySize)
        // Bez potvrde pri upotrebi: izvoz ne sme ponovo da traži biometriju (TECH 7.4).
        assertFalse(spec.isUserAuthenticationRequired)
        assertTrue(spec.isUnlockedDeviceRequired)
        assertFalse(spec.isInvalidatedByBiometricEnrollment)
        assertTrue(spec.isRandomizedEncryptionRequired)
        assertEquals(listOf("GCM"), spec.blockModes.toList())
    }

    @Test
    fun `fajl lozinke i escrow su pored kljuca baze`() {
        assertEquals("backup_pw.bin", BackupPasswordStore.FILE_NAME)
        assertEquals("db_key_escrow.bin", DbKeyEscrow.FILE_NAME)
        assertEquals("keys", DbKeyFile.DIR_NAME)
    }
}
