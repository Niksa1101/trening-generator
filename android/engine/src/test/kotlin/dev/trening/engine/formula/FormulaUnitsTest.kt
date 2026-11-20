package dev.trening.engine.formula

import dev.trening.engine.model.ModelFixtureSupport
import dev.trening.engine.model.PyramidKind
import dev.trening.engine.model.fromCode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/**
 * Vektori iz `parity/units.json` (TS 1.1.0) za formule: svaki ulaz i izlaz mora biti isti kao u TS-u.
 * TS `RangeError` -> `IllegalArgumentException`. Slucajevi sa necelim MAX-om ili vrhom (TS ih odbija) ovde ne mogu
 * da se zadaju jer su parametri `Int`; test proverava da je ocekivana greska bas ta.
 */
@Tag("parity")
class FormulaUnitsTest {
    private val sections: JsonObject =
        ModelFixtureSupport
            .load("parity/units.json")
            .jsonObject
            .getValue("sections")
            .jsonObject

    private fun JsonObject.d(key: String): Double = getValue(key).jsonPrimitive.double

    private fun JsonObject.num(key: String): Int? =
        getValue(key)
            .jsonPrimitive.doubleOrNull
            ?.takeIf {
                it ==
                    Math.floor(it)
            }?.toInt()

    private fun JsonObject.ints(key: String): List<Int> =
        getValue(key).jsonArray.map { it.jsonPrimitive.double.toInt() }

    private fun JsonObject.kind(): PyramidKind =
        checkNotNull(fromCode<PyramidKind>(getValue("kind").jsonPrimitive.content))

    private fun JsonObject.flag(key: String): Boolean = getValue(key).jsonPrimitive.booleanOrNull == true

    private fun JsonElement.asDouble(): Double = jsonPrimitive.double

    /** Pokrece sve vektore odeljka; `block` vraca rezultat kao JSON broj/niz ili `null` kad tip ne moze da se zada. */
    private fun section(
        name: String,
        block: (JsonObject) -> Any?,
    ): List<DynamicTest> {
        val cases = sections.getValue(name).jsonArray
        assertTrue(cases.isNotEmpty(), "Odeljak $name je prazan")
        return cases.map { c ->
            val case = c.jsonObject
            DynamicTest.dynamicTest("$name: ${case.getValue("name").jsonPrimitive.content}") {
                val input = case.getValue("input").jsonObject
                val error = case["error"]
                if (error != null) {
                    assertEquals(
                        "RangeError",
                        error.jsonObject
                            .getValue("type")
                            .jsonPrimitive.content,
                    )
                    // IllegalArgumentException ili necelobrojni argument koji tip ne dozvoljava.
                    val outcome = runCatching { block(input) }
                    val thrown = outcome.exceptionOrNull()
                    if (thrown == null) {
                        assertTrue(outcome.getOrNull() === UNREPRESENTABLE, "Ocekivana greska: $outcome")
                    } else {
                        assertTrue(thrown is IllegalArgumentException, "Ocekivana greska: $outcome")
                        val message =
                            error.jsonObject
                                .getValue("message")
                                .jsonPrimitive.content
                        assertEquals(message, thrown.message, case.getValue("name").toString())
                    }
                } else {
                    val expected = case.getValue("output")
                    assertEquals(expectedValue(expected), block(input), case.getValue("name").toString())
                }
            }
        }
    }

    private fun expectedValue(e: JsonElement): Any? =
        when (e) {
            is JsonNull -> null
            is JsonArray -> e.map { it.jsonPrimitive.double }
            is JsonPrimitive -> e.double
            else -> error("Neocekivan oblik $e")
        }

    private fun listOfDoubles(l: List<Int>): List<Double> = l.map { it.toDouble() }

    @TestFactory
    fun normalize() = section("normalize") { normalize(it.d("x")) }

    @TestFactory
    fun roundPct() = section("roundPct") { roundPct(it.d("x")) }

    @TestFactory
    fun ceilSafe() = section("ceilSafe") { ceilSafe(it.d("x")).toDouble() }

    @TestFactory
    fun reps() =
        section("reps") { i ->
            val max = i.num("max") ?: return@section UNREPRESENTABLE
            reps(i.d("p"), max).toDouble()
        }

    @TestFactory
    fun descendingCount() =
        section("descendingCount") { i ->
            descendingCount(i.d("pBottom"), i.d("pTop"), i.d("step")).toDouble()
        }

    @TestFactory
    fun descendingFromBottom() =
        section("descendingFromBottom") { i ->
            val sets = if ("sets" in i) i.num("sets") else null
            val max = i.num("max") ?: return@section UNREPRESENTABLE
            listOfDoubles(descendingFromBottom(i.d("pBottom"), i.d("pTop"), i.d("step"), max, sets))
        }

    @TestFactory
    fun pyramidScheme() =
        section("pyramidScheme") { i ->
            val peak = i.num("peak") ?: return@section UNREPRESENTABLE
            listOfDoubles(pyramidScheme(peak, i.kind(), i.num("step") ?: 1, i.flag("repeatPeak")))
        }

    @TestFactory
    fun pyramidPeakByVolume() =
        section("pyramidPeakByVolume") { i ->
            pyramidPeakByVolume(i.d("targetVolume"), i.kind(), i.num("step") ?: 1, i.flag("repeatPeak")).toDouble()
        }

    @TestFactory
    fun ladderPeakByPercent() =
        section("ladderPeakByPercent") { i -> ladderPeakByPercent(i.d("p"), i.num("max") ?: 0).toDouble() }

    @TestFactory
    fun peakBySumPct() =
        section("peakBySumPct") { i ->
            peakBySumPct(i.d("p"), i.num("max") ?: 0, i.kind(), i.flag("repeatPeak")).toDouble()
        }

    @TestFactory
    fun scaleScheme() = section("scaleScheme") { i -> listOfDoubles(scaleScheme(i.ints("scheme"), i.d("factor"))) }

    @TestFactory
    fun restPerRep() =
        section("restPerRep") { i ->
            restPerRep(i.num("repCount") ?: 0, i.num("perRepSec") ?: 0, i.num("extraSec") ?: 0).toDouble()
        }

    @TestFactory
    fun myoTotals() = section("myoTotals") { i -> listOfDoubles(myoTotals(i.ints("mains"), i.ints("tail"))) }

    @TestFactory
    fun volumeMaxUnits() = section("volumeMaxUnits") { i -> volumeMaxUnits(i.num("sets") ?: 0, i.d("p")) }

    @TestFactory
    fun schemeMaxUnits() = section("schemeMaxUnits") { i -> schemeMaxUnits(i.ints("scheme"), i.num("max") ?: 0) }

    @TestFactory
    fun scaleSets() = section("scaleSets") { i -> scaleSets(i.num("sets") ?: 0, i.d("v")).toDouble() }

    @TestFactory
    fun scalePeak() = section("scalePeak") { i -> scalePeak(i.d("peak"), i.d("v")) }

    @Test
    fun `necelobrojni argumenti su stvarno u fixture-u i tip ih iskljucuje`() {
        // TS odbija reps(0.5, 1.5); u Kotlinu max: Int ne moze da bude 1.5, pa je ta greska nemoguca po tipu.
        val bad =
            sections
                .getValue("reps")
                .jsonArray
                .map { it.jsonObject }
                .filter { "error" in it }
        assertTrue(bad.any { it.getValue("input").jsonObject.d("max") % 1.0 != 0.0 })
        assertThrows(IllegalArgumentException::class.java) { reps(0.5, -1) }
        assertThrows(IllegalArgumentException::class.java) { reps(-0.1, 10) }
    }

    private companion object {
        /** Znak da vektor ne moze da se izrazi Kotlin tipovima (necelobrojni "ceo broj"). */
        val UNREPRESENTABLE = Any()
    }
}
