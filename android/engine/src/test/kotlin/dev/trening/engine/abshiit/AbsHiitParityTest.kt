package dev.trening.engine.abshiit

import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.EffectiveMax
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExpandContext
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestCode
import dev.trening.engine.testing.Fixtures
import dev.trening.engine.testing.JsonParity
import dev.trening.engine.testing.Parity
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

@Parity
class AbsHiitParityTest {
    private val fixture = Fixtures.jsonObject("parity/abs-hiit.json")
    private val sections = fixture.getValue("sections").jsonObject
    private val maxes =
        EngineJson.decodeFromJsonElement(
            MapSerializer(TestCode.serializer(), EffectiveMax.serializer()),
            fixture.getValue("maxSets").jsonObject.getValue("golden"),
        )

    @Test
    fun library() {
        val expected = fixture.getValue("library").jsonObject
        assertEquals(ABS_MAX_LEVEL, expected.getValue("ABS_MAX_LEVEL").jsonPrimitive.int)
        assertEquals(HIIT_MAX_LEVEL, expected.getValue("HIIT_MAX_LEVEL").jsonPrimitive.int)
        JsonParity.assertEqual(
            "ABS_LEVELS",
            expected.getValue("ABS_LEVELS"),
            EngineJson.encodeToJsonElement(ListSerializer(AbsLevel.serializer()), ABS_LEVELS),
        )
        JsonParity.assertEqual(
            "HIIT_LEVELS",
            expected.getValue("HIIT_LEVELS"),
            EngineJson.encodeToJsonElement(ListSerializer(HiitLevel.serializer()), HIIT_LEVELS),
        )
    }

    @TestFactory
    fun levels(): List<DynamicTest> =
        cases("absHiitLevel", expectedCount = 116) { case, input ->
            val kind = EngineJson.decodeFromJsonElement(BlockKind.serializer(), input.getValue("kind"))
            val week = input.getValue("weekOrdinal").jsonPrimitive.intOrNull
            val cycle = input.getValue("cycleOrdinal").jsonPrimitive.int
            if (week == null) {
                // Kotlin ulaz je Int, pa decimalni redni broj nikada ne stigne do engine-a.
                assertEquals("invalid_spec", case.getValue("error").jsonObject.string("code"))
                assertNull(week)
            } else if ("error" in case) {
                val error = assertThrows(EngineException::class.java) { absHiitLevel(kind, week, cycle) }
                assertEquals(case.getValue("error").jsonObject.string("code"), error.code)
            } else {
                assertEquals(case.getValue("output").jsonPrimitive.int, absHiitLevel(kind, week, cycle))
            }
        }

    @TestFactory
    fun phaseGates(): List<DynamicTest> =
        cases("phaseGates", expectedCount = 12) { case, input ->
            val phase = input.phase("phase")
            val actual =
                when (input.string("fn")) {
                    "hangAllowed" -> hangAllowed(phase)
                    "fullBurpiAllowed" -> fullBurpiAllowed(phase)
                    else -> error("Nepoznata funkcija")
                }
            assertEquals(JsonPrimitive(actual), case.getValue("output"))
        }

    @TestFactory
    fun fill(): List<DynamicTest> =
        cases("fillAbsHiit", expectedCount = 850) { case, input ->
            val filled = fillAbsHiit(input.spec(), input.context())
            val actual = EngineJson.encodeToJsonElement(BlockSpec.serializer(), filled)
            JsonParity.assertEqual(case.string("name"), case.getValue("output"), actual)
        }

    @TestFactory
    fun expand(): List<DynamicTest> =
        cases("expandAbsHiit", expectedCount = 849) { case, input ->
            assertEquals("golden", input.string("maxes"))
            val template = input["template"]?.jsonPrimitive?.content
            val tplId = TemplateId.entries.firstOrNull { it.code == template }
            val expandCtx = ExpandContext(template = tplId, position = if (template == null) 1 else 0)
            val block = expandAbsHiit(input.spec(), maxes, input.context(), expandCtx)
            val actual = EngineJson.encodeToJsonElement(GeneratedBlock.serializer(), block)
            JsonParity.assertEqual(case.string("name"), case.getValue("output"), actual)
        }

    private fun cases(
        section: String,
        expectedCount: Int,
        check: (JsonObject, JsonObject) -> Unit,
    ): List<DynamicTest> {
        val vectors = sections.getValue(section).jsonArray.map { it.jsonObject }
        assertEquals(expectedCount, vectors.size)
        return vectors.map { case ->
            DynamicTest.dynamicTest(case.string("name")) { check(case, case.getValue("input").jsonObject) }
        }
    }

    private fun JsonObject.string(key: String): String = getValue(key).jsonPrimitive.content

    private fun JsonObject.phase(key: String): ElbowPhase? =
        this[key]?.takeUnless { it == JsonNull }?.let { EngineJson.decodeFromJsonElement(ElbowPhase.serializer(), it) }

    private fun JsonObject.spec(): BlockSpec =
        EngineJson.decodeFromJsonElement(BlockSpec.serializer(), getValue("spec"))

    private fun JsonObject.context(): AbsHiitContext {
        val ctx = getValue("ctx").jsonObject
        return AbsHiitContext(
            weekOrdinal = ctx.getValue("weekOrdinal").jsonPrimitive.int,
            cycleOrdinal = ctx.getValue("cycleOrdinal").jsonPrimitive.int,
            elbowPhase = ctx.phase("elbowPhase"),
        )
    }
}
