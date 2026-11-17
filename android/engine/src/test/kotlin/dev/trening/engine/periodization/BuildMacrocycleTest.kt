package dev.trening.engine.periodization

import dev.trening.engine.Engine
import dev.trening.engine.V2Samples
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.WeekKind
import dev.trening.engine.templates.TemplateMetas
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDate

class BuildMacrocycleTest {
    private val config = V2Samples.config
    private val on = V2Samples.on
    private val start = LocalDate.of(2026, 11, 23)

    private fun input(
        max: Int = 50,
        izgled: Int = 30,
        izdr: Int = 20,
        horizon: Int = 26,
        transition: Int? = null,
        elbow: Boolean = false,
        target: LocalDate? = null,
        mostImportant: Goal? = null,
    ) = MacrocycleInput(
        startDate = start,
        horizonWeeks = horizon,
        priorities = mapOf(Goal.MAX to max, Goal.IZGLED to izgled, Goal.IZDRZLJIVOST to izdr),
        mostImportant = mostImportant,
        elbowMode = elbow,
        schedule = V2Samples.schedule,
        transitionWeeks = transition,
        targetDate = target,
    )

    private fun build(i: MacrocycleInput) = buildMacrocycle(i, config, on)

    @Test
    fun `AT02 50-30-20 u 26 nedelja daje realan plan bez izmisljenih maxeva`() {
        val plan = build(input())
        // sa prelazom 2 ned. tri ciklusa traze 29 nedelja: staju dva, oporavak se ne seche
        assertEquals(listOf(Goal.MAX, Goal.IZGLED), plan.cycles.map { it.goal })
        assertEquals(
            plan.cycles.map { TemplateMetas.forGoal(it.goal).templateVersion },
            plan.cycles.map { it.templateVersion },
        )
        assertEquals(listOf(false, true), plan.cycles.map { it.provisional })
        assertEquals(19, plan.totalWeeks)
        assertTrue(plan.totalWeeks <= 26)
        assertEquals(mapOf(Goal.MAX to 50, Goal.IZDRZLJIVOST to 20, Goal.IZGLED to 30), plan.priorities)
        val warning = checkNotNull(plan.horizonWarning)
        assertEquals(ReasonCode.MACROCYCLE_FEWER_CYCLES, warning.suggestion)
        assertEquals(29, warning.requiredWeeks)
        assertEquals(3, warning.extensionWeeks)
        assertEquals(2, warning.fittingCycles)
        assertEquals(
            listOf(ReasonCode.INITIAL_PLAN, ReasonCode.NEXT_CYCLE_RECOMMENDATION, ReasonCode.MACROCYCLE_FEWER_CYCLES),
            plan.reasons,
        )
    }

    @Test
    fun `50-30-20 sa jednom prelaznom nedeljom staje ceo u 26 nedelja`() {
        val plan = build(input(transition = 1))
        assertEquals(listOf(Goal.MAX, Goal.IZGLED, Goal.IZDRZLJIVOST), plan.cycles.map { it.goal })
        assertEquals(26, plan.totalWeeks)
        assertNull(plan.horizonWarning)
        assertEquals(listOf(ReasonCode.INITIAL_PLAN, ReasonCode.NEXT_CYCLE_RECOMMENDATION), plan.reasons)
    }

    @Test
    fun `datumi ciklusa i retest koji je test sledeceg`() {
        val plan = build(input(transition = 1))
        val (a, b, c) = plan.cycles
        assertEquals(start, a.startDate)
        assertEquals(start.plusWeeks(8).minusDays(1).plusWeeks(1), a.endDate)
        assertEquals(a.endDate.minusDays(6), b.startDate)
        assertEquals(b.endDate.minusDays(6), c.startDate)
        assertEquals(start.plusWeeks(26).minusDays(1), c.endDate)
        assertEquals(listOf(1, 2, 3), plan.cycles.map { it.ordinal })
        assertEquals(26, plan.weeks.size)
        assertEquals(WeekKind.TEST, plan.weeks.first().kind)
        assertEquals(WeekKind.RETEST, plan.weeks.last().kind)
        plan.weeks.forEachIndexed { i, w ->
            assertEquals(i + 1, w.index)
            assertEquals(start.plusWeeks(i.toLong()), w.startDate)
        }
        assertEquals(3, plan.weeks.count { it.kind == WeekKind.RETEST })
        assertEquals(19, plan.weeks.count { it.kind == WeekKind.TRENING })
    }

    @Test
    fun `AT27 nedovoljan horizont predlaze manje ciklusa`() {
        val plan = build(input(horizon = 12))
        assertEquals(1, plan.cycles.size)
        assertEquals(10, plan.totalWeeks)
        val warning = checkNotNull(plan.horizonWarning)
        assertEquals(ReasonCode.MACROCYCLE_FEWER_CYCLES, warning.suggestion)
        assertEquals(17, warning.extensionWeeks)
        assertEquals(12, warning.horizonWeeks)
        assertFalse(warning.limitedByTargetDate)
        // prelaz se nikad ne skracuje da bi plan stao
        assertEquals(2, plan.cycles.single().transitionWeeks)
    }

    @Test
    fun `AT27 ni prvi ciklus ne staje predlaze produzenje bez skracivanja oporavka`() {
        val plan = build(input(max = 0, izgled = 0, izdr = 100, horizon = 12, elbow = true))
        val cycle = plan.cycles.single()
        assertEquals(Goal.IZDRZLJIVOST, cycle.goal)
        assertEquals(2, cycle.elbowDeloadWeeks)
        assertEquals(2, cycle.transitionWeeks)
        assertEquals(13, plan.totalWeeks)
        val warning = checkNotNull(plan.horizonWarning)
        assertEquals(ReasonCode.MACROCYCLE_EXTEND, warning.suggestion)
        assertEquals(1, warning.extensionWeeks)
        assertEquals(ReasonCode.MACROCYCLE_EXTEND, plan.reasons.last())
    }

    @Test
    fun `AT27 ciljni datum pre kraja plana`() {
        val plan = build(input(target = LocalDate.of(2027, 1, 31)))
        val warning = checkNotNull(plan.horizonWarning)
        assertTrue(warning.limitedByTargetDate)
        assertEquals(10, warning.horizonWeeks)
        assertEquals(1, plan.cycles.size)
        assertEquals(ReasonCode.MACROCYCLE_FEWER_CYCLES, warning.suggestion)

        val past = build(input(target = start.minusDays(3)))
        assertEquals(ReasonCode.MACROCYCLE_EXTEND, checkNotNull(past.horizonWarning).suggestion)
        assertEquals(0, past.horizonWarning?.horizonWeeks)

        // dalek ciljni datum ne ogranicava horizont
        val far = build(input(target = start.plusYears(3)))
        assertFalse(checkNotNull(far.horizonWarning).limitedByTargetDate)
    }

    @Test
    fun `lakat deload nedelje su dodatne i ne dupliraju se sa prelazom`() {
        val plan = build(input(max = 100, izgled = 0, izdr = 0, elbow = true))
        val first = plan.cycles.first()
        assertEquals(1, first.elbowDeloadWeeks)
        val kinds = plan.weeks.takeWhile { it.cycleOrdinal == 1 }.map { it.kind }
        assertEquals(
            listOf(
                WeekKind.TEST,
                WeekKind.TRENING,
                WeekKind.TRENING,
                WeekKind.TRENING,
                WeekKind.LAKAT_DELOAD,
                WeekKind.TRENING,
                WeekKind.TRENING,
                WeekKind.TRENING,
                WeekKind.DELOAD,
                WeekKind.TAPER,
                WeekKind.RETEST,
            ),
            kinds,
        )
        // ponavlja isti cilj da popuni 26 nedelja (jedan cilj = nema upozorenja)
        assertEquals(2, plan.cycles.size)
        assertEquals(21, plan.totalWeeks)
        assertNull(plan.horizonWarning)
        assertEquals(0, build(input(max = 100, izgled = 0, izdr = 0)).cycles.first().elbowDeloadWeeks)
    }

    @Test
    fun `52 nedelje dodaju cikluse po deficitu`() {
        val plan = build(input(horizon = 52, transition = 1))
        assertNull(plan.horizonWarning)
        assertTrue(plan.cycles.size > 3)
        assertTrue(plan.totalWeeks <= 52)
        assertEquals(Goal.entries.toSet(), plan.cycles.map { it.goal }.toSet())
        assertTrue(plan.cycles.drop(1).all { it.provisional })
        val maxWeeks = plan.cycles.filter { it.goal == Goal.MAX }.sumOf { it.developmentWeeks }
        assertTrue(maxWeeks >= plan.cycles.filter { it.goal == Goal.IZDRZLJIVOST }.sumOf { it.developmentWeeks })
    }

    @Test
    fun `prvi challenge pri jednakim prioritetima prati najvaznijeg pa redosled`() {
        val equal = input(max = 34, izgled = 33, izdr = 33)
        assertEquals(Goal.MAX, build(equal).cycles.first().goal)
        val izdr = input(max = 33, izgled = 33, izdr = 34)
        assertEquals(Goal.IZDRZLJIVOST, build(izdr).cycles.first().goal)
        val tie = input(max = 40, izgled = 40, izdr = 20)
        assertEquals(Goal.MAX, build(tie).cycles.first().goal)
        assertEquals(Goal.IZGLED, build(tie.copy(mostImportant = Goal.IZGLED)).cycles.first().goal)
    }

    @Test
    fun `neispravan ulaz`() {
        assertEquals("invalid_priorities", assertThrows<EngineException> { build(input(max = 60)) }.code)
        assertEquals("invalid_horizon", assertThrows<EngineException> { build(input(horizon = 0)) }.code)
        assertEquals("invalid_transition_weeks", assertThrows<EngineException> { build(input(transition = 3)) }.code)
        assertEquals("invalid_transition_weeks", assertThrows<EngineException> { build(input(transition = 0)) }.code)
    }

    @Test
    fun `deterministicki isti ulaz konfiguracija i datum daju isti izlaz i hes`() {
        val a = build(input())
        assertEquals(a, build(input()))
        assertEquals(a.stamp.inputsHash, build(input()).stamp.inputsHash)
        assertNotEquals(a.stamp.inputsHash, buildMacrocycle(input(), config, on.plusDays(1)).stamp.inputsHash)
        assertNotEquals(a.stamp.inputsHash, build(input(horizon = 52)).stamp.inputsHash)
        assertEquals(on, a.stamp.evaluationDate)
    }

    @Test
    fun `fasada delegira na buildMacrocycle`() {
        assertEquals(build(input()), Engine.buildMacrocycle(input(), config, on))
    }
}
