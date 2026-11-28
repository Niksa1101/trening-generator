package dev.trening.engine.week

import dev.trening.engine.Engine
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.elbow.ProjectionInput
import dev.trening.engine.elbow.byWeek
import dev.trening.engine.elbow.dipsParams
import dev.trening.engine.elbow.elbowParams
import dev.trening.engine.elbow.projectPhases
import dev.trening.engine.elbow.pullCapFor
import dev.trening.engine.injury.PhaseCaps
import dev.trening.engine.injury.Restriction
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.legacy.cycleCalendar
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.CycleInput
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.SpecPriority
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekDraft
import dev.trening.engine.model.WeekKind
import dev.trening.engine.recovery.ExecutedWeek
import dev.trening.engine.recovery.RecoveryDisposition
import dev.trening.engine.recovery.RecoveryPhase
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.specialization.SpecializationInput
import dev.trening.engine.specialization.SpecializationTarget
import dev.trening.engine.testing.Fixtures
import dev.trening.engine.testing.Golden
import dev.trening.engine.testing.JsonComparator
import dev.trening.engine.testing.Property
import dev.trening.engine.testing.Slow
import dev.trening.engine.testing.V2
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.decodeFromJsonElement
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.assertThrows
import java.time.LocalDate
import kotlin.math.floor
import kotlin.system.measureTimeMillis

@V2
class BuildWeekTest {
    private val config = RuleConfigs.V1
    private val evaluation = LocalDate.of(2026, 11, 23)
    private val letnji = fixture("letnji", "normal-default").first
    private val firstTraining = LocalDate.parse(letnji.startDate).plusWeeks(1)

    @Golden
    @TestFactory
    fun `AT24 one week at a time equals each legacy golden cycle`(): List<DynamicTest> =
        listOf("letnji", "beast", "zimski").flatMap { template ->
            listOf("normal-default", "elbow-L0P0-default").map { variant ->
                DynamicTest.dynamicTest("$template $variant") {
                    val (cycle, legacy) = fixture(template, variant)
                    val weeks = buildCycle(cycle)
                    val original = Engine.generateCycle(cycle)
                    val serializer = ListSerializer(ListSerializer(GeneratedBlock.serializer()))
                    assertEquals(listOf(WeekKind.TEST) + legacy.weeks.map { it.weekKind }, weeks.map { it.weekKind })
                    assertTrue(weeks.first().days.any { it.role == TrainingDayRole.TEST })
                    for ((week, expected) in weeks.drop(1).zip(legacy.weeks)) {
                        assertEquals(expected.weekIndex + 1, week.weekIndex)
                        assertEquals(expected.templateWeek, week.templateWeek)
                        assertEquals(expected.omitted, week.omitted)
                        val generated = legacy.days.filter { it.weekIndex == expected.weekIndex }
                        assertEquals(generated.map { LocalDate.parse(it.date) }, week.days.map { it.date })
                        val actual = week.days.map { it.blocks }
                        val direct = original.days.filter { it.weekIndex == expected.weekIndex }.map { it.blocks }
                        assertEquals(direct, actual)
                        val differences =
                            JsonComparator.differences(
                                EngineJson.encodeToJsonElement(serializer, generated.map { it.blocks }),
                                EngineJson.encodeToJsonElement(serializer, actual),
                            )
                        assertTrue(differences.isEmpty(), differences.joinToString())
                        assertEquals(
                            generated.map { it.elbowPhase to it.dipsPhase },
                            week.days.map {
                                it.elbowPhase to
                                    it.dipsPhase
                            },
                        )
                        assertEquals(generated.map { it.title to it.notes }, week.days.map { it.title to it.notes })
                    }
                }
            }
        }

    @Test
    fun appliesRestrictionToOneTrainingDayAndLeavesLaterDaysAvailable() {
        val input = CyclePlanInput(cycle = letnji)
        val original = buildCyclePlan(input, config, evaluation)
        val exercise = ExerciseCode.SKLEK
        val withExercise =
            original.plan.days.filter { day ->
                day.blocks.any { block ->
                    block.items.any {
                        it.exerciseCode ==
                            exercise
                    }
                }
            }
        val date = LocalDate.parse(withExercise.first().date)
        val restriction =
            DatedRestriction(Restriction(RestrictionKind.FORBID_EXERCISE, exercise = exercise), date, date)
        val restricted = buildCyclePlan(input.copy(datedRestrictions = listOf(restriction)), config, evaluation)
        val exerciseDays =
            restricted.plan.days.filter { day ->
                day.blocks.any { block -> block.items.any { it.exerciseCode == exercise } }
            }
        val affected = restricted.plan.days.single { it.date == date.toString() }
        assertTrue(affected.blocks.flatMap { it.items }.none { it.exerciseCode == exercise })
        assertEquals(withExercise.drop(1).map { it.date }, exerciseDays.map { it.date })
        assertTrue(withExercise.size > 1)
    }

    @Test
    fun `training max supplies the base and companion metadata`() {
        val input =
            WeekInput(
                cycle = letnji.copy(tests = letnji.tests.filterNot { it.code == TestCode.Z }),
                weekIndex = 2,
                weekStart = firstTraining,
                trainingMaxes = mapOf(TestCode.Z to 20),
            )
        val week = build(input)
        assertEquals(setOf(TestCode.Z), week.trainingMaxBases)
        val pulls =
            week.days
                .flatMap { it.blocks }
                .flatMap { it.items }
                .filter { it.baseCode == TestCode.Z }
        assertTrue(pulls.isNotEmpty())
        assertTrue(pulls.all { it.baseValue == 20 })
        // Bez izvedene nedelje nema merila napretka: doza je sablon iz TM-a (T078).
        assertTrue(week.modifications.none { it.stage in setOf(PipelineStage.BUDGET, PipelineStage.PROGRESSION) })
        assertEquals(TrainingDayRole.PERFORMANCE, week.days.first().role)
        assertEquals(TrainingDayRole.VOLUME_HYPERTROPHY, week.days.first { it.date == firstTraining.plusDays(3) }.role)
        assertNotEquals(week.stamp.inputsHash, Engine.buildWeek(input, config, evaluation.plusDays(1)).stamp.inputsHash)
    }

    @Test
    fun `AT28 checks all hidden work and enforces specialization restrictions`() {
        val cases =
            listOf(
                Triple("letnji", BlockKind.ABS, ExerciseCode.CRUNCH),
                Triple("letnji", BlockKind.HIIT, ExerciseCode.MOUNTAIN_CLIMBERS),
                Triple("letnji", BlockKind.SUPERSET, ExerciseCode.PROPADANJE),
                Triple("zimski", BlockKind.ACTIVE_REST, ExerciseCode.AUSTRALIJSKI_ZGIB),
            )
        for ((template, kind, exercise) in cases) {
            val cycle = fixture(template, "normal-default").first
            val input = WeekInput(cycle, 2, LocalDate.parse(cycle.startDate).plusWeeks(1))
            assertTrue(
                build(input).days.flatMap { it.blocks }.any {
                    it.kind == kind &&
                        it.items.any { item -> item.exerciseCode == exercise }
                },
            )
            val restricted = build(input.copy(safety = forbid(exercise)))
            assertTrue(
                restricted.days
                    .flatMap { it.blocks }
                    .flatMap { it.items }
                    .none { it.exerciseCode == exercise },
            )
            assertTrue(restricted.modifications.any { it.stage == PipelineStage.INJURY })
        }
        val spec =
            SpecializationInput(
                goal = letnji.goal,
                targets = listOf(SpecializationTarget(MuscleGroup.DELT_SIDE, SpecPriority.DEVELOP)),
                equipment = listOf(EquipmentKind.DUMBBELL),
                safety = forbid(ExerciseCode.ODRUCENJE_BUCICAMA),
            )
        val withSpec = build(WeekInput(letnji, 2, firstTraining, specialization = spec))
        assertTrue(withSpec.modifications.any { it.stage == PipelineStage.SPECIALIZATION })
        assertTrue(
            withSpec.days.flatMap { it.blocks }.flatMap { it.items }.none {
                it.exerciseCode ==
                    ExerciseCode.ODRUCENJE_BUCICAMA
            },
        )
    }

    @Test
    fun `recovery uses executed evidence and pauses when dose is unavailable`() {
        val baseline = build(WeekInput(letnji, 2, firstTraining))
        val executed =
            ExecutedWeek(
                WeekDraft(baseline.weekIndex, baseline.weekKind, baseline.templateWeek, baseline.days),
                completed = true,
                tolerated = true,
                representative = true,
            )
        val next = WeekInput(letnji, 3, firstTraining.plusWeeks(1), recovery = RecoveryPhaseType.REACTIVE_DELOAD)
        val absent = build(next)
        assertEquals(WeekKind.PAUZA, absent.weekKind)
        assertEquals(RecoveryDisposition.NEEDS_TOLERATED_WEEK, absent.recoveryDisposition)
        assertTrue(absent.days.all { it.dayType == DayType.ODMOR && it.blocks.isEmpty() })

        val shaped = build(next.copy(actualWeeks = listOf(executed)))
        assertEquals(RecoveryDisposition.APPLIED, shaped.recoveryDisposition)
        assertEquals(WeekKind.REAKTIVNI_DELOAD, shaped.weekKind)
        assertTrue(shaped.days.all { it.weekKind == shaped.weekKind })
        assertTrue(shaped.modifications.any { it.stage == PipelineStage.RECOVERY })
        assertTrue(shaped.days.flatMap { it.blocks }.isNotEmpty())

        val upcoming =
            RecoveryPhase("later", RecoveryPhaseType.TAPER, next.weekStart.plusWeeks(1), next.weekStart.plusWeeks(1))
        val outside = build(next.copy(recovery = null, recoveryPhases = listOf(upcoming)))
        assertEquals(WeekKind.TRENING, outside.weekKind)
        assertEquals(null, outside.recoveryDisposition)
        val taper = next.copy(recovery = RecoveryPhaseType.TAPER, actualWeeks = listOf(executed), taperAllowed = false)
        assertEquals(RecoveryDisposition.POSTPONED, build(taper).recoveryDisposition)
    }

    @Test
    fun `an inserted recovery week preserves the template cursor and phase projection`() {
        val elbow = fixture("letnji", "elbow-L0P0-default").first
        val start = LocalDate.parse(elbow.startDate).plusWeeks(1)
        val original = build(WeekInput(elbow, 2, start))
        val delayed = build(WeekInput(elbow, 3, start.plusWeeks(1), calendarWeekIndex = 2))
        assertEquals(original.templateWeek, delayed.templateWeek)
        assertEquals(original.days.map { it.elbowPhase }, delayed.days.map { it.elbowPhase })
        assertEquals(original.days.map { it.blocks }, delayed.days.map { it.blocks })
        assertTrue(delayed.days.all { it.weekIndex == 3 })
        assertEquals(start.plusWeeks(1), delayed.days.first().date)
    }

    @Test
    fun `adaptive elbow plan rounds below the projected phase cap`() {
        val elbow = fixture("letnji", "elbow-L0P0-default").first
        val start = LocalDate.parse(elbow.startDate).plusWeeks(1)
        val input = WeekInput(elbow, 2, start, trainingMaxes = mapOf(TestCode.Z to 13))
        val dryRun =
            build(
                input.copy(
                    safety = SafetyConstraints(phaseCaps = PhaseCaps(pullVolumeFactor = 0.25, restFactor = 2.0)),
                ),
            )
        val adaptive = build(input)
        val pulls =
            adaptive.days
                .filter { it.elbowPhase == ElbowPhase.L0 }
                .flatMap { it.blocks }
                .flatMap { it.items }
                .filter { getExercise(it.exerciseCode).pattern == Pattern.VUCA && it.baseValue != null }
        assertTrue(pulls.isNotEmpty())
        for (item in pulls) {
            assertTrue(
                (item.repsScheme ?: listOfNotNull(item.reps)).all {
                    it <=
                        floor(0.6 * checkNotNull(item.baseValue)).toInt()
                },
            )
        }

        fun pullReps(plan: WeekPlan): Int {
            val draft = WeekDraft(plan.weekIndex, plan.weekKind, plan.templateWeek, plan.days)
            return countBudget(draft).weekly.byFamily[Pattern.VUCA]?.reps ?: 0
        }
        assertTrue(pullReps(dryRun) <= pullReps(adaptive))
    }

    @Test
    fun `elbow specialization with training maxes respects projected daily caps`() {
        val initialPhases = ElbowPhases(ElbowPhase.L0, DipsPhase.P4)
        val cycle =
            fixture("zimski", "elbow-L0P0-default").first.copy(
                startPhases = initialPhases,
                tolerated = listOf(ToleratedVolume(ExerciseCode.AUSTRALIJSKI_ZGIB, repsPerSet = 25)),
            )
        val firstTraining = LocalDate.parse(cycle.startDate).plusWeeks(1)
        val projection = ProjectionInput(initialPhases, firstTraining.toString(), emptyList())
        val spec =
            SpecializationInput(
                goal = cycle.goal,
                targets = listOf(SpecializationTarget(MuscleGroup.DELT_SIDE, SpecPriority.DEVELOP)),
                equipment = listOf(EquipmentKind.DUMBBELL),
            )
        val week =
            build(
                WeekInput(
                    cycle,
                    4,
                    firstTraining.plusWeeks(2),
                    trainingMaxes =
                        mapOf(TestCode.Z to 13, TestCode.S to 23, TestCode.A to 13, TestCode.B to 11, TestCode.P to 13),
                    specialization = spec,
                ),
            )

        val checkedPatterns = mutableSetOf<Pattern>()
        val dipsFamilies = setOf(ExerciseFamily.PROPADANJE, ExerciseFamily.P_PREVEZBA)
        var checkedDips = false
        for (day in week.days) {
            val phases = projectPhases(projection, day.date.toString())
            assertEquals(phases.elbow.phase, day.elbowPhase)
            assertEquals(phases.dips.phase, day.dipsPhase)
            val pullCap = pullCapFor(phases.elbow.phase, phases.elbow.weekInPhase)
            val pushCap = elbowParams(phases.elbow.phase).pushCap
            val dipsCap = dipsParams(phases.dips.phase).cap?.let { byWeek(it, phases.dips.weekInPhase) }
            for (item in day.blocks.flatMap { it.items }) {
                val base = item.baseValue ?: continue
                val exercise = getExercise(item.exerciseCode)
                val isDips = exercise.family in dipsFamilies
                val cap =
                    listOfNotNull(
                        pullCap.takeIf { exercise.pattern == Pattern.VUCA },
                        pushCap.takeIf { exercise.pattern == Pattern.POTISAK },
                        dipsCap.takeIf { isDips },
                    ).minOrNull() ?: continue
                val reps = item.repsScheme ?: listOfNotNull(item.reps)
                if (reps.isEmpty()) continue
                exercise.pattern?.let { checkedPatterns += it }
                checkedDips = checkedDips || isDips
                assertTrue(item.pct?.let { it <= cap } ?: true, "${day.date} ${item.exerciseCode}: ${item.pct}")
                assertTrue(reps.all { it <= floor(cap * base).toInt() }, "${day.date} ${item.exerciseCode}: $reps")
            }
        }
        assertEquals(setOf(Pattern.VUCA, Pattern.POTISAK), checkedPatterns)
        assertTrue(checkedDips)
        assertTrue(
            week.modifications.any {
                it.reason == ReasonCode.VALIDATOR_CAP_EXCEEDED && it.target.exercise == ExerciseCode.AUSTRALIJSKI_ZGIB
            },
        )
    }

    @Test
    fun `hard stop still removes all work after a successful baseline`() {
        val input =
            WeekInput(
                letnji,
                2,
                firstTraining,
                safety = SafetyConstraints(hardStop = true, actions = listOf(SafetyAction.STOP_SESSION)),
            )
        val week = build(input)
        assertTrue(week.days.all { it.blocks.isEmpty() && it.dayType == DayType.ODMOR })
        assertTrue(week.modifications.isNotEmpty())
    }

    @Test
    fun `invalid dates indices and negative maxima fail with an input error`() {
        val inputs =
            listOf(
                WeekInput(letnji, 0, firstTraining),
                WeekInput(letnji, 2, firstTraining, trainingMaxes = mapOf(TestCode.Z to -1)),
                WeekInput(letnji, 200, firstTraining),
                WeekInput(letnji, 2, firstTraining.minusDays(1)),
                WeekInput(letnji, 1, firstTraining),
                WeekInput(letnji, 2, firstTraining, calendarWeekIndex = 3),
            )
        assertTrue(inputs.all { assertThrows<EngineException> { build(it) }.code == "invalid_input" })
    }

    @Test
    @OptIn(io.kotest.common.ExperimentalKotest::class)
    @Property
    fun `AT26 deterministic changes and final dose invariants`() {
        runBlocking {
            checkAll(
                PropTestConfig(seed = 74_2026L, iterations = 1_000),
                Arb.int(0..50),
                Arb.int(0..10),
            ) { base, tenth ->
                val cap = tenth / 10.0
                val input =
                    WeekInput(
                        letnji,
                        2,
                        firstTraining,
                        trainingMaxes = mapOf(TestCode.Z to base),
                        safety = SafetyConstraints(phaseCaps = PhaseCaps(pullPct = cap)),
                    )
                val first = build(input)
                assertEquals(first, build(input))
                assertEquals((1..first.modifications.size).toList(), first.modifications.map { it.seq })
                for (block in first.days.flatMap { it.blocks }) {
                    assertFalse(block.sets == 0)
                    for (item in block.items) {
                        val reps = item.repsScheme ?: listOfNotNull(item.reps)
                        assertTrue(reps.all { it > 0 })
                        assertFalse(item.durationSec == 0)
                        val value = item.baseValue
                        if (value != null && getExercise(item.exerciseCode).pattern == Pattern.VUCA) {
                            assertTrue(reps.all { it <= floor(cap * value).toInt() })
                        }
                        if (block.kind == BlockKind.SILAZNE) assertEquals(reps.sortedDescending(), reps)
                        if (block.kind == BlockKind.PIRAMIDA_PUNA) assertEquals(reps.reversed(), reps)
                    }
                }
            }
        }
    }

    @Test
    @Slow
    fun `full cycle builds within two seconds on the JVM`() {
        val cycle = fixture("zimski", "elbow-L0P0-default").first
        val maxes = mapOf(TestCode.Z to 16, TestCode.S to 58, TestCode.A to 38, TestCode.B to 30)
        buildCycle(cycle, maxes) // warm the JVM
        val elapsed = measureTimeMillis { assertTrue(buildCycle(cycle, maxes).size >= 10) }
        println("buildWeek full Zimski elbow cycle: ${elapsed}ms")
        assertTrue(elapsed < 2_000, "full cycle: ${elapsed}ms")
    }

    private fun build(input: WeekInput): WeekPlan = Engine.buildWeek(input, config, evaluation)

    private fun buildCycle(
        cycle: CycleInput,
        maxes: Map<TestCode, Int> = emptyMap(),
    ): List<WeekPlan> =
        cycleCalendar(cycle.goal, cycle.startDate, cycle.elbowMode, cycle.template).map { calendar ->
            build(WeekInput(cycle, calendar.weekIndex + 1, LocalDate.parse(calendar.startDate), trainingMaxes = maxes))
        }

    private fun fixture(
        template: String,
        variant: String,
    ): Pair<CycleInput, GeneratedPlan> {
        val fixture = Fixtures.jsonObject("parity/cycle-$template-$variant-golden.json")
        return EngineJson.decodeFromJsonElement<CycleInput>(fixture.getValue("input")) to
            EngineJson.decodeFromJsonElement<GeneratedPlan>(fixture.getValue("output"))
    }

    private fun forbid(exercise: ExerciseCode): SafetyConstraints =
        SafetyConstraints(restrictions = listOf(Restriction(RestrictionKind.FORBID_EXERCISE, exercise = exercise)))
}
