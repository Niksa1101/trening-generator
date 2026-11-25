package dev.trening.engine.trainingmax

import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.DayType
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TmReason
import dev.trening.engine.model.WeekKind
import dev.trening.engine.readiness.MovementConditions
import dev.trening.engine.readiness.PostWorkoutFacts
import dev.trening.engine.readiness.SessionComparisonKey
import dev.trening.engine.readiness.SessionTolerance
import dev.trening.engine.rules.RuleConfigs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate

class TrainingMaxRevisionTest {
    private val date = LocalDate.parse("2026-12-07")
    private val config = RuleConfigs.current

    @Test
    fun `two comparable exposures can propose an increase with the rep and percentage caps`() {
        val repeated = listOf(easy(0), easy(7))
        assertEquals(TrainingMaxChange(11, TmReason.TREND_UP), proposeTrainingMaxRevision(10, repeated, config))
        assertEquals(TrainingMaxChange(42, TmReason.TREND_UP), proposeTrainingMaxRevision(40, repeated, config))
        assertNull(proposeTrainingMaxRevision(40, repeated.take(1), config))
        assertNull(proposeTrainingMaxRevision(40, listOf(easy(0), easy(7, band = "plava")), config))
        assertNull(proposeTrainingMaxRevision(40, listOf(easy(0), easy(7).copy(readiness = null)), config))
    }

    @Test
    fun `deload and intentional reduction break comparison`() {
        val deload = easy(7).copy(weekKind = WeekKind.DELOAD)
        assertNull(proposeTrainingMaxRevision(40, listOf(easy(-7), easy(0), deload), config))
        assertNull(proposeTrainingMaxRevision(40, listOf(easy(0), deload, easy(14)), config))
        val reduced = easy(7).let { it.copy(session = it.session.copy(intentionallyModified = true)) }
        assertNull(proposeTrainingMaxRevision(40, listOf(easy(0), reduced), config))
    }

    @Test
    fun `performance loss with worse RIR must repeat before a decrease`() {
        val evidence =
            listOf(0L, 7L).map { offset ->
                easy(offset).let { it.copy(session = it.session.copy(performanceRatio = 0.8), rirGap = -1) }
            }
        assertEquals(TrainingMaxChange(36, TmReason.TREND_DOWN), proposeTrainingMaxRevision(40, evidence, config))
        assertNull(proposeTrainingMaxRevision(40, evidence.take(1), config))
    }

    @Test
    fun `recomputes from the first eligible day with legacy rounding and keeps retest`() {
        val before = day(date.minusDays(1), 10)
        val train = day(date, 10)
        val retest = day(date.plusWeeks(1), 10).copy(weekKind = WeekKind.RETEST)
        val input = TrainingMaxReplanInput(TestCode.Z, 20, 16, date, listOf(before, train, retest))
        val result = checkNotNull(replanTrainingMax(input, config, date))
        assertEquals(2, result.days.size)
        assertEquals(
            8,
            result.days
                .first()
                .blocks
                .single()
                .items
                .single()
                .reps,
        )
        assertEquals(
            16,
            result.days
                .first()
                .blocks
                .single()
                .items
                .single()
                .baseValue,
        )
        assertEquals(retest, result.days.last())
    }

    @Test
    fun `manual increases obey both per-revision and weekly rep budgets`() {
        val input = TrainingMaxReplanInput(TestCode.Z, 40, 42, date, listOf(day(date, 20, base = 40)))
        assertEquals(
            21,
            checkNotNull(replanTrainingMax(input, config, date))
                .days
                .single()
                .blocks
                .single()
                .items
                .single()
                .reps,
        )
        assertNull(replanTrainingMax(input.copy(value = 43), config, date))
        val small = input.copy(previous = 2, value = 3, days = listOf(day(date, 2, base = 2, pct = 1.0)))
        assertNull(replanTrainingMax(small, config, date))
    }

    private fun easy(
        offset: Long,
        band: String? = null,
    ): TrainingMaxEvidence {
        val condition = SessionComparisonKey("letnji", 1, listOf(MovementConditions(ExerciseCode.ZGIB, band)))
        return TrainingMaxEvidence(
            session = SessionTolerance(date.plusDays(offset), true, 7, 1.0, comparison = condition),
            weekKind = WeekKind.TRENING,
            readiness = ReadinessStatus.GREEN,
            facts = PostWorkoutFacts(sessionRpe = 7, painAfter = 0),
            rirGap = 2,
        )
    }

    private fun day(
        on: LocalDate,
        reps: Int,
        base: Int = 20,
        pct: Double = 0.5,
    ): GeneratedDay =
        GeneratedDay(
            date = on.toString(),
            weekIndex = 2,
            weekKind = WeekKind.TRENING,
            dayType = DayType.UPPER,
            title = "Zgib",
            blocks =
                listOf(
                    GeneratedBlock(
                        position = 0,
                        kind = BlockKind.RAVNE,
                        sets = 3,
                        restKind = RestKind.FIKSNA,
                        restSec = 180,
                        items =
                            listOf(
                                GeneratedItem(
                                    position = 0,
                                    exerciseCode = ExerciseCode.ZGIB,
                                    baseCode = TestCode.Z,
                                    baseValue = base,
                                    pct = pct,
                                    plannedPct = pct,
                                    reps = reps,
                                    perLeg = false,
                                ),
                            ),
                    ),
                ),
        )
}
