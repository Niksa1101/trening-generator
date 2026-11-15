package dev.trening.data.db

import dev.trening.data.db.converter.CommonConverters
import dev.trening.data.db.converter.EnumCodec
import dev.trening.data.db.converter.UnknownEnumCodeException
import dev.trening.data.db.converter.enumCodec
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException

class ConvertersTest {
    private enum class Phase(
        val code: String,
    ) {
        PRE("pre_treninga"),
        DURING("tokom"),
    }

    private enum class Clashing(
        val code: String,
    ) {
        A("x"),
        B("x"),
    }

    private val codec = enumCodec<Phase> { it.code }
    private val common = CommonConverters()

    @Test
    fun `enum codec pise kod i cita ga nazad`() {
        for (phase in Phase.entries) {
            assertEquals(phase.code, codec.encode(phase))
            assertEquals(phase, codec.decode(phase.code))
        }
        assertEquals(listOf("pre_treninga", "tokom"), codec.codes)
    }

    @Test
    fun `enum codec baca izuzetak na nepoznat kod`() {
        val error = assertThrows(UnknownEnumCodeException::class.java) { codec.decode("posle") }
        assertEquals("Phase", error.enumName)
        assertEquals("posle", error.code)
        assertThrows(IllegalArgumentException::class.java) { codec.decode("") }
        assertThrows(IllegalArgumentException::class.java) { codec.decode("PRE") }
    }

    @Test
    fun `nullable varijante propustaju null`() {
        assertNull(codec.encodeNullable(null))
        assertNull(codec.decodeNullable(null))
        assertEquals(Phase.DURING, codec.decodeNullable("tokom"))
        assertThrows(UnknownEnumCodeException::class.java) { codec.decodeNullable("nepoznato") }
    }

    @Test
    fun `dupliran kod u enum-u se odbija pri pravljenju`() {
        assertThrows(IllegalArgumentException::class.java) { EnumCodec("Clashing", Clashing.entries) { it.code } }
    }

    @Test
    fun `Instant ide u epoch ms i nazad`() {
        val instant = Instant.parse("2026-11-15T10:20:30.123Z")
        val millis = common.instantToEpochMs(instant)
        assertEquals(instant.toEpochMilli(), millis)
        assertEquals(instant, common.epochMsToInstant(millis))
        assertNull(common.instantToEpochMs(null))
        assertNull(common.epochMsToInstant(null))
    }

    @Test
    fun `LocalDate ide u YYYY-MM-DD i nazad`() {
        val date = LocalDate.of(2026, 2, 3)
        assertEquals("2026-02-03", common.localDateToText(date))
        assertEquals(date, common.textToLocalDate("2026-02-03"))
        assertNull(common.localDateToText(null))
        assertNull(common.textToLocalDate(null))
        assertThrows(DateTimeParseException::class.java) { common.textToLocalDate("03.02.2026") }
    }
}
