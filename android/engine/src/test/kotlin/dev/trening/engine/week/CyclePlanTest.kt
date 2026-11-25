package dev.trening.engine.week

import dev.trening.engine.Engine
import dev.trening.engine.canonical.Canonical
import dev.trening.engine.injury.Restriction
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.CycleInput
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.WeekKind
import dev.trening.engine.recovery.defaultRecoveryLimits
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.testing.Fixtures
import dev.trening.engine.testing.V2
import kotlinx.serialization.json.decodeFromJsonElement
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import kotlin.system.measureTimeMillis

@V2
class CyclePlanTest {
    private val config = RuleConfigs.V1
    private val on = LocalDate.of(2026, 11, 22)

    @Test
    fun `baseline without overlays equals the legacy cycle and labels the second transition week as taper`() {
        val (cycle, legacy) = fixture("letnji", "normal-default")
        val plan = buildCyclePlan(CyclePlanInput(cycle), config, on)

        assertEquals(legacy.days.map { it.date }, plan.plan.days.map { it.date })
        // Golden JSON se poredi numericki u BuildWeekTest; ovde je referenca isti legacy generator.
        assertEquals(Engine.generateCycle(cycle).days.map { it.blocks }, plan.plan.days.map { it.blocks })
        assertEquals(legacy.days.map { it.weekIndex }, plan.plan.days.map { it.weekIndex })
        assertEquals(
            legacy.weeks.map { it.weekIndex to it.startDate },
            plan.plan.weeks.map {
                it.weekIndex to
                    it.startDate
            },
        )
        assertEquals(legacy.endDate, plan.plan.endDate)
        assertEquals(legacy.trainingWeeks, plan.plan.trainingWeeks)
        val kinds = plan.plan.weeks.map { it.weekKind }
        assertEquals(listOf(WeekKind.DELOAD, WeekKind.TAPER, WeekKind.RETEST), kinds.takeLast(3))
        assertTrue(
            plan.plan.days.filter { it.weekIndex == plan.plan.weeks[kinds.size - 2].weekIndex }.all {
                it.weekKind == WeekKind.TAPER
            },
        )
        assertTrue(plan.dayRoles.isNotEmpty())

        val phases = plan.recoveryPhases
        assertEquals(listOf(RecoveryPhaseType.PLANNED_DELOAD, RecoveryPhaseType.TAPER), phases.map { it.phase.type })
        assertTrue(phases.all { it.sources.size == 1 && it.phase.mergedIds.isEmpty() && it.weekIndexes.size == 1 })
        assertEquals(defaultRecoveryLimits(RecoveryPhaseType.TAPER, config), phases[1].phase.limits)
    }

    @Test
    fun `training max equal to the tested maxes keeps the legacy blocks without budget cuts`() {
        val (cycle, _) = fixture("letnji", "normal-default")
        val maxes = cycle.tests.mapNotNull { test -> test.value?.let { test.code to it } }.toMap()
        val plan = buildCyclePlan(CyclePlanInput(cycle, trainingMaxes = maxes), config, on)
        // Bez izvedene nedelje nema budzeta: isti blokovi, a zavrsni validator (floor uz overlay, D211) sme samo
        // da smanji dozu, nikad da je poveca.
        val legacy = Engine.generateCycle(cycle).days
        val kinds = legacy.map { day -> day.blocks.map { it.kind } }
        assertEquals(kinds, plan.plan.days.map { day -> day.blocks.map { it.kind } })
        for ((before, after) in legacy.flatMap { it.blocks }.zip(plan.plan.days.flatMap { it.blocks })) {
            assertTrue((after.sets ?: 0) <= (before.sets ?: 0), "$before -> $after")
            for ((a, b) in before.items.zip(after.items)) {
                val reps = a.reps
                val now = b.reps
                if (reps != null && now != null) assertTrue(now in reps - 1..reps, "$a -> $b")
            }
        }
        assertTrue(
            plan.modifications.none { it.stage == PipelineStage.BUDGET || it.stage == PipelineStage.PROGRESSION },
        )
        assertEquals(maxes.keys, plan.trainingMaxBases)
    }

    @Test
    fun `elbow checkpoint after the last development week merges into the final deload`() {
        val (cycle, legacy) = fixture("letnji", "elbow-L0P0-default")
        val plan = buildCyclePlan(CyclePlanInput(cycle), config, on)
        val mergedPhase = plan.recoveryPhases.single { it.sources.size > 1 }
        val checkpoint = mergedPhase.weekIndexes.single()
        val legacyDays = legacy.days.filter { it.weekIndex != checkpoint }
        val plannedDays = plan.plan.days
        val outsideCheckpoint = plannedDays.filter { it.weekIndex != checkpoint }
        assertEquals(legacyDays.map { it.blocks }, outsideCheckpoint.map { it.blocks })

        val development = plan.plan.weeks.count { it.weekKind == WeekKind.TRENING }
        assertEquals(0, development % config.elbow.deloadAfterDevelopmentWeeks)
        val elbow =
            plan.recoveryPhases.first {
                it.phase.type == RecoveryPhaseType.INJURY_DELOAD && it.sources.size == 1
            }
        val week = plan.plan.weeks.single { it.weekIndex == elbow.weekIndexes.single() }
        assertEquals(WeekKind.LAKAT_DELOAD, week.weekKind)
        assertEquals(week.templateWeek, elbow.pausedTemplateWeek)
        assertTrue(elbow.phase.elbowDeload)

        val merged = plan.recoveryPhases.single { it.sources.size > 1 }
        assertEquals(RecoveryPhaseType.INJURY_DELOAD, merged.phase.type)
        assertTrue(merged.phase.elbowDeload)
        assertEquals(merged.phase.id, merged.sources.first().id)
        assertEquals(
            setOf(RecoveryPhaseType.PLANNED_DELOAD, RecoveryPhaseType.INJURY_DELOAD),
            merged.sources.map { it.type }.toSet(),
        )
        assertEquals(merged.sources.drop(1).map { it.id }, merged.phase.mergedIds)
        assertNull(merged.pausedTemplateWeek)
        // Posle spajanja nijedne dve faze se ne preklapaju (DB 5.7).
        val sorted = plan.recoveryPhases.map { it.phase }.sortedBy { it.start }
        assertTrue(sorted.zipWithNext().all { (a, b) -> a.end.isBefore(b.start) })
    }

    @Test
    fun `merged final deload applies elbow limits without changing the confirmed phase`() {
        val (cycle, _) = fixture("letnji", "elbow-L0P0-default")
        val input = CyclePlanInput(cycle.copy(startPhases = ElbowPhases(ElbowPhase.L3, DipsPhase.P2)))
        val result = buildCyclePlan(input, config, on)
        val overlap = result.recoveryPhases.single { it.sources.size > 1 }
        val checkpoint = result.plan.days.filter { it.weekIndex in overlap.weekIndexes }

        assertTrue(checkpoint.isNotEmpty())
        assertTrue(checkpoint.all { it.weekKind == WeekKind.DELOAD && it.elbowPhase == ElbowPhase.L1 })
        val taper = result.plan.days.filter { it.weekKind == WeekKind.TAPER }
        val legacyDays = Engine.generateCycle(input.cycle).days.associateBy { it.date }
        assertTrue(taper.isNotEmpty() && taper.all { it.elbowPhase == legacyDays.getValue(it.date).elbowPhase })
    }

    @Test
    fun `same input gives identical output and hashes, the inputs json hashes to the stamp`() {
        val (cycle, _) = fixture("zimski", "elbow-L0P0-default")
        val input = CyclePlanInput(cycle, trainingMaxes = mapOf(TestCode.Z to 12), safety = forbidDips())
        val first = buildCyclePlan(input, config, on)
        val second = buildCyclePlan(input.copy(), config, on)
        assertEquals(first, second)
        assertEquals(first.outputHash(), second.outputHash())
        val envelope = EngineJson.parseToJsonElement(cyclePlanInputsJson(input, config, on))
        assertEquals(first.stamp.inputsHash, Canonical.inputsHash(envelope))
        assertEquals(first.stamp.inputsHash, first.plan.inputsHash)
        assertTrue(TestCode.Z in first.trainingMaxBases)

        val later = buildCyclePlan(input, config, on.plusDays(1))
        assertNotEquals(first.stamp.inputsHash, later.stamp.inputsHash)
        assertEquals(first.plan.days, later.plan.days)
    }

    @Test
    fun `modifications are numbered across the cycle and point at the stored week index`() {
        val (cycle, _) = fixture("zimski", "elbow-L0P0-default")
        val plan = buildCyclePlan(CyclePlanInput(cycle, safety = forbidDips()), config, on)
        assertTrue(plan.modifications.isNotEmpty())
        assertEquals((1..plan.modifications.size).toList(), plan.modifications.map { it.seq })
        val weekOfDate = plan.plan.days.associate { it.date to it.weekIndex }
        for (change in plan.modifications) {
            val date = change.target.date ?: continue
            assertEquals(weekOfDate[date.toString()], change.target.weekIndex)
        }
    }

    @Test
    fun `full elbow cycle builds well under two seconds on the JVM`() {
        val (cycle, _) = fixture("zimski", "elbow-L0P0-default")
        val input = CyclePlanInput(cycle, safety = forbidDips())
        buildCyclePlan(input, config, on)
        val millis = measureTimeMillis { buildCyclePlan(input, config, on) }
        println("CyclePlan zimski elbow: $millis ms")
        assertTrue(millis < 2_000, "baseline took $millis ms")
        // Legacy generator ostaje referenca istog kalendara.
        assertEquals(Engine.generateCycle(cycle).endDate, buildCyclePlan(input, config, on).plan.endDate)
    }

    private fun forbidDips(): SafetyConstraints =
        SafetyConstraints(
            restrictions = listOf(Restriction(RestrictionKind.FORBID_EXERCISE, exercise = ExerciseCode.PROPADANJE)),
        )

    private fun fixture(
        template: String,
        variant: String,
    ): Pair<CycleInput, GeneratedPlan> {
        val fixture = Fixtures.jsonObject("parity/cycle-$template-$variant-golden.json")
        return EngineJson.decodeFromJsonElement<CycleInput>(fixture.getValue("input")) to
            EngineJson.decodeFromJsonElement<GeneratedPlan>(fixture.getValue("output"))
    }
}
