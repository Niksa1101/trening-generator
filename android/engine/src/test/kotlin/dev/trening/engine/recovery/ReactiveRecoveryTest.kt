package dev.trening.engine.recovery

import dev.trening.engine.injury.InjuryInput
import dev.trening.engine.injury.injuryConstraints
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.GeneratedWeek
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekDraft
import dev.trening.engine.model.WeekKind
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.validation.validatePlan
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class ReactiveRecoveryTest {
    private val config = RuleConfigs.current
    private val firstMonday = LocalDate.of(2026, 12, 7)
    private val on = LocalDate.of(2026, 12, 10)

    private fun block(sets: Int = 5) =
        GeneratedBlock(
            position = 0,
            kind = BlockKind.RAVNE,
            sets = sets,
            restKind = RestKind.FIKSNA,
            restSec = 60,
            items =
                listOf(
                    GeneratedItem(
                        position = 0,
                        exerciseCode = ExerciseCode.AUSTRALIJSKI_ZGIB,
                        reps = 10,
                        perLeg = false,
                    ),
                ),
        )

    private fun day(
        date: LocalDate,
        index: Int,
        kind: WeekKind,
        type: DayType,
        template: Int?,
        elbow: ElbowPhase? = null,
    ) = GeneratedDay(
        date = date.toString(),
        weekIndex = index,
        weekKind = kind,
        templateWeek = template,
        templateDay = if (type == DayType.ODMOR) null else 1,
        dayType = type,
        title = if (type == DayType.ODMOR) "Odmor" else "Dan ${date.dayOfWeek.value}",
        elbowPhase = elbow,
        blocks = if (type == DayType.ODMOR) emptyList() else listOf(block()),
    )

    private fun weekDays(
        index: Int,
        kind: WeekKind,
        template: Int?,
        elbow: ElbowPhase? = null,
    ): List<GeneratedDay> {
        val start = firstMonday.plusDays(7L * (index - 1))
        val types =
            listOf(
                DayType.UPPER,
                DayType.NOGE,
                DayType.ODMOR,
                DayType.UPPER,
                DayType.NOGE,
                DayType.UPPER,
                DayType.ODMOR,
            )
        return types.mapIndexed {
            offset,
            type,
            ->
            day(start.plusDays(offset.toLong()), index, kind, type, template, elbow)
        }
    }

    private fun weekRow(
        index: Int,
        kind: WeekKind,
        template: Int?,
    ): GeneratedWeek {
        val start = firstMonday.plusDays(7L * (index - 1))
        return GeneratedWeek(index, kind, template, start.toString(), start.plusDays(6).toString(), emptyList())
    }

    private fun weeks() =
        listOf(
            weekRow(1, WeekKind.TRENING, 1),
            weekRow(2, WeekKind.TRENING, 2),
            weekRow(3, WeekKind.TRENING, 3),
            weekRow(4, WeekKind.DELOAD, null),
        )

    private fun days(elbow: ElbowPhase? = null) =
        weekDays(1, WeekKind.TRENING, 1, elbow) +
            weekDays(2, WeekKind.TRENING, 2, elbow) +
            weekDays(3, WeekKind.TRENING, 3, elbow) +
            weekDays(4, WeekKind.DELOAD, null, elbow)

    private fun executedWeekOne(
        tolerated: Boolean = true,
        representative: Boolean = true,
    ) = ExecutedWeek(
        actual =
            WeekDraft(
                weekIndex = 1,
                weekKind = WeekKind.TRENING,
                templateWeek = 1,
                days =
                    weekDays(1, WeekKind.TRENING, 1).filter { it.blocks.isNotEmpty() }.map {
                        DraftDay(
                            date = LocalDate.parse(it.date),
                            weekIndex = 1,
                            weekKind = WeekKind.TRENING,
                            dayType = it.dayType,
                            blocks = it.blocks,
                        )
                    },
            ),
        completed = true,
        tolerated = tolerated,
        representative = representative,
    )

    private fun input(
        from: LocalDate,
        executed: List<ExecutedWeek> = listOf(executedWeekOne()),
        weeks: List<GeneratedWeek> = weeks(),
        days: List<GeneratedDay> = days(),
    ) = ReactiveRecoveryInput(from, weeks, days, executed, "2027-01-03", "reactive-test")

    private fun proposal(input: ReactiveRecoveryInput): ReactiveRecoveryPlan =
        (buildReactiveRecovery(input, config, on) as ReactiveRecoveryOutcome.Proposal).plan

    @Test
    fun `deload then repeated tolerated week then the paused template resumes`() {
        val plan = proposal(input(from = firstMonday.plusDays(7)))

        assertEquals(RecoveryPhaseType.REACTIVE_DELOAD, plan.type)
        assertEquals(2, plan.recoveryWeekIndex)
        assertEquals(14, plan.shiftDays)
        assertEquals("2027-01-17", plan.endDate)
        assertTrue(plan.repeatsToleratedWeek)
        assertEquals(2, plan.pausedTemplateWeek)
        assertEquals(1, plan.resumeTemplateWeek)
        val byIndex = plan.weeks.associateBy { it.weekIndex }
        assertEquals(WeekKind.REAKTIVNI_DELOAD, byIndex.getValue(2).weekKind)
        assertNull(byIndex.getValue(2).templateWeek)
        assertEquals(WeekKind.TRENING, byIndex.getValue(3).weekKind)
        assertEquals(1, byIndex.getValue(3).templateWeek)
        assertEquals("2026-12-21", byIndex.getValue(3).startDate)
        // sve posle deloada je pomereno za dve nedelje, sa istim sadržajem
        assertEquals(2, byIndex.getValue(4).templateWeek)
        assertEquals("2026-12-28", byIndex.getValue(4).startDate)
        assertEquals(WeekKind.DELOAD, byIndex.getValue(6).weekKind)
        assertEquals(listOf(1, 2, 3, 4, 5, 6).drop(1), plan.weeks.map { it.weekIndex })
        assertEquals(plan.days.map { it.date }.distinct(), plan.days.map { it.date })
    }

    @Test
    fun `deload week is lighter than the tolerated week and never heavier than the plan`() {
        val plan = proposal(input(from = firstMonday.plusDays(7)))
        val deload = plan.days.filter { it.weekIndex == 2 }
        val trainingDays = deload.filter { it.blocks.isNotEmpty() }

        assertTrue(trainingDays.isNotEmpty())
        // tolerisana nedelja: 5 trening dana x 5 serija x 10 ponavljanja; deload je najviše polovina (T040)
        val reps =
            trainingDays.sumOf { day ->
                day.blocks.sumOf { block -> (block.sets ?: 0) * block.items.sumOf { it.reps ?: 0 } }
            }
        assertTrue(reps <= 5 * 5 * 10 / 2, "ponavljanja: $reps")
        assertTrue(trainingDays.all { day -> day.blocks.all { block -> block.items.all { (it.targetRir ?: 0) >= 2 } } })
        assertTrue(deload.all { it.templateWeek == null })
        assertTrue(trainingDays.all { day -> day.blocks.all { (it.sets ?: 0) <= 5 } })
        assertEquals(deload.map { it.date }, deload.map { it.date }.sorted())
        assertTrue(plan.modifications.isNotEmpty())
        assertEquals(plan.modifications.indices.map { it + 1 }, plan.modifications.map { it.seq })
    }

    @Test
    fun `repeated week keeps the tolerated content on new dates`() {
        val plan = proposal(input(from = firstMonday.plusDays(7)))
        val repeated = plan.days.filter { it.weekIndex == 3 }
        val original = weekDays(1, WeekKind.TRENING, 1)

        assertEquals(7, repeated.size)
        assertEquals(original.map { it.blocks }, repeated.map { it.blocks })
        assertEquals(original.map { it.dayType }, repeated.map { it.dayType })
        assertEquals(original.map { LocalDate.parse(it.date).plusDays(14).toString() }, repeated.map { it.date })
        assertEquals(original.map { it.date }, repeated.map { plan.originByDate.getValue(it.date) })
    }

    @Test
    fun `repeated elbow week passes validation under stricter anchor phases`() {
        val block = block()
        val item = block.items.single()
        val days =
            days(ElbowPhase.L1).map { day ->
                val historical = day.weekIndex == 1
                val blocks =
                    when (day.date) {
                        firstMonday.toString() -> listOf(block.copy(items = listOf(item.copy(baseValue = 16))))
                        firstMonday.plusDays(3).toString() ->
                            listOf(block.copy(items = listOf(item.copy(exerciseCode = ExerciseCode.PROPADANJE))))
                        else -> day.blocks
                    }
                day.copy(
                    elbowPhase = if (historical) ElbowPhase.L2 else ElbowPhase.L1,
                    dipsPhase = if (historical) DipsPhase.P4 else DipsPhase.P0,
                    blocks = blocks,
                )
            }
        val plan = proposal(input(from = firstMonday.plusWeeks(1), days = days))
        val repeated = plan.days.filter { it.weekIndex == 3 }
        val capped = repeated.first()
        val rest = repeated[3]

        assertTrue(repeated.all { it.elbowPhase == ElbowPhase.L1 && it.dipsPhase == DipsPhase.P0 })
        assertEquals(
            9,
            capped.blocks
                .single()
                .items
                .single()
                .reps,
        )
        assertEquals(DayType.ODMOR, rest.dayType)
        assertEquals(TrainingDayRole.REST, plan.roleOverrides[rest.date])

        val draft = PlanDraft(repeated.map { it.toDraft() })
        val originalBlocks = days.filter { it.weekIndex == 1 }.map { it.blocks }
        val reference = PlanDraft(draft.days.zip(originalBlocks) { day, blocks -> day.copy(blocks = blocks) })
        val safety = injuryConstraints(InjuryInput(BodyRegion.ELBOW), ElbowPhase.L1, DipsPhase.P0, emptyList(), on)
        assertTrue(validatePlan(draft, safety, config, reference).modifications.isEmpty())
        assertTrue(
            plan.modifications.any {
                it.target.date == capped.date.let(LocalDate::parse) &&
                    it.stage == PipelineStage.VALIDATOR
            },
        )
        assertEquals(plan.modifications.indices.map { it + 1 }, plan.modifications.map { it.seq })
    }

    private fun GeneratedDay.toDraft() =
        DraftDay(
            date = LocalDate.parse(date),
            weekIndex = weekIndex,
            weekKind = weekKind,
            dayType = dayType,
            blocks = blocks,
        )

    @Test
    fun `mid week effective date keeps the rest of the current week unchanged`() {
        val plan = proposal(input(from = firstMonday.plusDays(4)))
        val keptDays = plan.days.filter { it.weekIndex == 1 }

        assertEquals(weekDays(1, WeekKind.TRENING, 1).drop(4), keptDays)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), plan.weeks.map { it.weekIndex })
        assertEquals(2, plan.recoveryWeekIndex)
        assertEquals(
            keptDays.associate { it.date to it.date },
            plan.originByDate.filterKeys { k ->
                keptDays.any {
                    it.date ==
                        k
                }
            },
        )
    }

    @Test
    fun `without a tolerated week the proposal is a pause of one week`() {
        val plan = proposal(input(from = firstMonday.plusDays(7), executed = emptyList()))

        assertEquals(RecoveryPhaseType.PAUSE, plan.type)
        assertEquals(7, plan.shiftDays)
        assertFalse(plan.repeatsToleratedWeek)
        assertEquals(2, plan.pausedTemplateWeek)
        assertEquals(2, plan.resumeTemplateWeek)
        val pause = plan.days.filter { it.weekIndex == 2 }
        assertTrue(pause.all { it.blocks.isEmpty() && it.dayType == DayType.ODMOR && it.weekKind == WeekKind.PAUZA })
        assertTrue(plan.roleOverrides.values.all { it == TrainingDayRole.REST })
        assertEquals(WeekKind.PAUZA, plan.weeks.first { it.weekIndex == 2 }.weekKind)
        assertEquals(2, plan.weeks.first { it.weekIndex == 3 }.templateWeek)
        assertEquals("2027-01-10", plan.endDate)
        assertTrue(
            plan.modifications
                .single()
                .reason.code == "pause_entry",
        )
        assertTrue(pause.all { plan.originByDate[it.date] == null })
    }

    @Test
    fun `an untolerated or unrepresentative week is not used as the anchor`() {
        val untolerated = proposal(input(from = firstMonday.plusDays(7), executed = listOf(executedWeekOne(false))))
        val unrepresentative =
            proposal(input(from = firstMonday.plusDays(7), executed = listOf(executedWeekOne(representative = false))))

        assertEquals(RecoveryPhaseType.PAUSE, untolerated.type)
        assertEquals(RecoveryPhaseType.PAUSE, unrepresentative.type)
    }

    @Test
    fun `next week that already recovers needs no proposal`() {
        val outcome = buildReactiveRecovery(input(from = firstMonday.plusDays(21)), config, on)

        assertEquals(ReactiveRecoveryOutcome.NotApplicable(ReactiveSkip.ALREADY_RECOVERING), outcome)
    }

    @Test
    fun `no later week means nothing to propose`() {
        val outcome = buildReactiveRecovery(input(from = firstMonday.plusDays(40)), config, on)

        assertEquals(ReactiveRecoveryOutcome.NotApplicable(ReactiveSkip.NO_FUTURE_WEEK), outcome)
    }

    @Test
    fun `elbow phase limits are applied to the deload and the same input gives the same plan`() {
        val withElbow = input(from = firstMonday.plusDays(7), days = days(ElbowPhase.L2))
        val first = proposal(withElbow)
        val second = proposal(withElbow)

        assertEquals(first, second)
        assertEquals(first.stamp.inputsHash, second.stamp.inputsHash)
        assertTrue(first.days.filter { it.weekIndex == 2 }.all { it.weekKind == WeekKind.REAKTIVNI_DELOAD })
    }
}
