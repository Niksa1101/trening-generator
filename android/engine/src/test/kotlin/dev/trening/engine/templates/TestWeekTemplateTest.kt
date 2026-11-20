package dev.trening.engine.templates

import dev.trening.engine.bases.RIR_BONUS
import dev.trening.engine.bases.testedCodes
import dev.trening.engine.legacy.expandTestWeekBlock
import dev.trening.engine.legacy.expandTestWeekBlocks
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DayType
import dev.trening.engine.model.EffectiveMax
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MaxSource
import dev.trening.engine.model.ModelFixtureSupport
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestDaySpec
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.blockKind
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** Test nedelja, retest i lakat varijanta: TS fixture `parity/templates/test-week.json` i port `test-week.test.ts`. */
class TestWeekTemplateTest {
    private val fixture = ModelFixtureSupport.load("parity/templates/test-week.json").jsonObject

    private fun schedule(slots: String): Schedule =
        ScheduleDay.entries.zip(slots.toList()).associate { (d, c) ->
            d to
                when (c) {
                    'U' -> ScheduleSlot.UPPER
                    'N' -> ScheduleSlot.NOGE
                    else -> ScheduleSlot.ODMOR
                }
        }

    private val default = schedule("UNOUNUO")

    private fun week(
        kind: TestWeekKind,
        goal: Goal? = null,
        nextGoal: Goal? = null,
        elbow: Boolean = false,
        schedule: Schedule? = null,
    ) = TestWeekTemplate.days(TestWeekOptions(kind, goal, nextGoal, elbow, schedule))

    private fun goalOf(e: JsonElement?): Goal? =
        e?.jsonPrimitive?.content?.let { c -> Goal.entries.first { it.code == c } }

    // --- paritet sa TS

    @Test
    @Tag("parity")
    fun `getTestWeek jednak TS izlazu za sve fixture slucajeve`() {
        val cases = fixture.getValue("getTestWeek").jsonArray
        assertTrue(cases.size >= 30)
        for (c in cases) {
            val case = c.jsonObject
            val name = case.getValue("name").jsonPrimitive.content
            val inp = case.getValue("input").jsonObject
            val options =
                TestWeekOptions(
                    kind =
                        if (inp.getValue("kind").jsonPrimitive.content ==
                            "retest"
                        ) {
                            TestWeekKind.RETEST
                        } else {
                            TestWeekKind.TEST
                        },
                    goal = goalOf(inp["goal"]),
                    nextGoal = goalOf(inp["nextGoal"]),
                    elbowMode = inp.getValue("elbowMode").jsonPrimitive.boolean,
                    schedule = inp["schedule"]?.jsonObject?.let { scheduleOf(it) },
                )
            val error = case["error"]?.jsonObject
            if (error != null) {
                val e = assertThrows<EngineException>(name) { TestWeekTemplate.days(options) }
                assertEquals(error.getValue("code").jsonPrimitive.content, e.code, name)
                assertEquals(error.getValue("message").jsonPrimitive.content, e.message, name)
            } else {
                val actual =
                    EngineJson.encodeToJsonElement(
                        ListSerializer(TestDaySpec.serializer()),
                        TestWeekTemplate.days(options),
                    )
                assertNull(ModelFixtureSupport.firstDifference(case.getValue("output"), actual), name)
            }
        }
    }

    private fun scheduleOf(o: JsonObject): Schedule =
        o.entries.associate { (k, v) ->
            ScheduleDay.entries.first { it.code == k } to
                ScheduleSlot.entries.first { it.code == v.jsonPrimitive.content }
        }

    @Test
    @Tag("parity")
    fun `TEST_DEFS, ELBOW_EXCLUDED_TESTS i testInstructions jednaki TS`() {
        val defs = fixture.getValue("TEST_DEFS").jsonObject
        assertEquals(TEST_DEFS.keys.map { it.code }.sorted(), defs.keys.sorted())
        for ((code, d) in defs) {
            val def = TEST_DEFS.getValue(TestCode.entries.first { it.code == code })
            val o = d.jsonObject
            assertEquals(o.getValue("exercise").jsonPrimitive.content, def.exercise.code, code)
            assertEquals(o.getValue("protocol").jsonPrimitive.content, def.protocol.code, code)
            assertEquals(o.getValue("name").jsonPrimitive.content, def.name, code)
            assertEquals(o["paused"]?.jsonPrimitive?.boolean ?: false, def.paused, code)
            assertEquals(o["perLeg"]?.jsonPrimitive?.boolean ?: false, def.perLeg, code)
            assertEquals(o["pull"]?.jsonPrimitive?.boolean ?: false, def.pull, code)
            assertEquals(o["intervalSec"]?.jsonPrimitive?.content?.toInt(), def.intervalSec, code)
        }
        assertEquals(
            fixture.getValue("ELBOW_EXCLUDED_TESTS").jsonArray.map { it.jsonPrimitive.content },
            ELBOW_EXCLUDED_TESTS.map { it.code },
        )
        val instructions = fixture.getValue("testInstructions").jsonArray
        assertEquals(30, instructions.size)
        for (c in instructions) {
            val case = c.jsonObject
            val inp = case.getValue("input").jsonObject
            val code = TestCode.entries.first { it.code == inp.getValue("code").jsonPrimitive.content }
            val rir = inp["rir"]?.jsonPrimitive?.content?.toInt()
            assertEquals(
                case.getValue("output").jsonPrimitive.content,
                testInstructions(code, rir),
                case.getValue("name").jsonPrimitive.content,
            )
        }
    }

    // --- port test-week.test.ts: normalna test nedelja

    @Test
    fun `normalna nedelja - dani 1-6 testovi redom, dan 7 odmor, bez burpija za izgled`() {
        val w = week(TestWeekKind.TEST, goal = Goal.IZGLED)
        assertEquals(List(6) { DayType.TEST } + DayType.ODMOR, w.map { it.dayType })
        assertEquals((1..7).toList(), w.map { it.day })
        assertEquals(
            listOf(
                listOf(TestCode.AZ, TestCode.P, TestCode.A),
                listOf(TestCode.Z, TestCode.Ps),
                listOf(TestCode.Zs, TestCode.B),
                listOf(TestCode.Ns, TestCode.S),
                listOf(TestCode.N, TestCode.BEEP_P),
                listOf(TestCode.BEEP_Z, TestCode.BEEP_S),
                emptyList(),
            ),
            w.map { it.tests },
        )
        assertEquals(testedCodes(), w.flatMap { it.tests })
        assertEquals("Testovi: apsolutni zgib, propadanje, australijski zgib", w[0].title)
        assertEquals(listOf(BlockKind.TEKST), w[6].blocks.map { it.blockKind })
        assertTrue(w.all { it.weekday == null })
    }

    @Test
    fun `burpi samo za izdrzljivost, na danu 3`() {
        val w = week(TestWeekKind.TEST, goal = Goal.IZDRZLJIVOST)
        assertEquals(listOf(TestCode.Zs, TestCode.B, TestCode.BUR), w[2].tests)
        assertTrue(w.flatMap { it.tests }.containsAll(testedCodes(includeBurpi = true)))
        assertFalse(week(TestWeekKind.TEST, goal = Goal.MAX).flatMap { it.tests }.contains(TestCode.BUR))
    }

    @Test
    fun `test blokovi - bez stavki, protokol i uputstvo, beep sa EMOM intervalom`() {
        val w = week(TestWeekKind.TEST, goal = Goal.MAX)
        val tests = w.flatMap { expandTestWeekBlocks(it.blocks, emptyMap()) }.filter { it.kind == BlockKind.TEST }
        assertEquals(13, tests.size)
        for (b in tests) {
            assertTrue(b.items.isEmpty())
            assertTrue(b.text.orEmpty().length > 10)
            assertEquals(JsonNull, b.meta["previous"])
        }
        val beeps = tests.filter { (it.meta["protocol"] as JsonPrimitive).content == "beep" }
        assertEquals(
            listOf(Triple("BEEP_P", 45, null), Triple("BEEP_Z", 60, null), Triple("BEEP_S", 30, null)),
            beeps.map { Triple((it.meta["testCode"] as JsonPrimitive).content, it.emomIntervalSec, it.sets) },
        )
        assertTrue(beeps.all { it.restKind == RestKind.EMOM })
        val b = tests.first { (it.meta["testCode"] as JsonPrimitive).content == "B" }
        assertEquals("max_60s", (b.meta["protocol"] as JsonPrimitive).content)
        assertEquals(JsonPrimitive(true), b.meta["perLeg"])
        assertEquals(RestKind.NEMA, b.restKind)
        assertEquals(1, b.sets)
        val zs = tests.first { (it.meta["testCode"] as JsonPrimitive).content == "Zs" }
        assertEquals("Test: Zgib", zs.label)
        assertEquals(JsonPrimitive(true), zs.meta["paused"])
        assertEquals(JsonPrimitive("zgib"), zs.meta["exerciseCode"])
        assertTrue(testInstructions(TestCode.BEEP_S).contains("EMOM 30s"))
        assertTrue(testInstructions(TestCode.AZ).contains("upiši 0"))
        assertTrue(testInstructions(TestCode.S).contains("manje od 15"))
        assertTrue(testInstructions(TestCode.B).contains("slabiju nogu"))
        assertTrue(testInstructions(TestCode.BUR).contains("MAX za 60s"))
    }

    // --- retest

    @Test
    fun `retest - isti redosled, burpi samo ako je sledeci cilj izdrzljivost`() {
        val without = week(TestWeekKind.RETEST, nextGoal = Goal.MAX)
        val with = week(TestWeekKind.RETEST, goal = Goal.MAX, nextGoal = Goal.IZDRZLJIVOST)
        assertEquals(testedCodes(), without.flatMap { it.tests })
        assertTrue(with.flatMap { it.tests }.contains(TestCode.BUR))
        // Cilj tekuceg ciklusa ne odlucuje o burpiju na retestu.
        assertFalse(week(TestWeekKind.RETEST, goal = Goal.IZDRZLJIVOST).flatMap { it.tests }.contains(TestCode.BUR))
        val text = without[6].blocks.single() as BlockSpec.Tekst
        assertTrue(text.text.contains("nove maxeve"))
    }

    @Test
    fun `retest - prethodni max i guma u meta`() {
        val z = week(TestWeekKind.RETEST, nextGoal = Goal.IZGLED)[1].blocks[0]
        val maxes = mapOf(TestCode.Z to EffectiveMax(TestCode.Z, 45, MaxSource.TESTIRANO, raw = 45, band = "crvena"))
        val b = expandTestWeekBlock(z, maxes, 0)
        assertEquals(JsonPrimitive("Z"), b.meta["testCode"])
        assertEquals(JsonPrimitive(45), b.meta["previous"])
        assertEquals(JsonPrimitive("crvena"), b.meta["band"])
    }

    // --- lakat varijanta

    @Test
    fun `lakat - podrazumevani raspored, testovi samo na upper danima, vuca sa 2 u rezervi`() {
        val w = week(TestWeekKind.TEST, goal = Goal.IZGLED, elbow = true, schedule = default)
        assertEquals(
            listOf(
                Triple(ScheduleDay.PON, 1, listOf(TestCode.Z, TestCode.S)),
                Triple(ScheduleDay.UTO, 2, emptyList()),
                Triple(ScheduleDay.SRE, 3, emptyList()),
                Triple(ScheduleDay.CET, 4, listOf(TestCode.A, TestCode.B)),
                Triple(ScheduleDay.PET, 5, emptyList()),
                Triple(ScheduleDay.SUB, 6, listOf(TestCode.N, TestCode.BEEP_S)),
                Triple(ScheduleDay.NED, 7, emptyList()),
            ),
            w.map { Triple(it.weekday, it.day, it.tests) },
        )
        val all = w.flatMap { it.tests }
        assertTrue(all.none { it in ELBOW_EXCLUDED_TESTS })
        assertEquals(testedCodes(elbowMode = true).sorted(), all.sorted())
        for (d in w) {
            val upper = default.getValue(checkNotNull(d.weekday)) == ScheduleSlot.UPPER
            assertEquals(if (upper) DayType.TEST else DayType.ODMOR, d.dayType)
        }
        val blocks = w.flatMap { it.blocks }.filterIsInstance<BlockSpec.Test>()
        assertEquals(
            listOf(TestCode.Z to RIR_BONUS, TestCode.A to RIR_BONUS, TestCode.N to RIR_BONUS),
            blocks.filter { it.rir != null }.map { it.test to it.rir },
        )
        assertTrue(blocks.first { it.test == TestCode.Z }.text.contains("2 ponavljanja u rezervi"))
        assertEquals(1, w[6].blocks.size)
        assertTrue(w[1].blocks.isEmpty())
    }

    @Test
    fun `lakat - burpi uz B, dva i cetiri upper dana`() {
        val two = week(TestWeekKind.RETEST, nextGoal = Goal.IZDRZLJIVOST, elbow = true, schedule = schedule("UNOOUNO"))
        assertEquals(
            listOf(
                ScheduleDay.PON to listOf(TestCode.Z, TestCode.N, TestCode.S),
                ScheduleDay.PET to listOf(TestCode.A, TestCode.B, TestCode.BUR, TestCode.BEEP_S),
            ),
            two.filter { it.dayType == DayType.TEST }.map { it.weekday to it.tests },
        )
        val four = week(TestWeekKind.TEST, elbow = true, schedule = schedule("UNUOUNU"))
        assertEquals(
            listOf(
                ScheduleDay.PON to listOf(TestCode.Z, TestCode.S),
                ScheduleDay.SRE to listOf(TestCode.A, TestCode.B),
                ScheduleDay.PET to listOf(TestCode.N),
                ScheduleDay.NED to listOf(TestCode.BEEP_S),
            ),
            four.filter { it.dayType == DayType.TEST }.map { it.weekday to it.tests },
        )
    }

    @Test
    fun `lakat - nikad dva dana vuce zaredom, trazi raspored sa upper danom`() {
        assertThrows<EngineException> { week(TestWeekKind.TEST, elbow = true, schedule = schedule("UUNOUNO")) }
        assertTrue(
            assertThrows<EngineException> {
                week(TestWeekKind.TEST, elbow = true)
            }.message.orEmpty().contains("raspored"),
        )
        assertTrue(
            assertThrows<EngineException> { week(TestWeekKind.TEST, elbow = true, schedule = schedule("NONOOOO")) }
                .message
                .orEmpty()
                .contains("upper"),
        )
        // Prelaz ned -> pon se racuna kao zaredom.
        assertTrue(
            assertThrows<EngineException> { week(TestWeekKind.TEST, elbow = true, schedule = schedule("UNOUNOU")) }
                .message
                .orEmpty()
                .contains("zaredom"),
        )
        // Upper dani zaredom su u redu ako samo jedan nosi vucu (ned: samo beep S).
        week(TestWeekKind.TEST, elbow = true, schedule = schedule("UNUNUOU"))
    }

    @Test
    fun `beep test bez intervala je greska u specifikaciji`() {
        val spec = BlockSpec.Test(TestCode.BEEP_S, ExerciseCode.SKLEK, TestProtocol.BEEP, text = "x")
        val e = assertThrows<EngineException> { expandTestWeekBlock(spec, emptyMap(), 0) }
        assertEquals("invalid_spec", e.code)
        val bad = spec.copy(intervalSec = 0)
        assertEquals("invalid_spec", assertThrows<EngineException> { expandTestWeekBlock(bad, emptyMap(), 0) }.code)
    }

    @Test
    fun `blok koji nije test ni tekst nije dozvoljen u test nedelji, tekst nosi vezbu u meta`() {
        val e = assertThrows<EngineException> { expandTestWeekBlock(BlockSpec.ActiveRest(text = "x"), emptyMap(), 0) }
        assertEquals("invalid_spec", e.code)
        val t = expandTestWeekBlock(BlockSpec.Tekst("odmor", exercise = ExerciseCode.ZGIB, label = "L"), emptyMap(), 3)
        assertEquals(3, t.position)
        assertEquals("L", t.label)
        assertEquals(JsonPrimitive("zgib"), t.meta["exerciseCode"])
        assertEquals(JsonObject(mapOf("exerciseCode" to JsonPrimitive("zgib"))), t.meta)
    }

    // --- izgradnja jednom

    @Test
    fun `normalna nedelja se gradi jednom - ista instanca za isti ulaz`() {
        val a = week(TestWeekKind.TEST, goal = Goal.IZGLED)
        assertSame(a, week(TestWeekKind.TEST, goal = Goal.MAX))
        assertSame(
            week(TestWeekKind.RETEST, nextGoal = Goal.IZDRZLJIVOST),
            week(TestWeekKind.RETEST, nextGoal = Goal.IZDRZLJIVOST),
        )
        assertFalse(a === week(TestWeekKind.TEST, goal = Goal.IZDRZLJIVOST))
    }
}
