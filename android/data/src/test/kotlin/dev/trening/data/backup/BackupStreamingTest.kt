package dev.trening.data.backup

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.time.Instant

/** Tok pisanja i provere `.tgbak` (T053): isti format kao [BackupContainer.write], bez celog fajla u memoriji. */
class BackupStreamingTest {
    private fun streamed(
        payload: BackupPayload = samplePayload(),
        password: String = TEST_PASSWORD,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        BackupContainer.writeTo(out, payload, password, FAST_KDF, SecureRandom())
        return out.toByteArray()
    }

    @Test
    fun `tok daje fajl koji read vraca bajt po bajt isti`() {
        val payload = samplePayload()
        val back = BackupContainer.read(streamed(payload), TEST_PASSWORD, TEST_SCHEMA)
        assertEquals(payload, back)
        val schedule =
            back.tables
                .getValue("training_profile")
                .single()
                .getValue("schedule_json")
        assertEquals(
            payload.tables
                .getValue("training_profile")
                .single()
                .getValue("schedule_json"),
            schedule,
        )
    }

    @Test
    fun `json kolone ostaju bajt-identicne kroz tok`() {
        val awkward = "{ \"a\" :  [1,\n2 ],\t\"b\":\"\\u00e9 šđ 💪\" } "
        val back = BackupContainer.read(streamed(payloadWithString(awkward)), TEST_PASSWORD, TEST_SCHEMA)
        assertEquals(
            awkward,
            back.tables
                .getValue("t")
                .single()
                .getValue("x_json")
                .let { (it as JsonPrimitive).content },
        )
    }

    @Test
    fun `prazne tabele i null vrednosti prolaze`() {
        val payload =
            samplePayload().copy(
                tables = mapOf("a" to emptyList(), "b" to listOf(mapOf("id" to JsonPrimitive(1), "n" to JsonNull))),
                preferences = emptyMap(),
            )
        assertEquals(payload, BackupContainer.read(streamed(payload), TEST_PASSWORD, TEST_SCHEMA))
    }

    @Test
    fun `verify prihvata ispravan fajl i vraca header`() {
        val header = BackupContainer.verify(ByteArrayInputStream(streamed()), TEST_PASSWORD, TEST_SCHEMA)
        assertEquals(TEST_SCHEMA, header.schemaVersion)
        assertEquals(Instant.ofEpochMilli(1_763_100_000_000L).toString(), header.createdAt)
    }

    @Test
    fun `verify ne zatvara ulaz`() {
        var closed = false
        val input =
            object : ByteArrayInputStream(streamed()) {
                override fun close() {
                    closed = true
                    super.close()
                }
            }
        BackupContainer.verify(input, TEST_PASSWORD, TEST_SCHEMA)
        assertFalse(closed)
    }

    @Test
    fun `verify odbija pogresnu lozinku`() {
        assertThrowsBackup {
            BackupContainer.verify(
                ByteArrayInputStream(streamed()),
                "druga lozinka ovde",
                TEST_SCHEMA,
            )
        }.also { assertTrue(it is BackupException.WrongPasswordOrCorrupt) }
    }

    @Test
    fun `verify hvata izmenu bilo kog bajta`() {
        val bytes = streamed()
        // Svaki bajt: prefiks, header (AAD), ciphertext, tag.
        for (i in bytes.indices) {
            val tampered = bytes.copyOf().also { it[i] = (it[i].toInt() xor 0x01).toByte() }
            val failed =
                try {
                    BackupContainer.verify(ByteArrayInputStream(tampered), TEST_PASSWORD, TEST_SCHEMA)
                    false
                } catch (_: BackupException) {
                    true
                }
            assertTrue(failed, "izmena bajta $i nije uhvaćena")
        }
    }

    @Test
    fun `verify hvata skracen fajl`() {
        val bytes = streamed()
        for (cut in listOf(1, 8, 16, 17, bytes.size / 2, bytes.size - 7)) {
            assertThrowsBackup {
                BackupContainer.verify(ByteArrayInputStream(bytes.copyOf(bytes.size - cut)), TEST_PASSWORD, TEST_SCHEMA)
            }
        }
        assertThrowsBackup { BackupContainer.verify(ByteArrayInputStream(ByteArray(0)), TEST_PASSWORD, TEST_SCHEMA) }
    }

    @Test
    fun `verify hvata viska iza taga`() {
        val bytes = streamed() + byteArrayOf(0)
        assertThrowsBackup { BackupContainer.verify(ByteArrayInputStream(bytes), TEST_PASSWORD, TEST_SCHEMA) }
    }

    @Test
    fun `verify odbija noviju semu pre dešifrovanja`() {
        val bytes =
            BackupContainer.assemble(
                samplePayload(schemaVersion = 5),
                TEST_PASSWORD,
                FAST_KDF,
                SecureRandom(),
                5,
            )
        val e =
            assertThrowsBackup {
                BackupContainer.verify(
                    ByteArrayInputStream(bytes),
                    TEST_PASSWORD,
                    supportedSchemaVersion = 1,
                )
            }
        assertTrue(e is BackupException.NewerSchema)
    }

    @Test
    fun `verify cita i izvor koji vraca mali broj bajtova po pozivu`() {
        val bytes = streamed()
        val trickle =
            object : InputStream() {
                private val inner = ByteArrayInputStream(bytes)

                override fun read(): Int = inner.read()

                override fun read(
                    b: ByteArray,
                    off: Int,
                    len: Int,
                ): Int = inner.read(b, off, minOf(len, 3))
            }
        BackupContainer.verify(trickle, TEST_PASSWORD, TEST_SCHEMA)
    }

    @Test
    fun `pise u komadima, bez jednog velikog upisa`() {
        val rows =
            (1..40_000).map { i ->
                mapOf(
                    "id" to JsonPrimitive(i),
                    "note_json" to JsonPrimitive("{\"i\":$i,\"pad\":\"" + "x".repeat(120) + "\"}"),
                )
            }
        val payload = samplePayload().copy(tables = mapOf("set_log" to rows))
        var largestWrite = 0
        var total = 0L
        val sink =
            object : OutputStream() {
                override fun write(b: Int) {
                    total++
                }

                override fun write(
                    b: ByteArray,
                    off: Int,
                    len: Int,
                ) {
                    largestWrite = maxOf(largestWrite, len)
                    total += len
                }
            }
        BackupContainer.writeTo(sink, payload, TEST_PASSWORD, FAST_KDF, SecureRandom())
        // ~6 MB JSON se komprimuje; nijedan upis nije blizu celog fajla, a komad je ograničen buffer-om.
        assertTrue(total > 100_000, "fajl je premali ($total)")
        assertTrue(largestWrite <= 70_000, "upis od $largestWrite B nije komad")
        assertTrue(largestWrite < total / 2)
    }

    @Test
    fun `ceo fajl se ne gradi u memoriji pri proveri`() {
        val rows =
            (1..20_000).map { i ->
                mapOf("id" to JsonPrimitive(i), "note_json" to JsonPrimitive("{\"i\":$i}" + " ".repeat(150)))
            }
        val bytes = streamed(samplePayload().copy(tables = mapOf("set_log" to rows)))
        var largestRead = 0
        val spy =
            object : InputStream() {
                private val inner = ByteArrayInputStream(bytes)

                override fun read(): Int = inner.read()

                override fun read(
                    b: ByteArray,
                    off: Int,
                    len: Int,
                ): Int {
                    largestRead = maxOf(largestRead, len)
                    return inner.read(b, off, len)
                }
            }
        BackupContainer.verify(spy, TEST_PASSWORD, TEST_SCHEMA)
        assertTrue(largestRead <= 70_000, "provera traži komad od $largestRead B")
    }

    @Test
    fun `isti sadrzaj daje razlicite fajlove i isti format kao write`() {
        val a = streamed()
        val b = streamed()
        assertFalse(a.contentEquals(b))
        val viaWrite = export()
        assertEquals(viaWrite.size, a.size)
        assertArrayEquals(viaWrite.copyOfRange(0, 7), a.copyOfRange(0, 7))
    }
}
