package dev.trening.data.backup

import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.security.SecureRandom

/** Čitanje `.tgbak` kao tok (T061, D114): isti ishodi kao [BackupContainer.read], bez kopije celog tela. */
class BackupStreamReadTest {
    /** Broji čitanja i najveći zahtev; zabranjuje čitanje celog toka odjednom (`readAllBytes`). */
    private class CountingStream(
        bytes: ByteArray,
    ) : InputStream() {
        private val delegate = ByteArrayInputStream(bytes)
        var reads = 0
        var largestRequest = 0
        var consumed = 0L

        override fun read(): Int = delegate.read().also { if (it >= 0) consumed++ }

        override fun read(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Int {
            reads++
            largestRequest = maxOf(largestRequest, len)
            return delegate.read(b, off, len).also { if (it > 0) consumed += it }
        }

        override fun readAllBytes(): ByteArray = throw AssertionError("readAllBytes nije dozvoljen")

        override fun readNBytes(len: Int): ByteArray = throw AssertionError("readNBytes nije dozvoljen")

        override fun readNBytes(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Int = throw AssertionError("readNBytes nije dozvoljen")
    }

    private fun bigPayload(rows: Int): BackupPayload =
        samplePayload().copy(
            tables =
                mapOf(
                    "set_log" to
                        (1..rows).map { id ->
                            mapOf(
                                "id" to JsonPrimitive(id),
                                "note_json" to JsonPrimitive("{\"k\":\"$id šđčć\"}"),
                                "padding" to JsonPrimitive("x".repeat(80)),
                            )
                        },
                ),
        )

    @Test
    fun `readFrom vraca isti payload kao read`() {
        val payload = samplePayload()
        val file = export(payload)
        assertEquals(payload, BackupContainer.readFrom(ByteArrayInputStream(file), TEST_PASSWORD, TEST_SCHEMA))
        assertEquals(
            BackupContainer.read(file, TEST_PASSWORD, TEST_SCHEMA),
            BackupContainer.readFrom(ByteArrayInputStream(file), TEST_PASSWORD, TEST_SCHEMA),
        )
    }

    @Test
    fun `veliki payload se cita u komadima i do kraja fajla`() {
        val payload = bigPayload(rows = 20_000)
        val file = export(payload)
        val stream = CountingStream(file)
        val back = BackupContainer.readFrom(stream, TEST_PASSWORD, TEST_SCHEMA)
        assertEquals(payload, back)
        assertEquals(file.size.toLong(), stream.consumed, "tag mora biti pročitan do EOF")
        assertTrue(stream.reads > 2, "fajl se čita u više komada")
        assertTrue(stream.largestRequest <= 64 * 1024, "najveći zahtev ${stream.largestRequest}")
    }

    @Test
    fun `pogresna lozinka je WrongPasswordOrCorrupt`() {
        val file = export()
        val error =
            assertThrowsBackup {
                BackupContainer.readFrom(ByteArrayInputStream(file), "pogresna lozinka 12", TEST_SCHEMA)
            }
        assertTrue(error is BackupException.WrongPasswordOrCorrupt)
    }

    @Test
    fun `izmenjen bajt ciphertext-a i taga se ne prihvata`() {
        val file = export(bigPayload(rows = 200))
        for (index in listOf(file.size / 2, file.size - 1, file.size - 17)) {
            val tampered = file.copyOf().also { it[index] = (it[index].toInt() xor 0x01).toByte() }
            val error =
                assertThrowsBackup {
                    BackupContainer.readFrom(ByteArrayInputStream(tampered), TEST_PASSWORD, TEST_SCHEMA)
                }
            assertTrue(error is BackupException.WrongPasswordOrCorrupt, "bajt $index: ${error::class.simpleName}")
        }
    }

    @Test
    fun `odsecen fajl nikad ne vraca payload`() {
        val file = export(bigPayload(rows = 200))
        for (length in listOf(0, 3, 7, 40, file.size / 2, file.size - 1)) {
            val error =
                assertThrowsBackup {
                    BackupContainer.readFrom(ByteArrayInputStream(file.copyOf(length)), TEST_PASSWORD, TEST_SCHEMA)
                }
            assertTrue(error is BackupException.WrongPasswordOrCorrupt, "dužina $length: ${error::class.simpleName}")
        }
    }

    @Test
    fun `noviji format i sema se odbijaju pre desifrovanja`() {
        val newerFormat = export().also { it[4] = 2 }
        assertTrue(
            assertThrowsBackup {
                BackupContainer.readFrom(ByteArrayInputStream(newerFormat), "pogresna lozinka 1", TEST_SCHEMA)
            } is BackupException.NewerFormat,
        )
        val newerSchema = export(samplePayload(schemaVersion = 2))
        assertTrue(
            assertThrowsBackup {
                BackupContainer.readFrom(ByteArrayInputStream(newerSchema), "pogresna lozinka 1", 1)
            } is BackupException.NewerSchema,
        )
        assertTrue(
            assertThrowsBackup { BackupContainer.readHeader(ByteArrayInputStream(newerSchema), 1) } is
                BackupException.NewerSchema,
        )
        assertTrue(
            assertThrowsBackup { BackupContainer.readHeader(ByteArrayInputStream(newerFormat), 1) } is
                BackupException.NewerFormat,
        )
    }

    @Test
    fun `readHeader iz toka cita samo zaglavlje`() {
        val file = export()
        val stream = CountingStream(file)
        val header = BackupContainer.readHeader(stream, TEST_SCHEMA)
        assertEquals(TEST_SCHEMA, header.schemaVersion)
        assertEquals(BackupContainer.readHeader(file, TEST_SCHEMA), header)
        assertTrue(stream.consumed < file.size, "telo se ne čita")
    }

    @Test
    fun `nepoznat format payload-a i neslaganje sema su isti ishodi kao read`() {
        val mismatch =
            BackupContainer.assemble(
                payload = samplePayload(schemaVersion = 2),
                password = TEST_PASSWORD,
                kdf = FAST_KDF,
                random = SecureRandom(),
                headerSchemaVersion = 1,
            )
        assertTrue(
            assertThrowsBackup {
                BackupContainer.readFrom(ByteArrayInputStream(mismatch), TEST_PASSWORD, supportedSchemaVersion = 2)
            } is BackupException.HeaderMismatch,
        )
        val wrongFormat =
            BackupContainer.assemble(
                payload = samplePayload().copy(format = "nesto-drugo"),
                password = TEST_PASSWORD,
                kdf = FAST_KDF,
                random = SecureRandom(),
                headerSchemaVersion = TEST_SCHEMA,
            )
        assertTrue(
            assertThrowsBackup {
                BackupContainer.readFrom(ByteArrayInputStream(wrongFormat), TEST_PASSWORD, TEST_SCHEMA)
            } is BackupException.WrongPasswordOrCorrupt,
        )
    }
}
