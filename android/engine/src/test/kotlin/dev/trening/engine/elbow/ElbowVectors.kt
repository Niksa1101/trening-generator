package dev.trening.engine.elbow

import dev.trening.engine.model.EngineException
import dev.trening.engine.testing.Fixtures
import dev.trening.engine.testing.JsonComparator
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest

/** Vektori iz `parity/elbow.json` (TS 1.1.0) i zajednicko pokretanje (izlaz ili greska). */
internal object ElbowVectors {
    val root: JsonObject = Fixtures.jsonObject("parity/elbow.json")
    private val sections: JsonObject = root.getValue("sections").jsonObject

    fun cases(section: String): List<JsonObject> =
        sections
            .getValue(section)
            .jsonArray
            .map { it.jsonObject }
            .also { assertTrue(it.isNotEmpty(), section) }

    fun JsonObject.name(): String = getValue("name").jsonPrimitive.content

    fun JsonObject.input(): JsonObject = getValue("input").jsonObject

    /**
     * Pokrece vektore sekcije. Ocekivana greska: `EngineException` sa istim kodom (i porukom) ili, za ulaz koji tip
     * iskljucuje (razlomljen skor, `score` je `Int`), `SerializationException` iz dekodera.
     */
    fun run(
        section: String,
        block: (JsonObject) -> JsonElement,
    ): List<DynamicTest> =
        cases(section).map { case ->
            DynamicTest.dynamicTest(case.name()) {
                val input = case.input()
                val error = case["error"]?.jsonObject
                if (error == null) {
                    val diffs = JsonComparator.differences(case.getValue("output"), block(input))
                    assertTrue(diffs.isEmpty(), "${case.name()}: ${diffs.joinToString("; ")}")
                } else {
                    val thrown = runCatching { block(input) }.exceptionOrNull()
                    if (thrown is SerializationException) {
                        assertTrue(case.name().contains("razlomljen"), "Neocekivan dekoder za ${case.name()}: $thrown")
                    } else {
                        assertTrue(thrown is EngineException, "Ocekivana greska za ${case.name()}, dobijeno $thrown")
                        assertEquals(
                            error.getValue("code").jsonPrimitive.content,
                            (thrown as EngineException).code,
                            case.name(),
                        )
                        assertEquals(error.getValue("message").jsonPrimitive.content, thrown.message, case.name())
                    }
                }
            }
        }
}
