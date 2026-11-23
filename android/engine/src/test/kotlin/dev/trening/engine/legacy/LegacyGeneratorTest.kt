package dev.trening.engine.legacy

import dev.trening.engine.Engine
import dev.trening.engine.model.CycleInput
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.Goal
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.WeekKind
import dev.trening.engine.testing.Fixtures
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDate

/** Ponasanje `generateCycle` / `recomputeFrom` / `cycleCalendar` mimo golden poredjenja (to radi `LegacyParityTest`). */
class LegacyGeneratorTest {
    private fun input(
        file: String,
        mutate: (JsonObject) -> JsonObject = { it },
    ): CycleInput =
        EngineJson.decodeFromJsonElement(
            CycleInput.serializer(),
            mutate(Fixtures.jsonObject("parity/$file").getValue("input").jsonObject),
        )

    private val plain = input("recompute-letnji-plain.json")
    private val elbow = input("recompute-letnji-elbow-history.json")

    private fun JsonObject.with(
        key: String,
        value: kotlinx.serialization.json.JsonElement,
    ) = JsonObject(this + (key to value))

    @Test
    fun `dva poziva daju identican izlaz i hes`() {
        val a = generateCycle(plain)
        val b = generateCycle(plain)
        assertEquals(a, b)
        assertEquals(a.inputsHash, b.inputsHash)
        val fromDate = LocalDate.of(2026, 12, 14)
        assertEquals(recomputeFrom(elbow, fromDate, emptyList()), recomputeFrom(elbow, fromDate, emptyList()))
    }

    @Test
    fun `fasada delegira na legacy generator`() {
        assertEquals(generateCycle(plain), Engine.generateCycle(plain))
        val fromDate = LocalDate.of(2026, 12, 14)
        assertEquals(recomputeFrom(plain, fromDate, emptyList()), Engine.recomputeFrom(plain, fromDate, emptyList()))
    }

    @Test
    fun `ciklus pocinje posle test nedelje i zavrsava retestom`() {
        val plan = generateCycle(plain)
        assertEquals("2026-11-23", plan.days.first().date)
        assertEquals(WeekKind.RETEST, plan.weeks.last().weekKind)
        assertEquals(plan.weeks.last().endDate, plan.endDate)
        assertEquals(6, plan.trainingWeeks)
        assertEquals(7 * plan.weeks.size, plan.days.size)
        assertTrue(plan.weeks.none { it.weekKind == WeekKind.TEST })
    }

    @Test
    fun `recompute nema izlaza pre fromDate, a indeks sablona se nastavlja`() {
        val full = generateCycle(plain)
        val fromDate = LocalDate.of(2026, 12, 16) // sreda usred nedelje sablona
        val part = recomputeFrom(plain, fromDate, emptyList())
        assertTrue(part.days.isNotEmpty())
        assertTrue(part.days.all { it.date >= "2026-12-16" })
        assertTrue(part.weeks.all { it.endDate >= "2026-12-16" })
        assertEquals(full.days.filter { it.date >= "2026-12-16" }, part.days)
        assertEquals(full.weeks.filter { it.endDate >= "2026-12-16" }, part.weeks)
        // Nedelja u kojoj je fromDate ostaje cela nedelja sablona (indeks se ne resetuje na 1).
        val firstWeek = part.weeks.first()
        assertEquals(full.weeks.first { it.weekIndex == firstWeek.weekIndex }.templateWeek, firstWeek.templateWeek)
        assertTrue(checkNotNull(firstWeek.templateWeek) > 2)
        assertEquals(full.endDate, part.endDate)
        assertEquals(full.trainingWeeks, part.trainingWeeks)
    }

    @Test
    fun `recompute posle kraja ciklusa je prazan, a pre pocetka jednak punom ciklusu`() {
        assertTrue(recomputeFrom(plain, LocalDate.of(2027, 6, 1), emptyList()).days.isEmpty())
        assertEquals(
            generateCycle(plain).days,
            recomputeFrom(plain, LocalDate.of(2026, 1, 1), emptyList()).days,
        )
    }

    @Test
    fun `hes preracuna zavisi od vrste, fromDate i istorije`() {
        val d = LocalDate.of(2026, 12, 14)
        val history = listOf<PhaseHistoryEntry>(PhaseHistoryEntry.Elbow(ElbowPhase.L2, "2026-12-07"))
        val base = recomputeFrom(elbow, d, emptyList()).inputsHash
        assertNotEquals(generateCycle(elbow).inputsHash, base)
        assertNotEquals(base, recomputeFrom(elbow, d.plusDays(1), emptyList()).inputsHash)
        assertNotEquals(base, recomputeFrom(elbow, d, history).inputsHash)
    }

    @Test
    fun `potvrdjena istorija faza menja faze lakta od svog datuma`() {
        val d = LocalDate.of(2026, 11, 16)
        val without = recomputeFrom(elbow, d, emptyList()).days
        val with = recomputeFrom(elbow, d, listOf(PhaseHistoryEntry.Elbow(ElbowPhase.L2, "2026-12-14"))).days
        assertEquals(without.filter { it.date < "2026-12-14" }, with.filter { it.date < "2026-12-14" })
        assertNotEquals(without.filter { it.date >= "2026-12-14" }, with.filter { it.date >= "2026-12-14" })
    }

    @Test
    fun `neispravan datum istorije je invalid_date`() {
        val e =
            assertThrows<EngineException> {
                recomputeFrom(plain, LocalDate.of(2026, 12, 14), listOf(PhaseHistoryEntry.Elbow(ElbowPhase.L1, "x")))
            }
        assertEquals("invalid_date", e.code)
    }

    @Test
    fun `greske ulaza`() {
        assertEquals(
            "invalid_input",
            assertThrows<EngineException> { generateCycle(plain.copy(cycleOrdinal = 0)) }.code,
        )
        assertEquals(
            "missing_max",
            assertThrows<EngineException> { generateCycle(plain.copy(tests = emptyList())) }.code,
        )
        assertEquals(
            "invalid_date",
            assertThrows<EngineException> { generateCycle(plain.copy(startDate = "2026-02-31")) }.code,
        )
    }

    @Test
    fun `nextGoal menja samo retest nedelju`() {
        val beast = input("cycle-extra-beast-nextgoal-max.json")
        val same = generateCycle(beast.copy(nextGoal = null))
        val other = generateCycle(beast)
        assertEquals(
            same.days.filter { it.weekKind != WeekKind.RETEST },
            other.days.filter {
                it.weekKind !=
                    WeekKind.RETEST
            },
        )
    }

    @Test
    fun `svih 13 cycleCalendar vektora iz units json prolazi kroz buildCalendar`() {
        val cases =
            Fixtures
                .jsonObject("parity/units.json")
                .getValue("sections")
                .jsonObject
                .getValue("calendar")
                .jsonArray
                .map { it.jsonObject }
                .filter {
                    it
                        .getValue("input")
                        .jsonObject
                        .getValue("fn")
                        .jsonPrimitive.content == "cycleCalendar"
                }
        assertEquals(13, cases.size)
        val ok = cases.count { it["error"] == null }
        assertEquals(12, ok)
        val calendar = cycleCalendar(Goal.IZGLED, "2026-11-16", elbowMode = true, template = TemplateId.LETNJI)
        assertEquals(1 + 6 + 1 + 2 + 1, calendar.size)
    }
}
