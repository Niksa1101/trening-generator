package dev.trening.engine.legacy

import dev.trening.engine.calendar.parseIsoDate
import dev.trening.engine.model.CycleInput
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.testing.Fixtures
import dev.trening.engine.testing.JsonParity
import dev.trening.engine.testing.Parity
import dev.trening.engine.testing.ParityExceptions
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.TestInstance

/**
 * Svi `parity/cycle-*.json` i `parity/recompute-*.json` (TS 1.1.0, TECH 4.3, 10.3): izlaz `generateCycle` i
 * `recomputeFrom` poredi se kao JSON stablo (`engineVersion` se ignorise), `inputsHash` mora biti identican, a
 * razlika pada osim ako je u `parity-exceptions.json` sa referencom na odluku. Greske: `code` (D109).
 */
@Parity
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LegacyParityTest {
    private val exceptions = ParityExceptions.load()

    @TestFactory
    fun `generateCycle jednak TS izlazu`(): List<DynamicTest> {
        val files = Fixtures.list("parity", "cycle-")
        assertTrue(files.size >= 100, "Ocekivano najmanje 100 cycle fixture-a, ima ${files.size}")
        return files.map { path ->
            val case = Fixtures.jsonObject(path)
            DynamicTest.dynamicTest(case.getValue("name").jsonPrimitive.content) { check(case, recompute = false) }
        }
    }

    @TestFactory
    fun `recomputeFrom jednak TS izlazu`(): List<DynamicTest> {
        val files = Fixtures.list("parity", "recompute-")
        assertTrue(files.size >= 13, "Ocekivano najmanje 13 recompute fixture-a, ima ${files.size}")
        return files.map { path ->
            val case = Fixtures.jsonObject(path)
            DynamicTest.dynamicTest(case.getValue("name").jsonPrimitive.content) { check(case, recompute = true) }
        }
    }

    @AfterAll
    fun `izuzeci nisu zastareli`() {
        assertTrue(exceptions.invalid().isEmpty(), "Neispravni izuzeci: ${exceptions.invalid()}")
        assertTrue(exceptions.unused().isEmpty(), "Zastareli izuzeci: ${exceptions.unused()}")
    }

    private fun run(
        case: JsonObject,
        recompute: Boolean,
    ): GeneratedPlan {
        val input = EngineJson.decodeFromJsonElement(CycleInput.serializer(), case.getValue("input"))
        if (!recompute) return generateCycle(input)
        val history =
            EngineJson.decodeFromJsonElement(
                ListSerializer(PhaseHistoryEntry.serializer()),
                case.getValue("history"),
            )
        return recomputeFrom(input, parseIsoDate(case.getValue("fromDate").jsonPrimitive.content), history)
    }

    private fun check(
        case: JsonObject,
        recompute: Boolean,
    ) {
        val name = case.getValue("name").jsonPrimitive.content
        val expectedError = case["error"]?.takeIf { it !is JsonNull }?.jsonObject
        if (expectedError != null) {
            val thrown = runCatching { run(case, recompute) }.exceptionOrNull()
            val engine = assertInstanceOf(EngineException::class.java, thrown, "$name: ocekivana greska")
            assertEquals(expectedError.getValue("code").jsonPrimitive.content, engine.code, "$name: code")
            return
        }
        val actual = run(case, recompute)
        val expected = case.getValue("output").jsonObject
        assertEquals(case.getValue("inputsHash").jsonPrimitive.content, actual.inputsHash, "$name: inputsHash")
        assertEquals(
            expected.getValue("inputsHash").jsonPrimitive.content,
            actual.inputsHash,
            "$name: output.inputsHash",
        )
        JsonParity.assertEqual(
            name,
            expected,
            EngineJson.encodeToJsonElement(GeneratedPlan.serializer(), actual),
            exceptions = exceptions,
        )
        // Sanity: poredjenje nije prazno (dani i nedelje su u izlazu).
        assertEquals(expected.getValue("days").jsonArray.size, actual.days.size, "$name: broj dana")
        assertEquals(expected.getValue("weeks").jsonArray.size, actual.weeks.size, "$name: broj nedelja")
    }
}
