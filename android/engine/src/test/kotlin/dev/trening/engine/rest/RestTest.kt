package dev.trening.engine.rest

import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.TemplateId
import dev.trening.engine.testing.Fixtures
import dev.trening.engine.testing.JsonComparator
import dev.trening.engine.testing.Parity
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/** Port `rest.test.ts` + vektori `units.json` (`defaultRest`, `resolveRest`, `applyRestFactor`, `formatRest`...). */
class RestTest {
    private val sections: JsonObject =
        Fixtures.jsonObject("parity/units.json").getValue("sections").jsonObject

    private fun q(
        blockKind: BlockKind = BlockKind.RAVNE,
        exercises: List<ExerciseCode> = listOf(ExerciseCode.ZGIB),
        template: TemplateId? = null,
        pct: Double? = null,
        sets: Int? = null,
        max: Boolean = false,
    ) = RestQuery(blockKind, template, pct, exercises, sets, max)

    private fun fixed(
        sec: Int,
        maxSec: Int? = null,
    ): RestSpec = RestSpec.Fiksna(sec, maxSec)

    private fun spec(element: JsonElement): RestSpec = EngineJson.decodeFromJsonElement(RestSpec.serializer(), element)

    private fun value(element: JsonElement): RestValue =
        EngineJson.decodeFromJsonElement(RestValue.serializer(), element)

    private fun assertJsonEquals(
        expected: JsonElement,
        actual: JsonElement,
        what: String,
    ) {
        val diff = JsonComparator.firstDifference(expected, actual)
        assertNull(diff, "$what: $diff")
    }

    private fun vectors(
        section: String,
        block: (input: JsonObject, output: JsonElement) -> Unit,
    ): List<DynamicTest> {
        val cases = sections.getValue(section).jsonArray.map { it.jsonObject }
        assertTrue(cases.isNotEmpty(), "Odeljak $section je prazan")
        return cases.filter { "error" !in it }.map { c ->
            DynamicTest.dynamicTest(c.getValue("name").jsonPrimitive.content) {
                block(c.getValue("input").jsonObject, c.getValue("output"))
            }
        }
    }

    // --- paritet (units.json)

    @TestFactory
    @Parity
    fun defaultRest() =
        vectors("defaultRest") { input, output ->
            val query = EngineJson.decodeFromJsonElement(RestQuery.serializer(), input)
            val actual = EngineJson.encodeToJsonElement(RestSpec.serializer(), defaultRest(query))
            assertJsonEquals(output, actual, input.toString())
        }

    @TestFactory
    @Parity
    fun resolveRest() =
        vectors("resolveRest") { input, output ->
            val query = EngineJson.decodeFromJsonElement(RestQuery.serializer(), input.getValue("query"))
            val actual = resolveRest(spec(input.getValue("spec")), query)
            assertEquals(value(output), actual)
        }

    @TestFactory
    @Parity
    fun applyRestFactor() =
        vectors("applyRestFactor") { input, output ->
            val rest = value(input.getValue("rest"))
            val actual = applyRestFactor(rest, input.getValue("factor").jsonPrimitive.double)
            assertEquals(value(output), actual)
        }

    @TestFactory
    @Parity
    fun applyRestFactorRejectsNonPositive() =
        sections
            .getValue("applyRestFactor")
            .jsonArray
            .map { it.jsonObject }
            .filter { "error" in it }
            .map { c ->
                DynamicTest.dynamicTest(c.getValue("name").jsonPrimitive.content) {
                    assertEquals(
                        "RangeError",
                        c
                            .getValue("error")
                            .jsonObject
                            .getValue("type")
                            .jsonPrimitive.content,
                    )
                    val input = c.getValue("input").jsonObject
                    val thrown =
                        assertThrows(IllegalArgumentException::class.java) {
                            applyRestFactor(
                                value(input.getValue("rest")),
                                input.getValue("factor").jsonPrimitive.double,
                            )
                        }
                    val message =
                        c
                            .getValue("error")
                            .jsonObject
                            .getValue("message")
                            .jsonPrimitive.content
                    assertEquals(message, thrown.message)
                }
            }

    @TestFactory
    @Parity
    fun roundRestSec() =
        vectors("roundRestSec") { input, output ->
            assertEquals(output.jsonPrimitive.int, roundRestSec(input.getValue("sec").jsonPrimitive.double))
        }

    @TestFactory
    @Parity
    fun scaleSec() =
        vectors("scaleSec") { input, output ->
            val sec = input.getValue("sec").jsonPrimitive.intOrNull
            assertEquals(output.jsonPrimitive.intOrNull, scaleSec(sec, input.getValue("factor").jsonPrimitive.double))
        }

    @TestFactory
    @Parity
    fun formatRest() =
        vectors("formatRest") { input, output ->
            val emom = input["emomIntervalSec"]?.jsonPrimitive?.intOrNull
            assertEquals(output.jsonPrimitive.content, formatRest(value(input.getValue("rest")), emom))
        }

    // --- port rest.test.ts: pauze po tipu bloka (Sistem 5)

    private fun check(
        name: String,
        query: RestQuery,
        expected: RestSpec,
    ) = assertEquals(expected, defaultRest(query), name)

    @Test
    fun `ravne serije i AZ`() {
        check("ravne >= 60% zgib", q(pct = 0.6), fixed(300))
        check("zgib >= 90% -> 360s", q(pct = 0.9), fixed(360))
        check("propadanje 90% -> 300s", q(pct = 0.9, exercises = listOf(ExerciseCode.PROPADANJE)), fixed(300))
        check("Beast ravne 70-75% -> 300s", q(pct = 0.75, template = TemplateId.BEAST), fixed(300))
        val az = listOf(ExerciseCode.APSOLUTNI_ZGIB)
        check("AZ serije 70% -> 120-150s", q(pct = 0.7, exercises = az), fixed(120, 150))
        check("AZ 90% -> 150-180s", q(pct = 0.9, exercises = az), fixed(150, 180))
        check("AZ x MAX Letnji -> 150s", q(max = true, exercises = az, template = TemplateId.LETNJI), fixed(150))
        check("AZ x MAX Beast -> 240s", q(max = true, exercises = az, template = TemplateId.BEAST), fixed(240))
    }

    @Test
    fun `Zimski i lake pomocne serije`() {
        check("Zimski ravne 60-75% -> 120s", q(pct = 0.6, template = TemplateId.ZIMSKI, sets = 4), fixed(120))
        check("Zimski 3 serije 40-70% -> 180s", q(pct = 0.6, template = TemplateId.ZIMSKI, sets = 3), fixed(180))
        check(
            "Zimski top serije Zs -> 180s",
            q(blockKind = BlockKind.TOP_BACKOFF, pct = 0.8, template = TemplateId.ZIMSKI),
            fixed(180),
        )
        check(
            "Beast sklek 40% x 8 -> 90s",
            q(pct = 0.4, sets = 8, template = TemplateId.BEAST, exercises = listOf(ExerciseCode.SKLEK)),
            fixed(90),
        )
        check("lake pomocne: A 30% -> 90s", q(pct = 0.3, exercises = listOf(ExerciseCode.AUSTRALIJSKI_ZGIB)), fixed(90))
        check(
            "lake pomocne: incline 30% -> 60s",
            q(pct = 0.3, exercises = listOf(ExerciseCode.INCLINE_SKLEK)),
            fixed(60),
        )
    }

    @Test
    fun `superseti, kompleksi i noge`() {
        val pair = listOf(ExerciseCode.ZGIB, ExerciseCode.PROPADANJE)
        val triple = listOf(ExerciseCode.ZGIB, ExerciseCode.PROPADANJE, ExerciseCode.SKLEK)
        check("superset 2 vezbe 40% -> 180s", q(BlockKind.SUPERSET, pair, pct = 0.4), fixed(180))
        check("superset 2 vezbe 45-50% -> 180-240s", q(BlockKind.SUPERSET, pair, pct = 0.5), fixed(180, 240))
        check("kompleks 3 vezbe x 7 -> 120-180s", q(BlockKind.KOMPLEKS, triple, sets = 7), fixed(120, 180))
        check("kompleks 3 vezbe x 9 -> 60-120s", q(BlockKind.KOMPLEKS, triple, sets = 9), fixed(60, 120))
        val withAz = listOf(ExerciseCode.APSOLUTNI_ZGIB, ExerciseCode.PROPADANJE)
        check("kompleks sa AZ -> 150-180s", q(BlockKind.KOMPLEKS, withAz, sets = 6), fixed(150, 180))
        val legs = listOf(ExerciseCode.BUGARSKI_CUCANJ, ExerciseCode.ZAKORAK)
        check("noge -> 60s", q(BlockKind.SUPERSET, legs), fixed(60))
        check("glute bridge -> 45s", q(exercises = listOf(ExerciseCode.GLUTE_BRIDGE)), fixed(45))
        check("jednonozni glute bridge -> 45s", q(exercises = listOf(ExerciseCode.GLUTE_BRIDGE_1N)), fixed(45))
    }

    @Test
    fun `vrste bloka koje odredjuju pauzu`() {
        check("talas -> 5s po pon.", q(BlockKind.TALAS), RestSpec.PoPonavljanju(perRepSec = 5))
        check("silazna piramida -> Do 60s", q(BlockKind.PIRAMIDA_SILAZNA), RestSpec.Do(60))
        check("lestvica (Beast) -> Do 90s", q(BlockKind.LESTVICA), RestSpec.Do(90))
        val az = listOf(ExerciseCode.APSOLUTNI_ZGIB)
        check("AZ lestvica do otkaza -> Do 150s", q(BlockKind.LESTVICA, az, max = true), RestSpec.Do(150))
        check("puna piramida -> min", q(BlockKind.PIRAMIDA_PUNA), RestSpec.Minimalna)
        check("silazne -> min", q(BlockKind.SILAZNE), RestSpec.Minimalna)
        check("kruzni -> min", q(BlockKind.KRUZNI), RestSpec.Minimalna)
        check("EMOM -> ostatak intervala", q(BlockKind.EMOM), RestSpec.Emom)
        check("JR -> active rest", q(BlockKind.JR), RestSpec.ActiveRest())
        check("ladder -> active rest", q(BlockKind.LADDER), RestSpec.ActiveRest())
        check("active_rest -> active rest", q(BlockKind.ACTIVE_REST), RestSpec.ActiveRest())
        check("myo -> 180s", q(BlockKind.MYO), fixed(180))
        check("TH/BH -> 180s", q(BlockKind.TH_BH), fixed(180))
        check("penalty -> 120s", q(BlockKind.PENALTY), fixed(120))
        check("tempo -> 120-180s", q(BlockKind.TEMPO), fixed(120, 180))
        check("tekst -> nema", q(BlockKind.TEKST, emptyList()), RestSpec.Nema)
        check("test -> nema", q(BlockKind.TEST, emptyList()), RestSpec.Nema)
        check("ABS -> min", q(BlockKind.ABS, listOf(ExerciseCode.CRUNCH)), RestSpec.Minimalna)
        check("HIIT -> min", q(BlockKind.HIIT, listOf(ExerciseCode.HIGH_KNEES)), RestSpec.Minimalna)
    }

    // --- port rest.test.ts: razresavanje i faktor pauze (Sistem 13.3)

    @Test
    fun `resolveRest za sve vrste`() {
        val base = q()
        assertEquals(RestValue(RestKind.FIKSNA, sec = 120, maxSec = 150), resolveRest(fixed(120, 150), base))
        assertEquals(RestValue(RestKind.DO, sec = 60), resolveRest(RestSpec.Do(60), base))
        assertEquals(
            RestValue(RestKind.PO_PONAVLJANJU, perRepSec = 5, extraSec = 30),
            resolveRest(RestSpec.PoPonavljanju(5, 30), base),
        )
        assertNull(resolveRest(RestSpec.PoPonavljanju(5), base).extraSec)
        assertEquals(
            RestValue(RestKind.ACTIVE_REST, sec = 120, text = "čučanj"),
            resolveRest(RestSpec.ActiveRest(120, "čučanj"), base),
        )
        assertEquals(RestValue(RestKind.ACTIVE_REST), resolveRest(RestSpec.ActiveRest(), base))
        assertEquals(RestKind.MINIMALNA, resolveRest(RestSpec.Minimalna, base).kind)
        assertEquals(RestKind.EMOM, resolveRest(RestSpec.Emom, base).kind)
        assertEquals(RestKind.NEMA, resolveRest(RestSpec.Nema, base).kind)
        assertEquals(RestValue(RestKind.FIKSNA, sec = 360), resolveRest(RestSpec.Auto, q(pct = 0.9)))
    }

    @Test
    fun `faktor 1 je identitet, x1_5 i x1_25 zaokruzuju nagore na 5s`() {
        val r = resolveRest(fixed(120, 150), q())
        assertSame(r, applyRestFactor(r, 1.0))
        assertEquals(RestValue(RestKind.FIKSNA, sec = 180, maxSec = 225), applyRestFactor(r, 1.5))
        assertEquals(RestValue(RestKind.FIKSNA, sec = 150, maxSec = 190), applyRestFactor(r, 1.25))
        val p = resolveRest(RestSpec.PoPonavljanju(5, 30), q())
        assertEquals(RestValue(RestKind.PO_PONAVLJANJU, perRepSec = 8, extraSec = 45), applyRestFactor(p, 1.5))
        assertThrows(IllegalArgumentException::class.java) { applyRestFactor(r, 0.0) }
        assertThrows(IllegalArgumentException::class.java) { applyRestFactor(r, -1.0) }
        assertThrows(IllegalArgumentException::class.java) { applyRestFactor(r, Double.NaN) }
        assertEquals(60, roundRestSec(56.25))
        assertEquals(45, roundRestSec(45.0))
        assertEquals(45, scaleSec(30, 1.5))
        assertNull(scaleSec(null, 1.5))
        assertEquals(33, scaleSec(33, 1.0))
    }

    @Test
    fun `prikaz (PRD F4_5)`() {
        fun f(
            spec: RestSpec,
            emom: Int? = null,
        ) = formatRest(resolveRest(spec, q()), emom)
        assertEquals("300s", f(fixed(300)))
        assertEquals("120–150s", f(fixed(120, 150)))
        assertEquals("Do 90s", f(RestSpec.Do(90)))
        assertEquals("min", f(RestSpec.Minimalna))
        assertEquals("EMOM 40s", f(RestSpec.Emom, 40))
        assertEquals("EMOM", f(RestSpec.Emom))
        assertEquals("EMOM", f(RestSpec.Emom, 0))
        assertEquals("5s po pon.", f(RestSpec.PoPonavljanju(5)))
        assertEquals("active rest 120s", f(RestSpec.ActiveRest(120)))
        assertEquals("active rest", f(RestSpec.ActiveRest()))
        assertEquals("active rest", f(RestSpec.ActiveRest(0)))
        assertEquals("", f(RestSpec.Nema))
    }

    @Test
    fun `defaultRest bez procenta i bez vezbi`() {
        // pct = null se racuna kao 0 (kao TS `q.pct ?? 0`); prazna lista vezbi nije "noge".
        check("bez pct -> lake pomocne", q(exercises = emptyList()), fixed(60))
        check("bez pct, zgib -> 90s", q(), fixed(90))
    }
}
