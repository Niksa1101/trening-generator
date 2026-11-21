package dev.trening.data.security

import android.security.keystore.UserNotAuthenticatedException
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** JCA ključ umesto Keystore-a: isti oblik `iv || ciphertext`, bez Androida. */
internal class JcaSecretWrapper(
    private val key: ByteArray = ByteArray(32).also(SecureRandom()::nextBytes),
    var broken: Boolean = false,
) : SecretWrapper {
    override fun wrap(
        plain: ByteArray,
        aad: ByteArray,
    ): ByteArray {
        if (broken) throw GeneralSecurityException("keystore nedostupan")
        val iv = ByteArray(12).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        return iv + cipher.doFinal(plain)
    }

    override fun unwrap(
        wrapped: ByteArray,
        aad: ByteArray,
    ): ByteArray {
        if (broken) throw GeneralSecurityException("keystore nedostupan")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, wrapped, 0, 12))
        cipher.updateAAD(aad)
        return cipher.doFinal(wrapped, 12, wrapped.size - 12)
    }
}

class BackupPasswordStoreTest {
    private val password = "tačna konjska baterija"

    private fun store(
        dir: File,
        wrapper: SecretWrapper = JcaSecretWrapper(),
    ) = BackupPasswordStore(File(File(dir, "keys"), BackupPasswordStore.FILE_NAME), wrapper)

    @Test
    fun `cuva umotanu lozinku i vraca je`(
        @TempDir dir: File,
    ) {
        val store = store(dir)
        assertEquals(PasswordRead.Missing, store.read())
        store.set(password)
        assertTrue(store.exists())
        assertEquals(password, (store.read() as PasswordRead.Present).password)
    }

    @Test
    fun `lozinka nije u fajlu u cistom obliku`(
        @TempDir dir: File,
    ) {
        val store = store(dir)
        store.set(password)
        val raw = store.file.readBytes()
        assertFalse(String(raw, Charsets.ISO_8859_1).contains("konjska"))
        assertFalse(String(raw, Charsets.UTF_8).contains(password))
        assertEquals("TGBP", String(raw, 0, 4, Charsets.US_ASCII))
    }

    @Test
    fun `promena zamenjuje lozinku, a toString ne otkriva tekst`(
        @TempDir dir: File,
    ) {
        val store = store(dir)
        store.set(password)
        store.set("potpuno nova lozinka")
        val read = store.read() as PasswordRead.Present
        assertEquals("potpuno nova lozinka", read.password)
        assertFalse(read.toString().contains("nova"))
        assertEquals(
            listOf(BackupPasswordStore.FILE_NAME),
            store.file.parentFile
                ?.list()
                ?.toList(),
        )
    }

    @Test
    fun `lozinka se cuva NFC normalizovana`(
        @TempDir dir: File,
    ) {
        val store = store(dir)
        val decomposed = java.text.Normalizer.normalize("šifra za backup ćevap", java.text.Normalizer.Form.NFD)
        store.set(decomposed)
        assertEquals("šifra za backup ćevap", (store.read() as PasswordRead.Present).password)
    }

    @Test
    fun `nestao kljuc ili ostecen fajl daju Unreadable, ne izuzetak`(
        @TempDir dir: File,
    ) {
        val written = store(dir, JcaSecretWrapper(key = ByteArray(32) { 1 }))
        written.set(password)
        // Drugi ključ (Keystore ključ je nestao ili je zamenjen).
        assertEquals(PasswordRead.Unreadable, store(dir, JcaSecretWrapper(key = ByteArray(32) { 2 })).read())
        // Oštećen fajl.
        val raw = written.file.readBytes()
        written.file.writeBytes(raw.copyOf(raw.size - 3))
        assertEquals(PasswordRead.Unreadable, written.read())
        written.file.writeBytes(byteArrayOf(1, 2, 3))
        assertEquals(PasswordRead.Unreadable, written.read())
    }

    @Test
    fun `keystore greska pri upisu ne ostavlja fajl`(
        @TempDir dir: File,
    ) {
        val wrapper = JcaSecretWrapper(broken = true)
        val store = store(dir, wrapper)
        val e = runCatching { store.set(password) }.exceptionOrNull()
        assertTrue(e is GeneralSecurityException)
        assertFalse(store.exists())
    }

    @Test
    fun `snimak i vracanje prethodnog stanja`(
        @TempDir dir: File,
    ) {
        val store = store(dir)
        assertNull(store.snapshotBytes())
        store.set(password)
        val before = store.snapshotBytes()
        store.set("potpuno nova lozinka")
        store.restoreBytes(before)
        assertEquals(password, (store.read() as PasswordRead.Present).password)
        store.restoreBytes(null)
        assertFalse(store.exists())
        assertArrayEquals(null, store.snapshotBytes())
    }

    @Test
    fun `brisanje uklanja fajl`(
        @TempDir dir: File,
    ) {
        val store = store(dir)
        store.set(password)
        store.delete()
        assertEquals(PasswordRead.Missing, store.read())
    }
}

@RunWith(RobolectricTestRunner::class)
class BackupPasswordStoreDeviceLockedTest {
    @get:org.junit.Rule
    val folder = TemporaryFolder()

    @org.junit.Test
    fun zakljucanUredjajDajeDeviceLocked() {
        val jca = JcaSecretWrapper()
        val wrapper =
            object : SecretWrapper by jca {
                override fun unwrap(
                    wrapped: ByteArray,
                    aad: ByteArray,
                ): ByteArray = throw UserNotAuthenticatedException()
            }
        val store = BackupPasswordStore(File(folder.root, BackupPasswordStore.FILE_NAME), wrapper)
        store.set("tačna konjska baterija")

        assertEquals(PasswordRead.DeviceLocked, store.read())
    }
}
