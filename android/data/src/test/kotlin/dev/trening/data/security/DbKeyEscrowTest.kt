package dev.trening.data.security

import dev.trening.data.backup.BackupException
import dev.trening.data.backup.KdfParams
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.security.SecureRandom

class DbKeyEscrowTest {
    private val fast = KdfParams(memoryKiB = 64, iterations = 1, parallelism = 1)
    private val password = "tačna konjska baterija"
    private val dbKey = ByteArray(32) { (it * 7 + 3).toByte() }

    private fun create(
        pw: String = password,
        key: ByteArray = dbKey,
    ): ByteArray = DbKeyEscrow.create(pw, key, fast, SecureRandom())

    @Test
    fun `escrow otvara kljuc baze tacnom lozinkom`() {
        val escrow = create()
        assertEquals(DbKeyEscrow.FILE_SIZE, escrow.size)
        assertEquals(87, escrow.size)
        assertArrayEquals(dbKey, DbKeyEscrow.open(escrow, password))
    }

    @Test
    fun `pogresna lozinka ne otvara escrow`() {
        val escrow = create()
        assertThrows(
            BackupException.WrongPasswordOrCorrupt::class.java,
        ) { DbKeyEscrow.open(escrow, "druga lozinka ovde") }
        assertThrows(BackupException.WrongPasswordOrCorrupt::class.java) { DbKeyEscrow.open(escrow, "") }
    }

    @Test
    fun `lozinka je NFC, slozena i rastavljena varijanta otvaraju isti escrow`() {
        val composed = "šifra za backup ćevap"
        val decomposed = java.text.Normalizer.normalize(composed, java.text.Normalizer.Form.NFD)
        assertFalse(composed == decomposed)
        assertArrayEquals(dbKey, DbKeyEscrow.open(create(composed), decomposed))
    }

    @Test
    fun `svaka izmena bajta se hvata`() {
        val escrow = create()
        for (i in escrow.indices) {
            val tampered = escrow.copyOf().also { it[i] = (it[i].toInt() xor 0x01).toByte() }
            assertThrows(
                BackupException.WrongPasswordOrCorrupt::class.java,
                { DbKeyEscrow.open(tampered, password) },
                "bajt $i",
            )
        }
    }

    @Test
    fun `pogresna duzina i skracen fajl su ostecenje`() {
        val escrow = create()
        for (size in listOf(0, 10, escrow.size - 1)) {
            assertThrows(
                BackupException.WrongPasswordOrCorrupt::class.java,
            ) { DbKeyEscrow.open(escrow.copyOf(size), password) }
        }
        assertThrows(
            BackupException.WrongPasswordOrCorrupt::class.java,
        ) { DbKeyEscrow.open(escrow + byteArrayOf(0), password) }
    }

    @Test
    fun `kdf parametri van opsega u fajlu su ostecenje`() {
        val escrow = create()
        // m na 1 GiB: izmenjen fajl ne sme da traži proizvoljno mnogo memorije (D114).
        val huge = escrow.copyOf()
        huge[5] = 0x00
        huge[6] = 0x10
        huge[7] = 0x00
        huge[8] = 0x00
        assertThrows(BackupException.WrongPasswordOrCorrupt::class.java) { DbKeyEscrow.open(huge, password) }
    }

    @Test
    fun `svako pravljenje ima novu so i nonce`() {
        val a = create()
        val b = create()
        assertFalse(a.contentEquals(b))
        assertFalse(a.copyOfRange(11, 39).contentEquals(b.copyOfRange(11, 39)))
    }

    @Test
    fun `produkcioni parametri su 64 MiB, t 3, p 1 i fajl ih nosi`() {
        val escrow = DbKeyEscrow.create(password, dbKey)
        assertEquals(
            65_536,
            java.nio.ByteBuffer
                .wrap(escrow, 5, 4)
                .int,
        )
        assertEquals(3, escrow[9].toInt())
        assertEquals(1, escrow[10].toInt())
        assertArrayEquals(dbKey, DbKeyEscrow.open(escrow, password))
    }

    @Test
    fun `ulazni kljuc se ne menja i mora imati 32 bajta`() {
        val copy = dbKey.copyOf()
        create(key = copy)
        assertArrayEquals(dbKey, copy)
        assertThrows(IllegalArgumentException::class.java) { create(key = ByteArray(16)) }
    }

    @Test
    fun `store pise atomski, cita i brise`(
        @TempDir dir: File,
    ) {
        val store = DbKeyEscrowStore(File(File(dir, "keys"), DbKeyEscrow.FILE_NAME))
        assertFalse(store.exists())
        assertNull(store.read())
        val first = create()
        store.write(first)
        assertTrue(store.exists())
        assertArrayEquals(first, store.read())
        val second = create("nova lozinka za backup")
        store.write(second)
        assertArrayEquals(second, store.read())
        assertEquals(listOf(DbKeyEscrow.FILE_NAME), File(dir, "keys").list()?.toList())
        store.delete()
        assertFalse(store.exists())
    }

    @Test
    fun `store je pored db_key bin`(
        @TempDir dir: File,
    ) {
        val store = DbKeyEscrowStore.forDbKeyFile(File(File(dir, "keys"), DbKeyFile.FILE_NAME))
        assertEquals("db_key_escrow.bin", store.file.name)
        assertEquals("keys", store.file.parentFile?.name)
    }
}
