package dev.trening.engine.canonical

import dev.trening.engine.testing.Fixtures
import dev.trening.engine.testing.Parity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.assertThrows

/** Parity sa TS `canonicalJson`/`sha256Hex`/`inputsHash` (fixture-i iz T002). */
@Parity
class CanonicalParityTest {
    private val canonicalFile = Fixtures.jsonObject("parity/canonical.json")

    @TestFactory
    fun `kanonski JSON i SHA-256 za svaki vektor iz canonical json`(): List<DynamicTest> =
        canonicalFile.getValue("canonical").jsonArray.map { vector ->
            val v = vector.jsonObject
            val name = v.getValue("name").jsonPrimitive.content
            DynamicTest.dynamicTest(name) {
                val input = Json.parseToJsonElement(v.getValue("inputJson").jsonPrimitive.content)
                val canonical = Canonical.canonicalJson(input)
                assertEquals(v.getValue("canonical").jsonPrimitive.content, canonical)
                assertEquals(v.getValue("sha256").jsonPrimitive.content, Canonical.sha256Hex(canonical))
                assertEquals(v.getValue("sha256").jsonPrimitive.content, Canonical.inputsHash(input))
            }
        }

    @Test
    fun `fixture ima sve obavezne vektore (cirilica latinicna slova, emoji, 0 1, 1e21, -0)`() {
        val names =
            canonicalFile
                .getValue(
                    "canonical",
                ).jsonArray
                .map {
                    it.jsonObject
                        .getValue("name")
                        .jsonPrimitive.content
                }
        assertTrue(names.any { "č ć š ž đ" in it }, "nema vektora sa č ć š ž đ")
        assertTrue(names.any { "emoji" in it })
        assertTrue("0.1" in names)
        assertTrue("1e21" in names)
        assertTrue("-0" in names)
        assertTrue(names.any { "ugnezdeni" in it })
    }

    @TestFactory
    fun `SHA-256 tekstova (granice blokova 55, 56, 63, 64, 65)`(): List<DynamicTest> =
        canonicalFile.getValue("sha256Text").jsonArray.map { vector ->
            val v = vector.jsonObject
            DynamicTest.dynamicTest(v.getValue("name").jsonPrimitive.content) {
                assertEquals(
                    v.getValue("sha256").jsonPrimitive.content,
                    Canonical.sha256Hex(v.getValue("text").jsonPrimitive.content),
                )
            }
        }

    @Test
    fun `ne-konacni brojevi se odbijaju kao u TS (rejected)`() {
        val rejected =
            canonicalFile
                .getValue(
                    "rejected",
                ).jsonArray
                .map {
                    it.jsonObject
                        .getValue("name")
                        .jsonPrimitive.content
                }
        assertTrue("NaN" in rejected && "Infinity" in rejected)
        for (bad in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertThrows<IllegalArgumentException> { Canonical.canonicalJson(JsonPrimitive(bad)) }
        }
    }

    @TestFactory
    fun `legacy inputsHash za svaki cycle, recompute i testweek fixture`(): List<DynamicTest> =
        listOf("cycle-", "recompute-", "testweek-").flatMap { Fixtures.list("parity", it) }.map { path ->
            DynamicTest.dynamicTest(path.removePrefix("parity/")) { assertLegacyHash(Fixtures.jsonObject(path)) }
        }

    @Test
    fun `fixture matrica je ucitana (138 cycle fajlova)`() {
        assertEquals(138, Fixtures.list("parity", "cycle-").size)
        assertEquals(13, Fixtures.list("parity", "recompute-").size)
        assertEquals(20, Fixtures.list("parity", "testweek-").size)
    }

    private fun assertLegacyHash(case: JsonObject) {
        val preimage = case.getValue("inputsHashPreimage").jsonPrimitive.content
        val storedHash = case.getValue("inputsHash")
        // slucaj koji engine odbija nema `inputsHash` (TS nije stigao do heshiranja), ali ima preimage
        val expectedHash =
            if (storedHash is JsonNull) {
                assertTrue("error" in case, "inputsHash je null a nema error")
                Canonical.sha256Hex(preimage)
            } else {
                storedHash.jsonPrimitive.content
            }
        val envelope = Json.parseToJsonElement(preimage).jsonObject
        // preimage je vec kanonski tekst koji TS hesira
        assertEquals(preimage, Canonical.canonicalJson(envelope))
        assertEquals(expectedHash, Canonical.sha256Hex(preimage))

        // ovojnica se gradi iz sirovog ulaza: ulaz (+ razreseni `template` za cikluse) i dodatna polja preracuna
        val kind = envelope.getValue("kind").jsonPrimitive.content
        val rawInput = case.getValue("input").jsonObject
        val input =
            if (kind == "cycle" || kind == "recompute") {
                JsonObject(rawInput + ("template" to envelope.getValue("input").jsonObject.getValue("template")))
            } else {
                rawInput
            }
        val extra = envelope - setOf("kind", "engineVersion", "input")
        assertEquals(expectedHash, Canonical.legacyInputsHash(kind, input, extra))
    }
}
