package dev.trening.data.security

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException

class DbKeyFileTest {
    private val iv = ByteArray(DbKeyFile.IV_SIZE) { (it + 1).toByte() }
    private val ciphertext = ByteArray(DbKeyFile.CIPHERTEXT_SIZE) { (0xA0 + it).toByte() }

    @Test
    fun `format v1 ima fiksan raspored bajtova`() {
        val bytes = DbKeyFile(iv, ciphertext).encode()
        assertEquals(66, bytes.size)
        assertArrayEquals("TGDK".toByteArray(Charsets.US_ASCII), bytes.copyOfRange(0, 4))
        assertEquals(1, bytes[4].toInt())
        assertEquals(12, bytes[5].toInt())
        assertArrayEquals(iv, bytes.copyOfRange(6, 18))
        assertArrayEquals(ciphertext, bytes.copyOfRange(18, 66))
    }

    @Test
    fun `decode vraca isti IV i ciphertext`() {
        val decoded = DbKeyFile.decode(DbKeyFile(iv, ciphertext).encode())
        assertArrayEquals(iv, decoded.iv)
        assertArrayEquals(ciphertext, decoded.ciphertext)
    }

    @Test
    fun `pogresna duzina, magic, verzija ili IV su ostecen fajl`() {
        val good = DbKeyFile(iv, ciphertext).encode()
        val cases =
            listOf(
                good.copyOf(good.size - 1),
                good + 0,
                ByteArray(0),
                good.copyOf().also { it[0] = 'X'.code.toByte() },
                good.copyOf().also { it[4] = 2 },
                good.copyOf().also { it[5] = 16 },
            )
        cases.forEach { bytes ->
            assertThrows(DbKeyFileCorruptException::class.java) { DbKeyFile.decode(bytes) }
        }
    }

    @Test
    fun `konstruktor odbija pogresne duzine`() {
        assertThrows(IllegalArgumentException::class.java) { DbKeyFile(ByteArray(16), ciphertext) }
        assertThrows(IllegalArgumentException::class.java) { DbKeyFile(iv, ByteArray(32)) }
    }

    @Test
    fun `store pise atomski, cita i brise`(
        @TempDir dir: File,
    ) {
        val store = DbKeyFileStore(File(File(dir, "keys"), "db_key.bin"))
        assertFalse(store.exists())
        assertNull(store.read())

        store.write(DbKeyFile(iv, ciphertext))
        assertTrue(store.exists())
        assertFalse(File(dir, "keys/db_key.bin.tmp").exists())
        val read = store.read()
        assertArrayEquals(ciphertext, read?.ciphertext)

        // Drugi upis zamenjuje prvi.
        val other = ByteArray(DbKeyFile.CIPHERTEXT_SIZE) { 7 }
        store.write(DbKeyFile(iv, other))
        assertArrayEquals(other, store.read()?.ciphertext)

        store.delete()
        assertFalse(store.exists())
    }

    @Test
    fun `store prijavljuje ostecen fajl`(
        @TempDir dir: File,
    ) {
        val file = File(dir, "db_key.bin")
        file.writeBytes(ByteArray(10))
        assertThrows(DbKeyFileCorruptException::class.java) { DbKeyFileStore(file).read() }
    }

    @Test
    fun `neuspeo upis ne ostavlja privremeni fajl ni menja postojeci`(
        @TempDir dir: File,
    ) {
        // Cilj je neprazan folder: preimenovanje ne može da uspe (I/O greška), ali privremeni fajl nastaje.
        val file = File(dir, "db_key.bin")
        assertTrue(file.mkdir())
        File(file, "stranac").writeBytes(ByteArray(1))

        assertThrows(IOException::class.java) { DbKeyFileStore(file).write(DbKeyFile(iv, ciphertext)) }

        assertFalse(File(dir, "db_key.bin.tmp").exists())
        assertTrue(File(file, "stranac").exists())
    }

    @Test
    fun `upis uspeva i kad se folder ne moze fsync-ovati`(
        @TempDir dir: File,
    ) {
        // Na Windows JVM-u otvaranje foldera baca IOException; best-effort fsync ga mora ignorisati.
        val store = DbKeyFileStore(File(dir, "db_key.bin"))
        store.write(DbKeyFile(iv, ciphertext))
        assertArrayEquals(ciphertext, store.read()?.ciphertext)
        assertFalse(File(dir, "db_key.bin.tmp").exists())
    }
}
