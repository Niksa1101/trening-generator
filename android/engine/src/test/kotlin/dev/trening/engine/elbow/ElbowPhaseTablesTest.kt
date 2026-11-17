package dev.trening.engine.elbow

import dev.trening.engine.model.DEFAULT_START_PHASES
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.TestCode
import dev.trening.engine.schedule.ELBOW_MIN_EMOM_SEC
import dev.trening.engine.testing.JsonComparator
import dev.trening.engine.testing.Parity
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/** Tabele L0-L4 / P0-P4, `byWeek`, `pullCapFor`, `azAllowed`, `fullDipsAllowed`, `phasesAt` (parity `elbow.json`). */
class ElbowPhaseTablesTest {
    private val tables: JsonObject = ElbowVectors.root.getValue("tables").jsonObject
    private val constants: JsonObject = ElbowVectors.root.getValue("constants").jsonObject

    private fun elbow(e: JsonElement): ElbowPhase = EngineJson.decodeFromJsonElement(ElbowPhase.serializer(), e)

    private fun dips(e: JsonElement): DipsPhase = EngineJson.decodeFromJsonElement(DipsPhase.serializer(), e)

    private fun assertSame(
        expected: JsonElement,
        actual: JsonElement,
        label: String,
    ) {
        val diffs = JsonComparator.differences(expected, actual)
        assertTrue(diffs.isEmpty(), "$label: ${diffs.joinToString("; ")}")
    }

    // --- paritet: konstante i tabele

    @Test
    @Parity
    fun `konstante faza`() {
        assertEquals(constants.getValue("PHASE_MIN_WEEKS").jsonPrimitive.int, PHASE_MIN_WEEKS)
        assertEquals(constants.getValue("PHASE_MIN_DAYS").jsonPrimitive.int, PHASE_MIN_DAYS)
        val rule = tables.getValue("PAIN_RULE").jsonObject
        assertEquals(rule.getValue("okMax").jsonPrimitive.int, PainRule.OK_MAX)
        assertEquals(rule.getValue("repeatMax").jsonPrimitive.int, PainRule.REPEAT_MAX)
        assertEquals(rule.getValue("worseAllDay").jsonPrimitive.int, PainRule.WORSE_ALL_DAY)
        assertEquals(rule.getValue("minDays").jsonPrimitive.int, PainRule.MIN_DAYS)
        assertEquals(rule.getValue("minTrainings").jsonPrimitive.int, PainRule.MIN_TRAININGS)
    }

    @TestFactory
    @Parity
    fun `ELBOW_PHASE_TABLE`(): List<DynamicTest> =
        tables.getValue("ELBOW_PHASE_TABLE").jsonObject.map { (code, expected) ->
            DynamicTest.dynamicTest(code) {
                val actual =
                    EngineJson.encodeToJsonElement(
                        ElbowPhaseParams.serializer(),
                        elbowParams(elbow(JsonPrimitive(code))),
                    )
                assertSame(expected, actual, code)
            }
        }

    @TestFactory
    @Parity
    fun `DIPS_PHASE_TABLE`(): List<DynamicTest> =
        tables.getValue("DIPS_PHASE_TABLE").jsonObject.map { (code, expected) ->
            DynamicTest.dynamicTest(code) {
                val actual =
                    EngineJson.encodeToJsonElement(
                        DipsPhaseParams.serializer(),
                        dipsParams(dips(JsonPrimitive(code))),
                    )
                assertSame(expected, actual, code)
            }
        }

    @Test
    @Parity
    fun `tabele imaju tacno po pet faza i zamene`() {
        assertEquals(
            tables
                .getValue("ELBOW_PHASE_TABLE")
                .jsonObject.keys
                .toList(),
            ELBOW_PHASE_TABLE.keys.map { it.code },
        )
        assertEquals(
            tables
                .getValue("DIPS_PHASE_TABLE")
                .jsonObject.keys
                .toList(),
            DIPS_PHASE_TABLE.keys.map { it.code },
        )
        assertSame(
            tables.getValue("NARROW_INCLINE"),
            EngineJson.encodeToJsonElement(FormulaReplacement.serializer(), NARROW_INCLINE),
            "NARROW_INCLINE",
        )
        assertSame(
            tables.getValue("NARROW_PUSHUP"),
            EngineJson.encodeToJsonElement(FormulaReplacement.serializer(), NARROW_PUSHUP),
            "NARROW_PUSHUP",
        )
        val start = tables.getValue("DEFAULT_START_PHASES")
        assertSame(start, EngineJson.encodeToJsonElement(ElbowPhases.serializer(), DEFAULT_START_PHASES), "start")
    }

    // --- paritet: funkcije

    @TestFactory
    @Parity
    fun byWeekVectors() =
        ElbowVectors.run("byWeek") { i ->
            val values = i.getValue("values").jsonArray.map { it.jsonPrimitive.double }
            JsonPrimitive(byWeek(values, i.getValue("weekInPhase").jsonPrimitive.int))
        }

    @TestFactory
    @Parity
    fun pullCapForVectors() =
        ElbowVectors.run("pullCapFor") { i ->
            JsonPrimitive(pullCapFor(elbow(i.getValue("phase")), i.getValue("weekInPhase").jsonPrimitive.int))
        }

    @TestFactory
    @Parity
    fun azAllowedVectors() =
        ElbowVectors.run("azAllowed") { i ->
            JsonPrimitive(azAllowed(elbow(i.getValue("phase")), i.getValue("weekInPhase").jsonPrimitive.int))
        }

    @TestFactory
    @Parity
    fun fullDipsAllowedVectors() =
        ElbowVectors.run("fullDipsAllowed") { i ->
            JsonPrimitive(fullDipsAllowed(dips(i.getValue("phase")), i.getValue("weekInPhase").jsonPrimitive.int))
        }

    @TestFactory
    @Parity
    fun phasesAtVectors() =
        ElbowVectors.run("phasesAt") { i ->
            val start = EngineJson.decodeFromJsonElement(ElbowPhases.serializer(), i.getValue("start"))
            val history =
                EngineJson.decodeFromJsonElement(ListSerializer(PhaseHistoryEntry.serializer()), i.getValue("history"))
            EngineJson.encodeToJsonElement(
                ElbowPhases.serializer(),
                phasesAt(start, history, i.getValue("date").jsonPrimitive.content),
            )
        }

    // --- tabele (Sistem 13.2, 13.6)

    @Test
    fun `L0 i L1 ne dozvoljavaju vucu iznad 60 posto`() {
        for (phase in listOf(ElbowPhase.L0, ElbowPhase.L1)) {
            for (week in 0..10) assertTrue(pullCapFor(phase, week) <= 0.6, "$phase nedelja $week")
        }
    }

    @Test
    fun `plafon vuce raste po nedeljama u fazi i L4 stize do 100 posto`() {
        assertEquals(listOf(0.65, 0.7, 0.7), (0..2).map { pullCapFor(ElbowPhase.L2, it) })
        assertEquals(listOf(0.7, 0.75), (0..1).map { pullCapFor(ElbowPhase.L3, it) })
        assertEquals(listOf(0.85, 0.9, 0.95, 1.0, 1.0), (0..4).map { pullCapFor(ElbowPhase.L4, it) })
        assertEquals(0.85, pullCapFor(ElbowPhase.L4, -3))
    }

    @Test
    fun `faktor pauze daje EMOM interval od najmanje 60 s u L0 i L1, a slot 3 u L0-L2 ima donju granicu 60 s`() {
        // Interval 40 s (Sistem 13.3: "interval x faktor pauze") u L0/L1 daje 60 s, a EMOM < 60 s je zabranjen.
        for (phase in listOf(ElbowPhase.L0, ElbowPhase.L1)) {
            assertEquals(60.0, 40 * elbowParams(phase).restFactor, phase.name)
            assertTrue(elbowParams(phase).forbidden.emomUnder60, phase.name)
        }
        // L2 (x1.25): 40 s -> 50 s; slot 3 u L0-L2 je zato EMOM sa donjom granicom iz rasporeda (Sistem 13.7).
        assertEquals(50.0, 40 * elbowParams(ElbowPhase.L2).restFactor)
        assertEquals(60, ELBOW_MIN_EMOM_SEC)
        for (phase in listOf(ElbowPhase.L3, ElbowPhase.L4)) {
            assertEquals(1.0, elbowParams(phase).restFactor, phase.name)
            assertFalse(elbowParams(phase).forbidden.emomUnder60, phase.name)
        }
    }

    @Test
    fun `zabranjene porodice po fazama`() {
        val l0 = elbowParams(ElbowPhase.L0).forbidden
        val l1 = elbowParams(ElbowPhase.L1).forbidden
        val l2 = elbowParams(ElbowPhase.L2).forbidden
        val l3 = elbowParams(ElbowPhase.L3).forbidden
        val l4 = elbowParams(ElbowPhase.L4).forbidden
        assertEquals(l0, l1)
        assertTrue(l0.az && l0.max && l0.myo && l0.chinUp && l0.skullcrusher && l0.minRestOnPull && l0.bottomHold)
        assertEquals(TopBan.SVE, l0.top)
        assertTrue(l2.az && l2.max && l2.myo)
        assertEquals(TopBan.SVE, l2.top)
        assertFalse(l2.chinUp || l2.skullcrusher || l2.minRestOnPull || l2.bottomHold || l2.emomUnder60)
        assertTrue(l3.az && l3.max)
        assertEquals(TopBan.OD_90, l3.top)
        assertFalse(l3.myo || l3.chinUp)
        assertTrue(l4.az)
        assertFalse(l4.max || l4.myo || l4.chinUp || l4.skullcrusher)
        assertNull(l4.top)
    }

    @Test
    fun `AZ i pun povratak propadanja tek posle minimalnog trajanja najvise faze`() {
        assertFalse(azAllowed(ElbowPhase.L4, 1))
        assertTrue(azAllowed(ElbowPhase.L4, 2))
        assertFalse(azAllowed(ElbowPhase.L3, 9))
        assertFalse(fullDipsAllowed(DipsPhase.P4, 1))
        assertTrue(fullDipsAllowed(DipsPhase.P4, 2))
        assertFalse(fullDipsAllowed(DipsPhase.P3, 9))
    }

    @Test
    fun `P faze zamenjuju propadanje pred-vezbama`() {
        val exercises = DipsPhase.entries.map { dipsParams(it).standalone.exercise }
        assertEquals(
            listOf(
                ExerciseCode.ZADRZAJ_GORE_PROPADANJE,
                ExerciseCode.ZADRZAJ_POLA_PUTA_PROPADANJE,
                ExerciseCode.NEGATIV_PROPADANJE,
                ExerciseCode.PROPADANJE_GUMA,
                ExerciseCode.PROPADANJE,
            ),
            exercises,
        )
        // P0-P2 bez maxa P: od S x 0.8 (D5 / PRD F2.6); P3 od gume, P4 od P.
        assertEquals(TestCode.S, dipsParams(DipsPhase.P0).combined.base)
        assertEquals(TestCode.P_GUMA, dipsParams(DipsPhase.P3).combined.base)
        assertEquals(TestCode.P, dipsParams(DipsPhase.P4).combined.base)
        assertEquals(1.25, dipsParams(DipsPhase.P3).restFactor)
        assertEquals(listOf(0.6, 0.7, 0.8), dipsParams(DipsPhase.P4).cap)
    }

    @Test
    fun `phasesAt ne vraca promenu iz buducnosti i za isti datum vazi kasniji unos`() {
        val start = DEFAULT_START
        val history =
            listOf(
                PhaseHistoryEntry.Elbow(ElbowPhase.L1, "2026-12-01"),
                PhaseHistoryEntry.Elbow(ElbowPhase.L2, "2026-12-01"),
                PhaseHistoryEntry.Elbow(ElbowPhase.L3, "2026-11-01"),
                PhaseHistoryEntry.Dips(DipsPhase.P1, "2026-12-15"),
            )
        assertEquals(start, phasesAt(start, history, "2026-10-31"))
        assertEquals(ElbowPhases(ElbowPhase.L2, DipsPhase.P0), phasesAt(start, history, "2026-12-01"))
        assertEquals(ElbowPhases(ElbowPhase.L2, DipsPhase.P1), phasesAt(start, history, "2027-01-01"))
    }

    private companion object {
        val DEFAULT_START = ElbowPhases(ElbowPhase.L0, DipsPhase.P0)
    }
}
