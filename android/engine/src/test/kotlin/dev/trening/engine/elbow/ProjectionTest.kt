package dev.trening.engine.elbow

import dev.trening.engine.calendar.addDays
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.WeekKind
import dev.trening.engine.testing.Parity
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/** Projekcija faza (2 nedelje po fazi, bez skokova): vektori `elbow.json` + svojstva iz `elbow.test.ts`. */
class ProjectionTest {
    private fun inputOf(i: JsonObject): ProjectionInput =
        EngineJson.decodeFromJsonElement(ProjectionInput.serializer(), JsonObject(i.filterKeys { it != "date" }))

    @TestFactory
    @Parity
    fun projectPhasesVectors() =
        ElbowVectors.run("projectPhases") { i ->
            val out = projectPhases(inputOf(i), i.getValue("date").jsonPrimitive.content)
            EngineJson.encodeToJsonElement(ProjectedPhases.serializer(), out)
        }

    @TestFactory
    @Parity
    fun projectionTableVectors() =
        ElbowVectors.run("projectionTable") { i ->
            EngineJson.encodeToJsonElement(ListSerializer(ProjectionRow.serializer()), projectionTable(inputOf(i)))
        }

    private val start = ElbowPhases(ElbowPhase.L0, DipsPhase.P0)

    private fun weeks(vararg kinds: WeekKind): List<ProjectionWeek> =
        kinds.mapIndexed { n, k -> ProjectionWeek(dayOf(n), k) }

    private fun dayOf(week: Int): String = addDays("2026-11-23", 7 * week)

    private fun input(
        history: List<PhaseHistoryEntry> = emptyList(),
        calendar: List<ProjectionWeek>? = null,
    ) = ProjectionInput(start, "2026-11-23", history, calendar)

    @Test
    fun `bez kalendara svaka nedelja od pocetka je trening nedelja i faze rastu bez skokova`() {
        val inp = input()
        val rows =
            (0..9).map { w ->
                val p = projectPhases(inp, dayOf(w))
                Triple(p.elbow.phase, p.elbow.weekInPhase, p.dips.phase)
            }
        val expectedPhases = listOf("L0", "L0", "L1", "L1", "L2", "L2", "L3", "L3", "L4", "L4")
        assertEquals(expectedPhases, rows.map { it.first.code })
        assertEquals(listOf(0, 1, 0, 1, 0, 1, 0, 1, 0, 1), rows.map { it.second })
        // L4 / P4 ostaju, a nedelja u fazi raste (plafon L4 do 100%).
        val late = projectPhases(inp, dayOf(30))
        assertEquals(ElbowPhase.L4, late.elbow.phase)
        assertEquals(DipsPhase.P4, late.dips.phase)
        assertEquals(30 - 8, late.elbow.weekInPhase)
    }

    @Test
    fun `dan u sredini nedelje i dan pre pocetka pripadaju svojoj nedelji`() {
        val inp = input()
        assertEquals(ElbowPhase.L0, projectPhases(inp, "2026-11-29").elbow.phase)
        assertEquals(ElbowPhase.L1, projectPhases(inp, "2026-12-10").elbow.phase)
        // Pre trening starta nema nedelja: pocetna faza.
        val before = projectPhases(inp, "2026-11-10")
        assertEquals(ElbowPhase.L0, before.elbow.phase)
        assertEquals(0, before.elbow.weekInPhase)
    }

    @Test
    fun `potvrdjena promena je novo sidro i broje se samo nedelje od njega`() {
        val history = listOf(PhaseHistoryEntry.Elbow(ElbowPhase.L2, "2026-12-07"))
        val inp = input(history)
        val p = projectPhases(inp, "2026-12-21")
        assertEquals(ElbowPhase.L2, p.elbow.anchorPhase)
        assertEquals("2026-12-07", p.elbow.anchor)
        assertEquals(ElbowPhase.L3, p.elbow.phase)
        assertEquals(0, p.elbow.weekInPhase)
        // P nije dirnut: broji se od pocetka ciklusa.
        assertEquals("2026-11-23", p.dips.anchor)
        assertEquals(DipsPhase.P2, p.dips.phase)
    }

    @Test
    fun `lakat deload deload i retest zamrzavaju projekciju`() {
        val cal =
            weeks(
                WeekKind.TEST,
                WeekKind.TRENING,
                WeekKind.TRENING,
                WeekKind.LAKAT_DELOAD,
                WeekKind.TRENING,
                WeekKind.DELOAD,
                WeekKind.RETEST,
            )
        val inp = input(calendar = cal)
        // Nedelje 1 i 2 su trening: do nedelje 3 (lakat deload) prosle su 2, pa L1; deload nedelja ne pomera.
        assertEquals(ElbowPhase.L0, projectPhases(inp, dayOf(2)).elbow.phase)
        assertEquals(ElbowPhase.L1, projectPhases(inp, dayOf(3)).elbow.phase)
        assertEquals(ElbowPhase.L1, projectPhases(inp, dayOf(4)).elbow.phase)
        assertEquals(1, projectPhases(inp, dayOf(5)).elbow.weekInPhase)
        // Dan van kalendara (pre prve nedelje) pripada prvoj nedelji kalendara.
        assertEquals(ElbowPhase.L0, projectPhases(inp, "2026-10-01").elbow.phase)
    }

    @Test
    fun `tabela projekcije svodi lakat deload na najvise L1`() {
        val cal =
            weeks(WeekKind.TEST) + (1..9).map { ProjectionWeek(dayOf(it), WeekKind.TRENING) } +
                listOf(ProjectionWeek(dayOf(10), WeekKind.LAKAT_DELOAD))
        val inp = input(calendar = cal)
        val rows = projectionTable(inp)
        assertEquals(cal.size, rows.size)
        // Lakat deload u 10. nedelji: projekcija je L3/L4, ali deload ide kao L1.
        assertEquals(ElbowPhase.L1, rows.last().elbow)
        val deloadProjection = projectPhases(inp, dayOf(10)).elbow.phase
        assertTrue(deloadProjection.ordinal > 1)
        // Prazan kalendar: nema redova.
        assertEquals(emptyList<ProjectionRow>(), projectionTable(input()))
    }

    @Test
    fun `lakat deload u prvoj fazi ostaje ono sto jeste`() {
        val cal = weeks(WeekKind.TEST, WeekKind.TRENING, WeekKind.LAKAT_DELOAD)
        val rows = projectionTable(input(calendar = cal))
        assertEquals(ElbowPhase.L0, rows.last().elbow)
    }

    @Test
    fun `neispravan pocetak treninga je invalid_date`() {
        val e =
            assertThrows(EngineException::class.java) {
                projectPhases(ProjectionInput(start, "xx", emptyList()), "2026-11-23")
            }
        assertEquals("invalid_date", e.code)
    }
}
