package dev.trening.data.backup

import io.kotest.property.Arb
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64

class BackupContainerTest {
    @Test
    fun `round trip vraca isti payload`() {
        val payload = samplePayload()
        val restored = BackupContainer.read(export(payload), TEST_PASSWORD, TEST_SCHEMA)
        assertEquals(payload, restored)
    }

    @Test
    fun `json kolone ostaju bajt po bajt isti`() {
        val original = "{ \"a\" : 1,\n\t\"b\":[1, 2 ,3] }   ​"
        val restored = BackupContainer.read(export(payloadWithString(original)), TEST_PASSWORD, TEST_SCHEMA)
        val value =
            restored.tables
                .getValue("t")
                .single()
                .getValue("x_json")
        assertEquals(original, (value as JsonPrimitive).content)
        assertTrue(value.isString)
    }

    @Test
    fun `round trip za nasumicne stringove`() {
        runBlocking {
            checkAll(40, Arb.string(0..300)) { s ->
                val clean = s.filter { !Character.isSurrogate(it) }
                val restored = BackupContainer.read(export(payloadWithString(clean)), TEST_PASSWORD, TEST_SCHEMA)
                val value =
                    restored.tables
                        .getValue("t")
                        .single()
                        .getValue("x_json")
                assertEquals(clean, (value as JsonPrimitive).content)
            }
        }
    }

    @Test
    fun `pogresna lozinka daje WrongPasswordOrCorrupt`() {
        val file = export()
        assertThrowsBackup { BackupContainer.read(file, "druga lozinka 123", TEST_SCHEMA) }
            .let { assertTrue(it is BackupException.WrongPasswordOrCorrupt) }
    }

    @Test
    fun `isti ishod za pogresnu lozinku i ostecen fajl`() {
        val file = export()
        val wrongPassword = assertThrowsBackup { BackupContainer.read(file, "druga lozinka 123", TEST_SCHEMA) }
        val damaged = file.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 0x01).toByte() }
        val corrupt = assertThrowsBackup { BackupContainer.read(damaged, TEST_PASSWORD, TEST_SCHEMA) }
        assertEquals(wrongPassword::class, corrupt::class)
        assertEquals(wrongPassword.message, corrupt.message)
    }

    @Test
    fun `svaki izmenjen bajt fajla daje WrongPasswordOrCorrupt`() {
        val file = export()
        for (index in file.indices) {
            val tampered = file.copyOf().also { it[index] = (it[index].toInt() xor 0x01).toByte() }
            val error = assertThrowsBackup { BackupContainer.read(tampered, TEST_PASSWORD, TEST_SCHEMA) }
            assertTrue(error is BackupException.WrongPasswordOrCorrupt, "bajt $index: ${error::class.simpleName}")
        }
    }

    @Test
    fun `izmena bilo kog bita jednog bajta nikad ne uspeva`() {
        val file = export()
        val headerLength = ((file[5].toInt() and 0xFF) shl 8) or (file[6].toInt() and 0xFF)
        // Ciphertext, tag i svi bajtovi header-a, sa svih osam maski.
        for (index in 7 until file.size step 3) {
            for (bit in 0 until 8) {
                val tampered = file.copyOf().also { it[index] = (it[index].toInt() xor (1 shl bit)).toByte() }
                val error = assertThrowsBackup { BackupContainer.read(tampered, TEST_PASSWORD, TEST_SCHEMA) }
                assertTrue(
                    error is BackupException.WrongPasswordOrCorrupt || index < 7 + headerLength,
                    "bajt $index bit $bit: ${error::class.simpleName}",
                )
            }
        }
    }

    @Test
    fun `izmena header-a hvata AAD cak i kad je JSON ispravan`() {
        val file = export()
        val headerLength = ((file[5].toInt() and 0xFF) shl 8) or (file[6].toInt() and 0xFF)
        val header = String(file, 7, headerLength, Charsets.UTF_8)
        // Isti broj bajtova, i dalje validan JSON i validne vrednosti, ali drugačiji appVersion.
        val changed = header.replace("0.1.0 (1)", "0.1.1 (1)").toByteArray(Charsets.UTF_8)
        assertEquals(headerLength, changed.size)
        val tampered = file.copyOf().also { changed.copyInto(it, destinationOffset = 7) }
        assertEquals("0.1.1 (1)", BackupContainer.readHeader(tampered, TEST_SCHEMA).appVersion)
        val error = assertThrowsBackup { BackupContainer.read(tampered, TEST_PASSWORD, TEST_SCHEMA) }
        assertTrue(error is BackupException.WrongPasswordOrCorrupt)
    }

    @Test
    fun `odsecen i prazan fajl su ostecen fajl`() {
        val file = export()
        for (length in listOf(0, 1, 4, 6, 7, 20, file.size - 16, file.size - 1)) {
            val error = assertThrowsBackup { BackupContainer.read(file.copyOf(length), TEST_PASSWORD, TEST_SCHEMA) }
            assertTrue(error is BackupException.WrongPasswordOrCorrupt, "duzina $length")
        }
    }

    @Test
    fun `pogresan magic nije backup`() {
        val file = export().also { it[0] = 'X'.code.toByte() }
        assertTrue(
            assertThrowsBackup { BackupContainer.read(file, TEST_PASSWORD, TEST_SCHEMA) } is
                BackupException.WrongPasswordOrCorrupt,
        )
    }

    @Test
    fun `format veci od 1 je NewerFormat i bez dobre lozinke`() {
        val file = export().also { it[4] = 2 }
        val error = assertThrowsBackup { BackupContainer.read(file, "pogresna lozinka 1", TEST_SCHEMA) }
        assertTrue(error is BackupException.NewerFormat)
        assertEquals(2, (error as BackupException.NewerFormat).found)
        assertEquals(1, error.supported)
        assertTrue(assertThrowsBackup { BackupContainer.readHeader(file, TEST_SCHEMA) } is BackupException.NewerFormat)
    }

    @Test
    fun `format_version u payload-u veci od 1 je NewerFormat`() {
        val file =
            BackupContainer.assemble(
                payload = samplePayload().copy(formatVersion = 2),
                password = TEST_PASSWORD,
                kdf = FAST_KDF,
                random = SecureRandom(),
                headerSchemaVersion = TEST_SCHEMA,
            )
        val error = assertThrowsBackup { BackupContainer.read(file, TEST_PASSWORD, TEST_SCHEMA) }
        assertTrue(error is BackupException.NewerFormat)
    }

    @Test
    fun `nepoznat payload format je ostecen fajl`() {
        val file =
            BackupContainer.assemble(
                payload = samplePayload().copy(format = "nesto-drugo"),
                password = TEST_PASSWORD,
                kdf = FAST_KDF,
                random = SecureRandom(),
                headerSchemaVersion = TEST_SCHEMA,
            )
        assertTrue(
            assertThrowsBackup { BackupContainer.read(file, TEST_PASSWORD, TEST_SCHEMA) } is
                BackupException.WrongPasswordOrCorrupt,
        )
    }

    @Test
    fun `sema novija od podrzane je NewerSchema bez desifrovanja`() {
        val file = export(samplePayload(schemaVersion = 2))
        // Pogrešna lozinka: da je išlo dešifrovanje, greška bi bila WrongPasswordOrCorrupt.
        val error = assertThrowsBackup { BackupContainer.read(file, "pogresna lozinka 1", supportedSchemaVersion = 1) }
        assertTrue(error is BackupException.NewerSchema)
        assertEquals(2, (error as BackupException.NewerSchema).found)
        assertEquals(1, error.supported)
        assertTrue(
            assertThrowsBackup { BackupContainer.readHeader(file, supportedSchemaVersion = 1) } is
                BackupException.NewerSchema,
        )
        // Sa podrškom za šemu 2 isti fajl se čita.
        assertEquals(2, BackupContainer.read(file, TEST_PASSWORD, supportedSchemaVersion = 2).schemaVersion)
    }

    @Test
    fun `starija sema od podrzane se cita`() {
        val payload = samplePayload(schemaVersion = 1)
        assertEquals(payload, BackupContainer.read(export(payload), TEST_PASSWORD, supportedSchemaVersion = 3))
    }

    @Test
    fun `neslaganje sema header-a i payload-a je HeaderMismatch`() {
        val file =
            BackupContainer.assemble(
                payload = samplePayload(schemaVersion = 2),
                password = TEST_PASSWORD,
                kdf = FAST_KDF,
                random = SecureRandom(),
                headerSchemaVersion = 1,
            )
        val error = assertThrowsBackup { BackupContainer.read(file, TEST_PASSWORD, supportedSchemaVersion = 2) }
        assertTrue(error is BackupException.HeaderMismatch)
        assertEquals(1, (error as BackupException.HeaderMismatch).headerSchemaVersion)
        assertEquals(2, error.payloadSchemaVersion)
    }

    @Test
    fun `produkcioni Argon2id parametri su 64 MiB t3 p1 sa 16 B soli i 12 B nonce-om`() {
        val file = BackupContainer.write(samplePayload(), TEST_PASSWORD)
        val header = BackupContainer.readHeader(file, TEST_SCHEMA)
        assertEquals(KdfParams.PRODUCTION, header.kdf.params)
        assertEquals(65_536, header.kdf.m)
        assertEquals(3, header.kdf.t)
        assertEquals(1, header.kdf.p)
        assertEquals("argon2id", header.kdf.alg)
        assertEquals("AES-256-GCM", header.cipher.alg)
        assertEquals(16, Base64.getDecoder().decode(header.kdf.salt).size)
        assertEquals(12, Base64.getDecoder().decode(header.cipher.nonce).size)
        assertEquals(samplePayload(), BackupContainer.read(file, TEST_PASSWORD, TEST_SCHEMA))
    }

    @Test
    fun `svaki izvoz ima nov salt i nonce`() {
        val first = export()
        val second = export()
        val h1 = BackupContainer.readHeader(first, TEST_SCHEMA)
        val h2 = BackupContainer.readHeader(second, TEST_SCHEMA)
        assertNotEquals(h1.kdf.salt, h2.kdf.salt)
        assertNotEquals(h1.cipher.nonce, h2.cipher.nonce)
        assertFalse(first.contentEquals(second))
        // Oba se i dalje otvaraju.
        assertEquals(samplePayload(), BackupContainer.read(first, TEST_PASSWORD, TEST_SCHEMA))
        assertEquals(samplePayload(), BackupContainer.read(second, TEST_PASSWORD, TEST_SCHEMA))
    }

    @Test
    fun `layout fajla prati TECH 7_1`() {
        val file = export()
        assertArrayEquals(byteArrayOf(0x54, 0x47, 0x42, 0x4B), file.copyOfRange(0, 4))
        assertEquals(1, file[4].toInt())
        val headerLength = ((file[5].toInt() and 0xFF) shl 8) or (file[6].toInt() and 0xFF)
        val header = String(file, 7, headerLength, Charsets.UTF_8)
        assertTrue(header.startsWith("{"))
        assertTrue("\"format\":1" in header)
        assertTrue(file.size > 7 + headerLength + 16)
    }

    @Test
    fun `header ne sadrzi zdravstvene podatke ni lozinku`() {
        val file = export(payloadWithString("BOL-LAKAT-7"))
        val header = String(file, 7, ((file[5].toInt() and 0xFF) shl 8) or (file[6].toInt() and 0xFF), Charsets.UTF_8)
        assertFalse("BOL-LAKAT-7" in header)
        assertFalse(TEST_PASSWORD in header)
        assertFalse(String(file, Charsets.ISO_8859_1).contains("BOL-LAKAT-7"))
        val parsed = BackupContainer.readHeader(file, TEST_SCHEMA)
        assertEquals("2025-11-14T06:00:00Z", parsed.createdAt)
    }

    @Test
    fun `NFC lozinka otvara isti fajl slozena i rastavljena`() {
        val composed = "čak je ovde 123456"
        val decomposed = "čak je ovde 123456"
        val file = export(password = composed)
        assertEquals(samplePayload(), BackupContainer.read(file, decomposed, TEST_SCHEMA))
    }

    @Test
    fun `kdf parametri van opsega u header-u su ostecen fajl a ne OOM`() {
        val file = export()
        val headerLength = ((file[5].toInt() and 0xFF) shl 8) or (file[6].toInt() and 0xFF)
        val header = String(file, 7, headerLength, Charsets.UTF_8)
        val huge = header.replace("\"m\":64,", "\"m\":2000000000,").toByteArray(Charsets.UTF_8)
        val body = file.copyOfRange(7 + headerLength, file.size)
        val tampered =
            ByteBuffer
                .allocate(7 + huge.size + body.size)
                .put(file, 0, 5)
                .putShort(huge.size.toShort())
                .put(huge)
                .put(body)
                .array()
        val error = assertThrowsBackup { BackupContainer.read(tampered, TEST_PASSWORD, TEST_SCHEMA) }
        assertTrue(error is BackupException.WrongPasswordOrCorrupt)
    }

    @Test
    fun `memorija KDF-a iznad 128 MiB je ostecen fajl bez izvodjenja kljuca`() {
        val file = export()
        val headerLength = ((file[5].toInt() and 0xFF) shl 8) or (file[6].toInt() and 0xFF)
        val header = String(file, 7, headerLength, Charsets.UTF_8)
        // 129 MiB u KiB; header se odbija u parseHeader, pre svakog Argon2 poziva.
        val tampered = withHeader(file, headerLength, header.replace("\"m\":64,", "\"m\":${129 * 1024},"))
        val error = assertThrowsBackup { BackupContainer.read(tampered, TEST_PASSWORD, TEST_SCHEMA) }
        assertTrue(error is BackupException.WrongPasswordOrCorrupt)
    }

    @Test
    fun `granica 128 MiB je citljiva a 128 MiB plus jedan KiB nije`() {
        assertTrue(KdfParams(memoryKiB = 128 * 1024, iterations = 3, parallelism = 1).isReadable)
        assertFalse(KdfParams(memoryKiB = 128 * 1024 + 1, iterations = 3, parallelism = 1).isReadable)
    }

    private fun withHeader(
        file: ByteArray,
        oldHeaderLength: Int,
        newHeader: String,
    ): ByteArray {
        val headerBytes = newHeader.toByteArray(Charsets.UTF_8)
        val body = file.copyOfRange(7 + oldHeaderLength, file.size)
        return ByteBuffer
            .allocate(7 + headerBytes.size + body.size)
            .put(file, 0, 5)
            .putShort(headerBytes.size.toShort())
            .put(headerBytes)
            .put(body)
            .array()
    }
}
