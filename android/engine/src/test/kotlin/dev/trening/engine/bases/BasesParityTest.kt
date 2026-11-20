package dev.trening.engine.bases

import dev.trening.engine.model.EffectiveMax
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestInput
import dev.trening.engine.model.fromCode
import dev.trening.engine.testing.Fixtures
import dev.trening.engine.testing.JsonComparator
import dev.trening.engine.testing.Parity
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory

/**
 * Vektori iz `parity/bases.json` (TS 1.1.0): konstante, `bandRetestRequired`, `deriveMax`, `resolveMaxes`, `testedCodes`.
 * TS `RangeError` -> `IllegalArgumentException`. Ulaz sa necelim rezultatom (16.5) TS odbija, a `TestInput.value` je `Int?`:
 * tip ga iskljucuje (odbija ga dekoder), pa se tretira kao ocekivana greska.
 */
@Parity
class BasesParityTest {
    private val root: JsonObject = Fixtures.jsonObject("parity/bases.json")
    private val sections: JsonObject = root.getValue("sections").jsonObject

    private fun cases(section: String): List<JsonObject> =
        sections
            .getValue(section)
            .jsonArray
            .map { it.jsonObject }
            .also { assertTrue(it.isNotEmpty(), section) }

    private fun testsOf(input: JsonObject): List<TestInput> =
        EngineJson.decodeFromJsonElement(ListSerializer(TestInput.serializer()), input.getValue("tests"))

    private fun JsonObject.name(): String = getValue("name").jsonPrimitive.content

    private fun JsonObject.bool(key: String): Boolean = this[key]?.jsonPrimitive?.booleanOrNull ?: false

    private fun run(
        section: String,
        block: (JsonObject) -> JsonElement,
    ): List<DynamicTest> =
        cases(section).map { case ->
            DynamicTest.dynamicTest(case.name()) {
                val input = case.getValue("input").jsonObject
                if (case.containsKey("error")) {
                    val outcome = runCatching { block(input) }
                    val error = outcome.exceptionOrNull()
                    if (case.name() == FRACTIONAL_VECTOR) {
                        // Ulaz 16.5 iskljucuje tip (`TestInput.value` je `Int?`): odbija ga dekoder, bez TS poruke.
                        assertTrue(
                            error is SerializationException,
                            "Ocekivan dekoder za ${case.name()}, dobijeno $outcome",
                        )
                    } else {
                        // RangeError -> IllegalArgumentException, uz istu poruku kao u TS-u.
                        assertTrue(
                            error is IllegalArgumentException,
                            "Ocekivana greska za ${case.name()}, dobijeno $outcome",
                        )
                        val expected =
                            case
                                .getValue("error")
                                .jsonObject
                                .getValue("message")
                                .jsonPrimitive.content
                        assertEquals(expected, error?.message, case.name())
                    }
                } else {
                    val diffs = JsonComparator.differences(case.getValue("output"), block(input))
                    assertTrue(diffs.isEmpty(), "${case.name()}: ${diffs.joinToString("; ")}")
                }
            }
        }

    @TestFactory
    fun constants(): List<DynamicTest> {
        val c = root.getValue("constants").jsonObject
        return listOf(
            DynamicTest.dynamicTest("AZ_MIN, BUR_FALLBACK_REPS, RIR_BONUS") {
                assertEquals(c.getValue("AZ_MIN").jsonPrimitive.int, AZ_MIN)
                assertEquals(c.getValue("BUR_FALLBACK_REPS").jsonPrimitive.int, BUR_FALLBACK_REPS)
                assertEquals(c.getValue("RIR_BONUS").jsonPrimitive.int, RIR_BONUS)
                assertEquals(c.getValue("ELBOW_FALLBACK_FACTOR").jsonPrimitive.double, ELBOW_FALLBACK_FACTOR)
            },
            DynamicTest.dynamicTest("DERIVATIONS") {
                val expected =
                    c.getValue("DERIVATIONS").jsonArray.map {
                        val o = it.jsonObject
                        Derivation(
                            code(o.getValue("code")),
                            code(o.getValue("from")),
                            o.getValue("factor").jsonPrimitive.double,
                        )
                    }
                assertEquals(expected, DERIVATIONS)
            },
            DynamicTest.dynamicTest("MINIMUMS") {
                val expected =
                    c.getValue("MINIMUMS").jsonObject.entries.associate { (k, v) ->
                        code(JsonPrimitive(k)) to
                            v.jsonPrimitive.int
                    }
                assertEquals(expected, MINIMUMS)
            },
            DynamicTest.dynamicTest("RIR_CODES i ELBOW_NOT_TESTED") {
                assertEquals(codes(c.getValue("RIR_CODES")), RIR_CODES)
                assertEquals(codes(c.getValue("ELBOW_NOT_TESTED")), ELBOW_NOT_TESTED)
            },
        )
    }

    private fun code(e: JsonElement): TestCode = checkNotNull(fromCode<TestCode>(e.jsonPrimitive.content))

    private fun codes(e: JsonElement): List<TestCode> = e.jsonArray.map(::code)

    @TestFactory
    fun bandRetestRequiredVectors() =
        run("bandRetestRequired") { i ->
            val elbow = i.getValue("options").jsonObject.bool("elbowMode")
            EngineJson.encodeToJsonElement(
                ListSerializer(BandRequirement.serializer()),
                bandRetestRequired(testsOf(i), elbow),
            )
        }

    @TestFactory
    fun deriveMaxVectors() =
        run("deriveMax") { i ->
            val from = EngineJson.decodeFromJsonElement(EffectiveMax.serializer(), i.getValue("from"))
            val out = deriveMax(code(i.getValue("code")), from, i.getValue("factor").jsonPrimitive.double)
            EngineJson.encodeToJsonElement(EffectiveMax.serializer(), out)
        }

    @TestFactory
    fun resolveMaxesVectors() =
        run("resolveMaxes") { i ->
            val o = i.getValue("options").jsonObject
            val template = checkNotNull(fromCode<TemplateId>(o.getValue("template").jsonPrimitive.content))
            val previous =
                o["previous"]?.takeIf { it is JsonObject }?.jsonObject?.entries?.associate { (k, v) ->
                    code(JsonPrimitive(k)) to v.jsonPrimitive.int
                }
            val opts = ResolveOptions(template, o["elbowMode"]?.jsonPrimitive?.boolean ?: false, previous)
            EngineJson.encodeToJsonElement(ResolvedMaxes.serializer(), resolveMaxes(testsOf(i), opts))
        }

    @TestFactory
    fun testedCodesVectors() =
        run("testedCodes") { i ->
            val list = testedCodes(i.bool("elbowMode"), i.bool("includeBurpi"))
            JsonArray(list.map { JsonPrimitive(it.code) })
        }

    private companion object {
        /** Vektor 16.5: TS ga odbija u `resolveMaxes`, a Kotlin tip (`Int?`) ga odbija u dekoderu. */
        const val FRACTIONAL_VECTOR = "resolveMaxes: razlomljena vrednost"
    }
}
