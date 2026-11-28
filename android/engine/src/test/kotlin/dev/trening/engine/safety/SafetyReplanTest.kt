package dev.trening.engine.safety

import dev.trening.engine.injury.InjuryInput
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.injury.evaluateInjury
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.GeneratedWeek
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind
import dev.trening.engine.rules.RuleConfigs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDate

class SafetyReplanTest {
    private val config = RuleConfigs.current
    private val on = LocalDate.of(2026, 12, 9)

    private fun item(
        code: ExerciseCode,
        position: Int = 0,
    ) = GeneratedItem(position = position, exerciseCode = code, reps = 8, perLeg = false)

    private fun block(
        position: Int,
        vararg codes: ExerciseCode,
        kind: BlockKind = BlockKind.RAVNE,
    ) = GeneratedBlock(
        position = position,
        kind = kind,
        sets = 4,
        restKind = RestKind.FIKSNA,
        restSec = 90,
        items = codes.mapIndexed { index, code -> item(code, index) },
    )

    private fun day(
        date: String,
        type: DayType,
        blocks: List<GeneratedBlock>,
    ) = GeneratedDay(
        date = date,
        weekIndex = 2,
        weekKind = WeekKind.TRENING,
        templateWeek = 1,
        templateDay = 1,
        dayType = type,
        title = "Dan",
        blocks = blocks,
    )

    private val days =
        listOf(
            day("2026-12-07", DayType.UPPER, listOf(block(0, ExerciseCode.CHIN_UP))),
            day("2026-12-09", DayType.UPPER, listOf(block(0, ExerciseCode.CHIN_UP), block(1, ExerciseCode.PROPADANJE))),
            day("2026-12-10", DayType.NOGE, listOf(block(0, ExerciseCode.CUCANJ))),
            day("2026-12-11", DayType.ODMOR, emptyList()),
        )
    private val weeks = listOf(GeneratedWeek(2, WeekKind.TRENING, 1, "2026-12-07", "2026-12-13", emptyList()))

    private fun elbow(): SafetyConstraints =
        evaluateInjury(
            InjuryInput(
                BodyRegion.ELBOW,
                status = InjuryStatus.ACTIVE,
                elbowPhase = ElbowPhase.L0,
                dipsPhase = DipsPhase.P0,
            ),
            config,
            on,
        ).constraints

    private fun input(constraints: SafetyConstraints = elbow()) =
        SafetyReplanInput(
            from = on,
            days = days,
            weeks = weeks,
            roles = days.associate { it.date to TrainingDayRole.PERFORMANCE },
            constraints = constraints,
            endDate = "2027-01-24",
            trainingWeeks = 6,
        )

    @Test
    fun `dani pre from ostaju van revizije, zabranjeno se izbacuje, prazan dan postaje odmor`() {
        val result = replanForSafety(input(), config, on)
        val dates = result.plan.days.map { it.date }
        assertEquals(listOf("2026-12-09", "2026-12-10", "2026-12-11"), dates)
        val upper = result.plan.days.first()
        assertEquals(DayType.ODMOR, upper.dayType)
        assertTrue(upper.blocks.isEmpty())
        assertEquals(TrainingDayRole.REST, result.roles["2026-12-09"])
        assertNull(result.roles["2026-12-07"])
        assertEquals(ElbowPhase.L0, result.plan.days[1].elbowPhase)
        assertEquals(DipsPhase.P0, result.plan.days[1].dipsPhase)
        assertNull(result.plan.days[2].elbowPhase)
        assertEquals(
            ExerciseCode.CUCANJ,
            result.plan.days[1]
                .blocks
                .single()
                .items
                .single()
                .exerciseCode,
        )
        assertTrue(result.changed)
        assertTrue(result.modifications.isNotEmpty())
        assertTrue(result.modifications.all { it.stage == PipelineStage.INJURY })
        assertTrue(result.modifications.any { it.reason == ReasonCode.INJURY_FORBIDDEN_FAMILY })
        assertEquals((1..result.modifications.size).toList(), result.modifications.map { it.seq })
        assertEquals(listOf(2), result.plan.weeks.map { it.weekIndex })
        assertEquals("2027-01-24", result.plan.endDate)
        assertEquals(result.stamp.inputsHash, result.plan.inputsHash)
    }

    @Test
    fun `poostravanje L4 na L3 cuva L1 deloada i nezavisno bira strozu P fazu`() {
        val pushup =
            block(0, ExerciseCode.SKLEK).let { block ->
                block.copy(items = listOf(block.items.single().copy(pct = 1.0, baseValue = 20, reps = 20)))
            }
        val deload =
            day(on.toString(), DayType.UPPER, listOf(pushup, block(1, ExerciseCode.CHIN_UP))).copy(
                weekKind = WeekKind.LAKAT_DELOAD,
                elbowPhase = ElbowPhase.L1,
                dipsPhase = DipsPhase.P4,
            )
        val next =
            day(on.plusDays(1).toString(), DayType.UPPER, listOf(pushup)).copy(
                elbowPhase = ElbowPhase.L4,
                dipsPhase = DipsPhase.P1,
            )
        val constraints = SafetyConstraints(elbowPhase = ElbowPhase.L3, dipsPhase = DipsPhase.P3)
        val result = replanForSafety(input(constraints).copy(days = listOf(deload, next)), config, on)
        val (revisedDeload, revisedNext) = result.plan.days
        assertEquals(ElbowPhase.L1, revisedDeload.elbowPhase)
        assertEquals(DipsPhase.P3, revisedDeload.dipsPhase)
        val deloadItem =
            revisedDeload.blocks
                .single()
                .items
                .single()
        assertEquals(ExerciseCode.SKLEK, deloadItem.exerciseCode)
        assertEquals(0.75, deloadItem.pct)
        assertEquals(15, deloadItem.reps)
        assertEquals(ElbowPhase.L3, revisedNext.elbowPhase)
        assertEquals(DipsPhase.P1, revisedNext.dipsPhase)
        assertEquals(
            0.9,
            revisedNext.blocks
                .single()
                .items
                .single()
                .pct,
        )
    }

    @Test
    fun `isti ulaz daje isti izlaz i isti hash`() {
        val first = replanForSafety(input(), config, on)
        val second = replanForSafety(input(), config, on)
        assertEquals(first.plan, second.plan)
        assertEquals(first.stamp, second.stamp)
    }

    @Test
    fun `bez ogranicenja nista se ne menja`() {
        val result = replanForSafety(input(SafetyConstraints()), config, on)
        assertFalse(result.changed)
        assertTrue(result.modifications.isEmpty())
    }

    @Test
    fun `dupli datum je greska ulaza`() {
        assertThrows<EngineException> {
            replanForSafety(input().copy(days = days + days.last()), config, on)
        }
    }

    @Test
    fun `stop sesije prekida sve necekirane serije, cekirane ostaju`() {
        val urgent =
            evaluateInjury(
                InjuryInput(BodyRegion.OTHER, symptoms = listOf(SafetySymptom.CHEST_PAIN)),
                config,
                on,
            ).constraints
        assertTrue(urgent.stopsSession())
        val items =
            listOf(
                StopItem(0, 0, BlockKind.RAVNE, ExerciseCode.CUCANJ, 4, setOf(0, 1)),
                StopItem(0, 1, BlockKind.RAVNE, ExerciseCode.CUCANJ, 3, setOf(0, 1, 2)),
                StopItem(1, 0, BlockKind.TEKST, ExerciseCode.CUCANJ, 0, emptySet()),
            )
        assertEquals(listOf(StopMark(0, 0, 2)), stopMarks(items, urgent))
    }

    @Test
    fun `lokalni stop prekida samo pogodjene obrasce i ne pomera granicu unazad`() {
        val elbowStop =
            evaluateInjury(
                InjuryInput(BodyRegion.ELBOW, symptoms = listOf(SafetySymptom.SHARP_PAIN)),
                config,
                on,
            ).constraints
        assertFalse(elbowStop.stopsSession())
        val items =
            listOf(
                StopItem(0, 0, BlockKind.RAVNE, ExerciseCode.ZGIB, 4, setOf(0, 2)),
                StopItem(1, 0, BlockKind.RAVNE, ExerciseCode.CUCANJ, 4, emptySet()),
                StopItem(2, 0, BlockKind.RAVNE, ExerciseCode.SKLEK, 4, emptySet(), cancelledFromSet = 0),
                StopItem(3, 0, BlockKind.RAVNE, ExerciseCode.SKLEK, 4, emptySet(), cancelledFromSet = 3),
            )
        assertEquals(listOf(StopMark(0, 0, 1), StopMark(3, 0, 0)), stopMarks(items, elbowStop))
    }

    @Test
    fun `hard stop bez akcija zaustavlja sesiju i prva necekirana serija`() {
        assertTrue(SafetyConstraints(hardStop = true).stopsSession())
        assertFalse(SafetyConstraints().stopsSession())
        assertEquals(1, firstUncheckedSet(3, setOf(0, 2)))
        assertNull(firstUncheckedSet(2, setOf(0, 1)))
    }
}
