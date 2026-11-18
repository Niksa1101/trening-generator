package dev.trening.engine.periodization

import dev.trening.engine.catalog.getExercise
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.WeekKind
import dev.trening.engine.provenance.EngineStamps
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.templates.TemplateMetas
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Izbor cilja je predlog; potvrda i prikaz teksta pripadaju aplikaciji (PRD F14.3). */
fun recommendNextCycle(
    input: NextCycleInput,
    config: RuleConfig,
    on: LocalDate,
): CycleRecommendation {
    val priorities = Priorities.validate(input.priorities)
    if (input.prospectiveDevelopmentWeeks < 0 || input.transitionWeeks !in 1..2 ||
        input.realizedDevelopmentWeeks.values.any { it < 0 }
    ) {
        throw EngineException("invalid_cycle_history", "Neispravne nedelje za naredni ciklus")
    }
    val realized =
        if (input.completedWeeks.isEmpty()) {
            Goal.entries.associateWith { input.realizedDevelopmentWeeks[it] ?: 0 }
        } else {
            Goal.entries.associateWith { goal ->
                input.completedWeeks.count { it.goal == goal && it.kind == WeekKind.TRENING && it.completed }
            }
        }
    val realizedTotal = realized.values.sum()
    val stamp = EngineStamps.create(NextCycleInput.serializer(), input, config, on)
    val candidates =
        TemplateMetas.all
            .map { meta ->
                val deficit =
                    priorities.getValue(meta.goal) / 100.0 *
                        (realizedTotal + input.prospectiveDevelopmentWeeks) - realized.getValue(meta.goal)
                val expectedEnd =
                    on.plusWeeks(
                        CycleDurations
                            .cycleWeeks(
                                meta.developmentWeeks,
                                input.transitionWeeks,
                                CycleDurations.elbowDeloadWeeks(
                                    meta.developmentWeeks,
                                    if (input.elbowMode) config.elbow.deloadAfterDevelopmentWeeks else 0,
                                ),
                            ).toLong(),
                    )
                val blocked = blocked(meta.goal, input, expectedEnd)
                CycleCandidate(
                    goal = meta.goal,
                    templateVersion = meta.templateVersion,
                    deficit = deficit,
                    allowed = blocked.all { it == ReasonCode.MACROCYCLE_EXTEND },
                    blockedBy = blocked,
                    expectedEnd = expectedEnd,
                    maintenance = maintenance(meta.goal, input.elbowMode),
                    score = deficit + evidenceBonus(meta.goal, input) + targetBonus(meta.goal, input, on),
                )
            }.sortedWith(
                compareBy<CycleCandidate> { ReasonCode.MACROCYCLE_EXTEND in it.blockedBy }
                    .thenByDescending { it.score }
                    .thenByDescending { priorities.getValue(it.goal) }
                    .thenByDescending { it.deficit }
                    .thenBy { it.goal.ordinal },
            )
    val allowed = candidates.filter { it.allowed }
    val recommended = allowed.firstOrNull()
    return CycleRecommendation(
        recommended = recommended,
        bridge = recommended == null,
        bridgeWeeks = if (recommended == null) 2 else null,
        alternatives = allowed.drop(1),
        candidates = candidates,
        reasons =
            if (recommended == null) {
                listOf(ReasonCode.BRIDGE_ENTRY)
            } else {
                listOf(ReasonCode.NEXT_CYCLE_RECOMMENDATION) +
                    recommended.blockedBy.filter { it == ReasonCode.MACROCYCLE_EXTEND }
            },
        maintenance = recommended?.maintenance.orEmpty(),
        stamp = stamp,
    )
}

private fun blocked(
    goal: Goal,
    input: NextCycleInput,
    expectedEnd: LocalDate,
): List<ReasonCode> {
    val reasons = mutableListOf<ReasonCode>()
    val upper = input.schedule.values.count { it == ScheduleSlot.UPPER }
    val legs = input.schedule.values.count { it == ScheduleSlot.NOGE }
    val adjacentUpper =
        ScheduleDay.entries.indices.any { index ->
            input.schedule[ScheduleDay.entries[index]] == ScheduleSlot.UPPER &&
                input.schedule[ScheduleDay.entries[(index + 1) % ScheduleDay.entries.size]] == ScheduleSlot.UPPER
        }
    if (upper < 2 || legs < 1 || (input.elbowMode && adjacentUpper)) reasons += ReasonCode.SCHEDULE_CHANGE
    val pull = listOf(ExerciseCode.ZGIB, ExerciseCode.AUSTRALIJSKI_ZGIB)
    val push = listOf(ExerciseCode.SKLEK, ExerciseCode.INCLINE_SKLEK)
    val equipment = input.equipment.toSet()

    fun equipped(code: ExerciseCode): Boolean = getExercise(code).equipment.all { it in equipment }
    if (pull.none(::equipped)) reasons += ReasonCode.EQUIPMENT_MISSING
    val elbow = if (input.elbowMode) input.elbowPhase ?: dev.trening.engine.model.ElbowPhase.L0 else null
    val dips = if (input.elbowMode) input.dipsPhase ?: dev.trening.engine.model.DipsPhase.P0 else null

    fun safe(code: ExerciseCode): Boolean {
        val exercise = getExercise(code)
        if (!exercise.isAllowedIn(elbow, dips) || !equipped(code)) return false
        if (!input.elbowMode) return true
        return input.tolerated.any {
            it.exercise == code &&
                ((it.repsPerSet ?: 0) > 0 || (it.totalPerSession ?: 0) > 0)
        }
    }
    if (pull.none(::safe) || push.none(::safe)) reasons += ReasonCode.INJURY_TOLERATED_REFERENCE
    if (!input.recoverySafe) reasons += ReasonCode.READINESS_RED
    if (input.targetDate != null && expectedEnd.isAfter(input.targetDate)) reasons += ReasonCode.MACROCYCLE_EXTEND
    if (goal == Goal.IZDRZLJIVOST && upper < 3) reasons += ReasonCode.SCHEDULE_CHANGE
    return reasons.distinct()
}

private fun evidenceBonus(
    goal: Goal,
    input: NextCycleInput,
): Double {
    val evidence = input.evidence[goal] ?: return 0.0
    val positive = evidence.improving && evidence.measurementReliable && evidence.recoveryGood
    val repeat = goal == input.lastGoal && positive
    val stagnation =
        evidence.stagnating && evidence.measurementReliable &&
            evidence.recoveryGood && evidence.adherenceGood
    return (if (positive) 2.0 else 0.0) + (if (repeat) 8.0 else 0.0) -
        (if (stagnation) 2.0 else 0.0)
}

private fun targetBonus(
    goal: Goal,
    input: NextCycleInput,
    on: LocalDate,
): Double {
    val target = input.targetDate ?: return 0.0
    if (input.targetGoal != goal) return 0.0
    return if (ChronoUnit.DAYS.between(on, target) in 0..90) 2.0 else 0.0
}

private fun maintenance(
    goal: Goal,
    elbowMode: Boolean,
): List<MaintenanceFocus> =
    when (goal) {
        Goal.MAX ->
            listOf(
                MaintenanceFocus.SUBMAX_VOLUME,
                MaintenanceFocus.CONTROLLED_DENSITY,
                MaintenanceFocus.ACCESSORY,
            )
        Goal.IZDRZLJIVOST -> listOf(MaintenanceFocus.RESTED_SPECIFIC, MaintenanceFocus.ACCESSORY)
        Goal.IZGLED -> listOf(MaintenanceFocus.SPECIFIC_SETS, MaintenanceFocus.TOLERATED_TIMED_WORK)
    }.let { if (elbowMode) it.filterNot { focus -> focus == MaintenanceFocus.ACCESSORY } else it }
