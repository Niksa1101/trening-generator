package dev.trening.engine.elbow

import dev.trening.engine.model.CycleInput
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.WeekKind
import dev.trening.engine.testing.Fixtures
import dev.trening.engine.testing.JsonParity
import dev.trening.engine.testing.Parity
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory

/**
 * Lakat politika na pravim sablonima: dani trening, lakat deload i deload nedelja iz TS golden ciklusa
 * (`parity/cycle-*-elbow-*.json`, `cycle-extra-*elbow*.json`) uporedjuju se sa skeletom generatora
 * ([ElbowDayHarness]) koji koristi `elbowPolicyFactory`. Pokriva zabrane, zamene, V/I/pauze, projekciju faza,
 * lakat deload, tolerisanu dozu i rast <= 15%. Pun `generateCycle` (hes, test/retest) je u T068.
 */
@Parity
class ElbowCycleParityTest {
    private val weekKinds = setOf(WeekKind.TRENING, WeekKind.LAKAT_DELOAD, WeekKind.DELOAD)

    private fun cases(): List<Pair<String, JsonObject>> =
        Fixtures
            .list("parity", "cycle-")
            .map { it to Fixtures.jsonObject(it) }
            .filter { (_, f) ->
                val input = f["input"] as? JsonObject
                input?.get("elbowMode")?.jsonPrimitive?.boolean == true && f["output"] is JsonObject
            }

    @TestFactory
    fun cycleDays(): List<DynamicTest> {
        val all = cases()
        assertTrue(all.size >= 40, "Ocekivano najmanje 40 lakat ciklusa, ima ${all.size}")
        return all.map { (path, f) ->
            DynamicTest.dynamicTest(path.substringAfterLast('/')) {
                val input = EngineJson.decodeFromJsonElement(CycleInput.serializer(), f.getValue("input"))
                val expected: JsonArray =
                    f
                        .getValue("output")
                        .jsonObject
                        .getValue("days")
                        .jsonArray
                        .filter { d ->
                            val kind =
                                d.jsonObject
                                    .getValue("weekKind")
                                    .jsonPrimitive.content
                            weekKinds.any { it.code == kind }
                        }.let(::JsonArray)
                val actual =
                    JsonArray(
                        ElbowDayHarness
                            .trainingDays(input)
                            .map { EngineJson.encodeToJsonElement(GeneratedDay.serializer(), it) },
                    )
                assertTrue(expected.size > 30, "$path: premalo dana (${expected.size})")
                JsonParity.assertEqual(path, JsonPrimitive(expected.size), JsonPrimitive(actual.size))
                expected.indices.forEach { i ->
                    JsonParity.assertEqual("$path dan $i", expected[i], actual[i])
                }
            }
        }
    }
}
