package dev.trening.engine.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/** Svaki ulaz i izlaz iz parity fixture-a ulazi u Kotlin model i vraca se u isto JSON stablo (null = izostavljeno). */
@Tag("parity")
class ModelRoundTripTest {
    private inline fun <reified T> roundTrip(
        what: String,
        json: JsonElement,
    ): T {
        val model = EngineJson.decodeFromJsonElement<T>(json)
        val back = EngineJson.encodeToJsonElement(model)
        val diff = ModelFixtureSupport.firstDifference(json, back)
        assertNull(diff, "$what: $diff")
        // Dvostruki prolaz je stabilan (isti model posle citanja onoga sto je upisao).
        assertEquals(model, EngineJson.decodeFromJsonElement<T>(back), what)
        return model
    }

    private fun cases(prefix: String): List<String> = ModelFixtureSupport.files("parity", prefix)

    private fun obj(path: String): JsonObject = ModelFixtureSupport.load(path).jsonObject

    private fun str(e: JsonElement): String = e.jsonPrimitive.content

    @TestFactory
    fun `cycle fixture-i`(): List<DynamicTest> =
        cases("cycle-").map { f ->
            DynamicTest.dynamicTest(f) {
                val root = obj(f)
                roundTrip<CycleInput>("$f input", root.getValue("input"))
                val out = root.getValue("output")
                if (out !is JsonNull) roundTrip<GeneratedPlan>("$f output", out)
            }
        }

    @TestFactory
    fun `recompute fixture-i`(): List<DynamicTest> =
        cases("recompute-").map { f ->
            DynamicTest.dynamicTest(f) {
                val root = obj(f)
                roundTrip<CycleInput>("$f input", root.getValue("input"))
                roundTrip<List<PhaseHistoryEntry>>("$f history", root.getValue("history"))
                val out = root.getValue("output")
                if (out !is JsonNull) roundTrip<GeneratedPlan>("$f output", out)
            }
        }

    @TestFactory
    fun `testweek fixture-i`(): List<DynamicTest> =
        cases("testweek-").map { f ->
            DynamicTest.dynamicTest(f) {
                val root = obj(f)
                roundTrip<TestWeekInput>("$f input", root.getValue("input"))
                val out = root.getValue("output")
                if (out !is JsonNull) roundTrip<TestWeekPlan>("$f output", out)
            }
        }

    @Test
    fun `fixture greske ima output null`() {
        assertTrue(obj("parity/cycle-extra-invalid-date.json").getValue("output") is JsonNull)
    }

    @Test
    fun `sabloni, deload i test nedelja iz parity templates`() {
        for (name in listOf("letnji", "beast", "zimski")) {
            val t = obj("parity/templates/$name.json")
            roundTrip<List<TemplateWeek>>("$name weeks", t.getValue("weeks"))
            roundTrip<List<TemplateWeek>>("$name weeksWithoutAZ", t.getValue("weeksWithoutAZ"))
        }
        val byTemplate = obj("parity/templates/deload.json").getValue("byTemplate").jsonObject
        for ((name, v) in byTemplate) roundTrip<List<TemplateWeek>>("deload $name", v.jsonObject.getValue("weeks"))
        val testWeek = obj("parity/templates/test-week.json").getValue("getTestWeek").jsonArray
        for (c in testWeek) {
            val out = c.jsonObject["output"] ?: continue
            roundTrip<List<TestDaySpec>>(str(c.jsonObject.getValue("name")), out)
        }
    }

    @Test
    fun `blok specifikacije i izlazi iz parity blocks`() {
        val root = obj("parity/blocks.json")
        for ((name, table) in root.getValue("maxSets").jsonObject) roundTrip<MaxTable>("maxSets $name", table)
        val cases = root.getValue("cases").jsonArray
        assertTrue(cases.size > 1000)
        for (c in cases) {
            val o = c.jsonObject
            val name = str(o.getValue("name"))
            val specJson = o.getValue("spec")
            val spec = roundTrip<BlockSpec>("$name spec", specJson)
            assertEquals(str(specJson.jsonObject.getValue("kind")), spec.blockKind.code)
            val out = o.getValue("output")
            if (out !is JsonNull) roundTrip<GeneratedBlock>("$name output", out)
        }
    }

    @Test
    fun `peak, lestvica i extraSec se biraju po prisutnom polju`() {
        val peaks =
            listOf(
                """{"pct":0.4,"base":"Z","plus":1}""" to PctPeak::class,
                """{"volumeX":3.5,"repeatPeak":true}""" to VolumePeak::class,
                """{"sumPct":0.75}""" to SumPctPeak::class,
                """{"fixed":6}""" to FixedPeak::class,
            )
        for ((json, cls) in peaks) {
            val p = EngineJson.decodeFromString<PeakSpec>(json)
            assertEquals(cls, p::class)
            assertEquals(EngineJson.parseToJsonElement(json), EngineJson.encodeToJsonElement(p))
        }
        assertEquals(ToFailure(true), EngineJson.decodeFromString<LadderTarget>("""{"toFailure":true}"""))
        assertEquals(FixedPeak(4), EngineJson.decodeFromString<LadderTarget>("""{"fixed":4}"""))
        assertEquals(RestExtra.One(30), EngineJson.decodeFromString<RestExtra>("30"))
        assertEquals(RestExtra.PerGroup(listOf(30, 60)), EngineJson.decodeFromString<RestExtra>("[30,60]"))
        assertEquals("[30,60]", EngineJson.encodeToString<RestExtra>(RestExtra.PerGroup(listOf(30, 60))))
        assertEquals("30", EngineJson.encodeToString<RestExtra>(RestExtra.One(30)))
        assertTrue(runCatching { EngineJson.decodeFromString<PeakSpec>("""{"plus":1}""") }.isFailure)
        assertTrue(runCatching { EngineJson.decodeFromString<RestExtra>("""{"a":1}""") }.isFailure)
    }

    @Test
    fun `pauze bez polja i podrazumevane vrednosti`() {
        val rests: List<RestSpec> =
            EngineJson.decodeFromString(
                """[{"kind":"minimalna"},{"kind":"emom"},{"kind":"nema"},{"kind":"auto"},
                   {"kind":"do","sec":60},{"kind":"po_ponavljanju","perRepSec":5},{"kind":"active_rest"}]""",
            )
        val expected =
            listOf(
                RestSpec.Minimalna,
                RestSpec.Emom,
                RestSpec.Nema,
                RestSpec.Auto,
                RestSpec.Do(60),
                RestSpec.PoPonavljanju(5),
                RestSpec.ActiveRest(),
            )
        assertEquals(expected, rests)
        val week = EngineJson.decodeFromString<TemplateWeek>("""{"index":2,"phase":"x","days":[]}""")
        assertEquals("ceil", week.rounding)
        assertTrue(EngineJson.encodeToString(week).contains("\"rounding\":\"ceil\""))
        val block = GeneratedBlock(position = 0, kind = BlockKind.TEKST, restKind = RestKind.NEMA, items = emptyList())
        assertEquals(JsonObject(emptyMap()), block.meta)
    }

    @Test
    fun `nepoznato polje je greska`() {
        val bad = """{"exercise":"zgib","nepoznato":1}"""
        assertTrue(runCatching { EngineJson.decodeFromString<ItemSpec>(bad) }.isFailure)
    }

    @Test
    fun `uporedjivanje JSON stabala`() {
        val a = ModelFixtureSupport.load("parity/units.json")
        assertNull(ModelFixtureSupport.firstDifference(a, a))
        val x = EngineJson.parseToJsonElement("""{"a":[1,{"b":null}],"c":"s","d":1}""")
        val same = EngineJson.parseToJsonElement("""{"a":[1.0,{}],"c":"s","d":1.00}""")
        assertNull(ModelFixtureSupport.firstDifference(x, same))
        val diffs =
            listOf(
                """{"a":[1,{}],"c":"t","d":1}""",
                """{"a":[1],"c":"s","d":1}""",
                """{"a":[2,{}],"c":"s","d":1}""",
                """{"a":[1,{}],"c":"s"}""",
                """{"a":[1,{}],"c":"s","d":1,"e":1}""",
                """{"a":[1,{}],"c":5,"d":1}""",
                """{"a":{},"c":"s","d":1}""",
            ).map { ModelFixtureSupport.firstDifference(x, EngineJson.parseToJsonElement(it)) }
        assertTrue(diffs.all { it != null }, diffs.toString())
        assertEquals("$.c: s vs t", diffs.first())
    }
}
