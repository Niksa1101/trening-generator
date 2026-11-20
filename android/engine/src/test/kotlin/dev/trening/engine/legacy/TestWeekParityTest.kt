package dev.trening.engine.legacy

import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.TestWeekInput
import dev.trening.engine.model.TestWeekPlan
import dev.trening.engine.testing.Fixtures
import dev.trening.engine.testing.JsonComparator
import dev.trening.engine.testing.Parity
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory

/** Svi `parity/testweek-*.json` (TS 1.1.0): izlaz `generateTestWeek` i `inputsHash` moraju biti identicni. */
@Parity
class TestWeekParityTest {
    @TestFactory
    fun `generateTestWeek jednak TS izlazu`(): List<DynamicTest> {
        val files = Fixtures.list("parity", "testweek-")
        assertTrue(files.size >= 20, "Ocekivano najmanje 20 testweek fixture-a, ima ${files.size}")
        return files.map { path ->
            val case = Fixtures.jsonObject(path)
            val name = case.getValue("name").jsonPrimitive.content
            DynamicTest.dynamicTest(name) { check(name, case) }
        }
    }

    private fun check(
        name: String,
        case: JsonObject,
    ) {
        val input = EngineJson.decodeFromJsonElement(TestWeekInput.serializer(), case.getValue("input"))
        val expectedError = case["error"]?.takeIf { it !is JsonNull }?.jsonObject
        if (expectedError != null) {
            val thrown =
                assertInstanceOf(
                    EngineException::class.java,
                    runCatching { generateTestWeek(input) }.exceptionOrNull(),
                    name,
                )
            assertEquals(expectedError.getValue("code").jsonPrimitive.content, thrown.code, name)
            assertEquals(expectedError.getValue("message").jsonPrimitive.content, thrown.message, name)
            return
        }
        val actual = generateTestWeek(input)
        val expected = case.getValue("output").jsonObject
        assertEquals(case.getValue("inputsHash").jsonPrimitive.content, actual.inputsHash, "$name: inputsHash")
        assertEquals(
            expected.getValue("inputsHash").jsonPrimitive.content,
            actual.inputsHash,
            "$name: output.inputsHash",
        )
        val diffs =
            JsonComparator.differences(expected, EngineJson.encodeToJsonElement(TestWeekPlan.serializer(), actual))
        assertTrue(diffs.isEmpty(), "$name: ${diffs.take(5).joinToString("; ")}")
    }
}
