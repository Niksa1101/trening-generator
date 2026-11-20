package dev.trening.engine.canonical

import dev.trening.engine.testing.Property
import io.kotest.property.Arb
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonUnquotedLiteral
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.math.BigDecimal

class CanonicalTest {
    private fun num(value: Double) = Canonical.formatNumber(value)

    @Test
    fun `brojevi po ECMAScript Number toString`() {
        assertEquals("0", num(0.0))
        assertEquals("0", num(-0.0))
        assertEquals("1", num(1.0))
        assertEquals("-1.5", num(-1.5))
        assertEquals("0.1", num(0.1))
        assertEquals("0.30000000000000004", num(0.1 + 0.2))
        assertEquals("100", num(100.0))
        assertEquals("123456789012345680000", num(123456789012345680000.0))
        assertEquals("1e+21", num(1e21))
        assertEquals("100000000000000000000", num(1e20))
        assertEquals("999999999999999900000", num(999999999999999900000.0))
        assertEquals("0.000001", num(1e-6))
        assertEquals("1e-7", num(1e-7))
        assertEquals("1.5e-7", num(1.5e-7))
        assertEquals("1.5e+300", num(1.5e300))
        assertEquals("1.7976931348623157e+308", num(Double.MAX_VALUE))
        assertEquals("5e-324", num(Double.MIN_VALUE))
        assertEquals("2.2250738585072014e-308", num(java.lang.Double.MIN_NORMAL))
        assertEquals("4.35", num(4.35))
        assertEquals("9007199254740991", num(9007199254740991.0))
        assertEquals("12345.678", num(12345.678))
    }

    @Test
    fun `ne-konacni brojevi bacaju gresku`() {
        assertThrows<IllegalArgumentException> { num(Double.NaN) }
        assertThrows<IllegalArgumentException> { num(Double.POSITIVE_INFINITY) }
        assertThrows<IllegalArgumentException> { Canonical.canonicalJson(JsonPrimitive(Double.NaN)) }
    }

    @OptIn(ExperimentalSerializationApi::class)
    @Test
    fun `primitiv koji nije broj ni boolean se odbija`() {
        assertThrows<IllegalArgumentException> {
            Canonical.canonicalJson(JsonUnquotedLiteral("abc"))
        }
    }

    @Test
    fun `kljucevi se sortiraju po UTF-16 kodu, bez razmaka`() {
        val obj =
            JsonObject(
                mapOf(
                    "b" to JsonPrimitive(1),
                    "a" to JsonArray(listOf(JsonNull, JsonPrimitive(true), JsonPrimitive("x"))),
                ),
            )
        assertEquals("""{"a":[null,true,"x"],"b":1}""", Canonical.canonicalJson(obj))
    }

    @Test
    fun `escape kao JSON stringify`() {
        val text = "a\"b\\c\n\r\t\b\u000C\u0001\u001f/\u007f "
        assertEquals(
            "\"a\\\"b\\\\c\\n\\r\\t\\b\\f\\u0001\\u001f/\u007f \"",
            Canonical.canonicalJson(JsonPrimitive(text)),
        )
        // usamljeni surogati se pisu malim slovima, parovi ostaju
        assertEquals("\"\\ud800x\\udfff\"", Canonical.canonicalJson(JsonPrimitive("\ud800x\udfff")))
        assertEquals("\"😀\"", Canonical.canonicalJson(JsonPrimitive("😀")))
    }

    @Test
    fun `SHA-256 poznatih tekstova`() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", Canonical.sha256Hex(""))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Canonical.sha256Hex("abc"))
    }

    @Test
    fun `legacy ovojnica sadrzi kind, engineVersion 1_1_0 i ulaz`() {
        val input = JsonObject(mapOf("a" to JsonPrimitive(1)))
        val expected = """{"engineVersion":"1.1.0","input":{"a":1},"kind":"test_week"}"""
        assertEquals(Canonical.sha256Hex(expected), Canonical.legacyInputsHash("test_week", input))
        val withExtra = """{"engineVersion":"1.1.0","fromDate":"2026-01-01","input":{"a":1},"kind":"recompute"}"""
        assertEquals(
            Canonical.sha256Hex(withExtra),
            Canonical.legacyInputsHash("recompute", input, mapOf("fromDate" to JsonPrimitive("2026-01-01"))),
        )
    }

    @Test
    @Property
    fun `format broja se vraca na isti Double i poklapa sa JDK najkracim zapisom`() {
        runBlocking {
            checkAll(Arb.double(), Arb.long()) { d, bits ->
                for (value in listOf(d, java.lang.Double.longBitsToDouble(bits))) {
                    if (!value.isFinite()) continue
                    val text = num(value)
                    assertEquals(value + 0.0, text.toDouble(), "round-trip za $text") // -0 -> 0
                    // JDK uvek pise bar dve cifre ("4.9E-324"); nas zapis nikad nije duzi od njegovog
                    val jdk = BigDecimal(value.toString()).stripTrailingZeros()
                    assertTrue(
                        BigDecimal(text).stripTrailingZeros().precision() <= jdk.precision(),
                        "$text duze od $value",
                    )
                }
            }
        }
    }

    /** Značajne cifre zapisa: bez znaka, tačke, eksponenta, vodećih i krajnjih nula. */
    private fun significantDigits(text: String): String =
        text
            .trimStart('-')
            .substringBefore('e')
            .substringBefore('E')
            .replace(".", "")
            .trimStart('0')
            .trimEnd('0')

    @Test
    @Property
    fun `cifre formatNumber su cifre Double toString na JDK 21`() {
        // JDK 19+ (Raffaello Giulietti) piše najkraći zapis koji se vraća na isti Double, kao ECMAScript.
        // Izuzetak je jednocifren zapis: JDK piše bar dve cifre ("4.9E-324" za 5e-324), pa se tada ne poredi.
        runBlocking {
            checkAll(2000, Arb.double(), Arb.long()) { d, bits ->
                for (value in listOf(d, java.lang.Double.longBitsToDouble(bits))) {
                    if (!value.isFinite() || value == 0.0) continue
                    val ours = significantDigits(num(value))
                    if (ours.length < 2) continue
                    assertEquals(significantDigits(value.toString()), ours, "cifre za $value (${num(value)})")
                }
            }
        }
    }
}
