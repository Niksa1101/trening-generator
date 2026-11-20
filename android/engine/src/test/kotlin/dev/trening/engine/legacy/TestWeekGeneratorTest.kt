package dev.trening.engine.legacy

import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.EffectiveMax
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MaxSource
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestWeekInput
import dev.trening.engine.model.WeekKind
import dev.trening.engine.templates.TestWeekKind
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class TestWeekGeneratorTest {
    private val excluded =
        setOf(TestCode.AZ, TestCode.Zs, TestCode.Ns, TestCode.P, TestCode.Ps, TestCode.BEEP_Z, TestCode.BEEP_P)
    private val pull = setOf(TestCode.Z, TestCode.A, TestCode.N)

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

    private fun input(
        goal: Goal = Goal.IZGLED,
        elbow: Boolean = false,
        start: String = "2026-11-16",
        schedule: Schedule = default,
        phases: ElbowPhases? = null,
    ) = TestWeekInput(goal, elbow, start, schedule, phases)

    private fun testCodes(day: GeneratedDay): List<TestCode> =
        day.blocks.mapNotNull { b -> (b.meta["testCode"] as? JsonPrimitive)?.content }.map { c ->
            TestCode.entries.first { it.code == c }
        }

    @Test
    fun `normalna nedelja ima 7 dana od datuma pocetka`() {
        val plan = generateTestWeek(input(start = "2026-11-18"))
        assertEquals(ENGINE_VERSION, plan.engineVersion)
        assertEquals(7, plan.days.size)
        assertEquals("2026-11-18", plan.days.first().date)
        assertEquals("2026-11-24", plan.endDate)
        assertEquals((1..7).toList(), plan.days.map { it.templateDay })
        assertEquals(List(6) { DayType.TEST } + DayType.ODMOR, plan.days.map { it.dayType })
        assertTrue(plan.days.all { it.weekKind == WeekKind.TEST && it.weekIndex == 0 && it.templateWeek == null })
        assertTrue(plan.days.all { it.elbowPhase == null && it.dipsPhase == null && it.notes == null })
        assertEquals(
            listOf(BlockKind.TEKST),
            plan.days
                .last()
                .blocks
                .map { it.kind },
        )
    }

    @Test
    fun `lakat nedelja nosi pocetne faze i vezuje testove za dane rasporeda`() {
        val def = generateTestWeek(input(elbow = true))
        assertTrue(def.days.all { it.elbowPhase == ElbowPhase.L0 && it.dipsPhase == DipsPhase.P0 })
        val custom = generateTestWeek(input(elbow = true, phases = ElbowPhases(ElbowPhase.L2, DipsPhase.P1)))
        assertTrue(custom.days.all { it.elbowPhase == ElbowPhase.L2 && it.dipsPhase == DipsPhase.P1 })
        // Raspored UNOUNUO od ponedeljka: testovi samo na upper danima, ostalo odmor.
        assertEquals(
            listOf(
                DayType.TEST,
                DayType.ODMOR,
                DayType.ODMOR,
                DayType.TEST,
                DayType.ODMOR,
                DayType.TEST,
                DayType.ODMOR,
            ),
            def.days.map { it.dayType },
        )
        // Start u sredu: dan nedelje odredjuje test, ne redni broj dana.
        val wed = generateTestWeek(input(elbow = true, start = "2026-11-18"))
        assertEquals(listOf(3, 4, 5, 6, 7, 1, 2), wed.days.map { it.templateDay })
    }

    @Test
    fun `lakat varijanta ne testira iskljucene testove i nikad ne stavlja vucu dva dana zaredom`() {
        var validated = 0
        val total = (1..7).fold(1) { acc, _ -> acc * 3 }
        for (mask in 0 until total) {
            val slots = (0 until 7).map { i -> "UNO"[mask / (1..i).fold(1) { acc, _ -> acc * 3 } % 3] }.joinToString("")
            val s = schedule(slots)
            val plan =
                try {
                    generateTestWeek(input(goal = Goal.IZDRZLJIVOST, elbow = true, schedule = s))
                } catch (e: EngineException) {
                    assertEquals("invalid_schedule", e.code, slots)
                    continue
                }
            validated++
            val perDay = plan.days.map { testCodes(it) }
            assertTrue(perDay.flatten().none { it in excluded }, slots)
            val pullDays = perDay.indices.filter { i -> perDay[i].any { it in pull } }
            for (a in pullDays) {
                for (b in pullDays) {
                    assertFalse(a != b && ((a + 1) % 7 == b), "$slots: vuca zaredom")
                }
            }
            plan.days.forEachIndexed { i, d ->
                if (d.dayType == DayType.TEST) assertEquals(ScheduleSlot.UPPER, s[ScheduleDay.entries[i]], slots)
                assertEquals(d.dayType == DayType.TEST, perDay[i].isNotEmpty(), slots)
            }
        }
        assertTrue(validated > 100, "Premalo ispravnih rasporeda: $validated")
    }

    @Test
    fun `vuca u lakat varijanti ima 2 u rezervi, ostalo bez rir`() {
        val plan = generateTestWeek(input(elbow = true))
        val byCode =
            plan.days
                .flatMap {
                    it.blocks
                }.filter { it.kind == BlockKind.TEST }
                .associateBy { (it.meta["testCode"] as JsonPrimitive).content }
        for (c in listOf("Z", "A", "N")) assertEquals(JsonPrimitive(2), byCode.getValue(c).meta["rir"], c)
        for (c in listOf("S", "B", "BEEP_S")) assertNull(byCode.getValue(c).meta["rir"], c)
        assertTrue(
            byCode
                .getValue("Z")
                .text
                .orEmpty()
                .contains("2 ponavljanja u rezervi"),
        )
    }

    @Test
    fun `neispravan datum i raspored su greske ulaza`() {
        assertEquals("invalid_date", assertThrows<EngineException> { generateTestWeek(input(start = "x")) }.code)
        assertEquals(
            "invalid_schedule",
            assertThrows<EngineException> { generateTestWeek(input(schedule = schedule("UOOOOOO"))) }.code,
        )
        assertEquals(
            "invalid_schedule",
            assertThrows<EngineException> {
                generateTestWeek(
                    input(elbow = true, schedule = schedule("UUNOUNO")),
                )
            }.code,
        )
    }

    @Test
    fun `isti ulaz daje isti hes, drugaciji ulaz drugi`() {
        val a = generateTestWeek(input()).inputsHash
        assertEquals(a, generateTestWeek(input()).inputsHash)
        assertNotEquals(a, generateTestWeek(input(goal = Goal.MAX)).inputsHash)
        assertNotEquals(a, generateTestWeek(input(elbow = true)).inputsHash)
        assertEquals(64, a.length)
    }

    @Test
    fun `retest nedelja zadrzava prethodni max i gumu u meta i koristi sledeci cilj`() {
        val maxes = mapOf(TestCode.Z to EffectiveMax(TestCode.Z, 45, MaxSource.TESTIRANO, raw = 45, band = "crvena"))
        val r =
            testWeekDays(
                TestWeekDaysOptions(
                    kind = TestWeekKind.RETEST,
                    weekIndex = 8,
                    startDate = "2026-11-16",
                    goal = Goal.IZDRZLJIVOST,
                    elbowMode = false,
                    schedule = default,
                    maxes = maxes,
                    phasesFor = { null },
                ),
            )
        assertEquals(WeekKind.RETEST, r.week.weekKind)
        assertEquals(8, r.week.weekIndex)
        assertEquals("2026-11-22", r.week.endDate)
        assertTrue(r.week.omitted.isEmpty())
        val z = r.days[1].blocks[0]
        assertEquals(JsonPrimitive(45), z.meta["previous"])
        assertEquals(JsonPrimitive("crvena"), z.meta["band"])
        assertEquals(JsonNull, r.days[3].blocks[0].meta["previous"])
        assertTrue(testCodes(r.days[2]).contains(TestCode.BUR))
        assertTrue(
            r.days[6]
                .blocks[0]
                .text
                .orEmpty()
                .contains("nove maxeve"),
        )
        assertEquals("2026-11-19", r.days[3].date)
    }
}
