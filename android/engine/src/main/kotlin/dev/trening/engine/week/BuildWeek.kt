package dev.trening.engine.week

import dev.trening.engine.calendar.formatIsoDate
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.elbow.ElbowModifierEnv
import dev.trening.engine.elbow.byWeek
import dev.trening.engine.elbow.dipsParams
import dev.trening.engine.elbow.elbowParams
import dev.trening.engine.elbow.pullCapFor
import dev.trening.engine.injury.PhaseCaps
import dev.trening.engine.injury.Restriction
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.legacy.LegacyWeekRequest
import dev.trening.engine.legacy.generateLegacyWeek
import dev.trening.engine.legacy.generateTestWeek
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.DayType
import dev.trening.engine.model.Dose
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.Modification
import dev.trening.engine.model.OmittedDay
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.Scope
import dev.trening.engine.model.TestWeekInput
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekDraft
import dev.trening.engine.model.WeekKind
import dev.trening.engine.provenance.EngineStamps
import dev.trening.engine.recovery.RecoveryDisposition
import dev.trening.engine.recovery.RecoveryPhase
import dev.trening.engine.recovery.shapeRecoveryWeek
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.specialization.applySpecialization
import dev.trening.engine.validation.validatePlan
import java.time.LocalDate

/** Jedan mikrociklus kroz v2 pipeline (PRD F15, TECH 4.5 koraci 3-11). */
fun buildWeek(
    input: WeekInput,
    config: RuleConfig,
    on: LocalDate,
): WeekPlan {
    if (input.weekIndex < 1 || input.trainingMaxes.values.any { it < 0 }) {
        throw EngineException("invalid_input", "Indeks nedelje mora biti pozitivan, a TM ne sme biti negativan")
    }

    val baseSafety = combinedSafety(input.safety ?: SafetyConstraints(), input.specialization?.safety)
    val unavailable =
        input.equipment
            ?.toSet()
            ?.let { equipment ->
                ExerciseCode.entries.filterNot { equipment.containsAll(getExercise(it).equipment) }.map { code ->
                    Restriction(RestrictionKind.FORBID_EXERCISE, exercise = code, reason = ReasonCode.EQUIPMENT_CHANGE)
                }
            }.orEmpty()
    val safety = baseSafety.copy(restrictions = (baseSafety.restrictions + unavailable).distinct())
    val datedByDay =
        if (input.datedRestrictions.isEmpty()) {
            emptyMap()
        } else {
            (0L..6L)
                .mapNotNull { offset ->
                    val date = input.weekStart.plusDays(offset)
                    val restrictions = input.datedRestrictions.filter { it.appliesOn(date) }.map { it.restriction }
                    date.takeIf { restrictions.isNotEmpty() }?.let {
                        it to safety.copy(restrictions = (safety.restrictions + restrictions).distinct())
                    }
                }.toMap()
        }
    val calendarIndex = input.calendarWeekIndex ?: input.weekIndex
    if (calendarIndex !in 1..input.weekIndex || (calendarIndex == 1 && input.weekIndex != 1)) {
        throw EngineException("invalid_input", "Neispravan indeks izvornog kalendara")
    }
    val baseline = baselineWeek(input, calendarIndex, config, baseSafety)
    val phases = input.activeRecovery()
    val budgetHistory =
        input.actualWeeks.filter {
            it.actual.weekIndex < input.weekIndex && it.actual.days.isNotEmpty() &&
                it.actual.days.all { day -> day.date < input.weekStart }
        }
    val testing = baseline.draft.weekKind in setOf(WeekKind.TEST, WeekKind.RETEST)
    val trainingMaxes =
        if (testing) {
            emptySet()
        } else {
            input.trainingMaxes.keys
                .sorted()
                .toSet()
        }
    // Pozitivni TM u standardnom ciklusu samo određuje bazu šablona, pa ostaje legacy zaokruživanje.
    val validateTrainingMaxes =
        trainingMaxes.isNotEmpty() && (input.cycle.elbowMode || input.trainingMaxes.values.any { it == 0 })
    val overlays =
        validateTrainingMaxes || input.specialization != null || safety != SafetyConstraints() ||
            datedByDay.isNotEmpty() || phases.isNotEmpty() || budgetHistory.isNotEmpty() || input.previousWeekMissed
    val injured = applySafety(baseline.draft, safety, config, baseline.safetyReference, datedByDay)
    val specialized =
        input.specialization?.takeUnless { testing }?.let { specialization ->
            val result =
                applySpecialization(
                    injured,
                    specialization.copy(
                        safety = safety,
                        elbowMode = input.cycle.elbowMode,
                        equipment = input.equipment ?: specialization.equipment,
                    ),
                    config,
                )
            result.draft.append(result.modifications)
        } ?: injured
    val recovery = shapeRecoveryWeek(specialized, phases, budgetHistory, safety, config, input.taperAllowed && !testing)
    val recovered =
        if (recovery.week == null) {
            pauseWeek(specialized, recovery.disposition, config)
        } else {
            val kind = recovery.phase?.let { phase -> phase.weekKind() } ?: recovery.week.weekKind
            recovery.week.copy(weekKind = kind, days = recovery.week.days.map { it.copy(weekKind = kind) })
        }
    // Korak 8 meri napredak prema stvarno izvedenoj nedelji; baseline bez izvedene nedelje ostaje doza sablona
    // iz training max-a (F3 PK), a bezbednost i dalje cuva zavrsni validator (T078).
    val budgeted =
        if (overlays && !testing && recovery.week != null && (budgetHistory.isNotEmpty() || input.previousWeekMissed)) {
            val previous = budgetHistory.maxByOrNull { it.actual.weekIndex }
            val comparable =
                budgetHistory
                    .filter { it.completed && it.tolerated && it.representative }
                    .maxByOrNull { it.actual.weekIndex }
            val budget =
                limitBudget(
                    recovered,
                    BudgetLimits(
                        toleratedWeek = comparable?.actual,
                        elbowMode = input.cycle.elbowMode,
                        previousTolerated = previous != null && previous == comparable,
                        missedWeek = input.previousWeekMissed,
                    ),
                    config,
                )
            budget.draft
        } else {
            recovered
        }
    val result =
        if (overlays) {
            val validated =
                validatePlan(
                    PlanDraft(budgeted.days, budgeted.modifications),
                    config,
                    baseline.safetyReference,
                ) { day ->
                    combinedSafety(
                        datedByDay[day.date] ?: safety,
                        baseline.elbowEnvironments[formatIsoDate(day.date)]?.validationLimits(),
                    )
                }
            val days =
                validated.draft.days.map { day ->
                    if (day.blocks.isEmpty() && day.dayType != DayType.ODMOR) {
                        day.copy(dayType = DayType.ODMOR, role = TrainingDayRole.REST, title = "Odmor")
                    } else {
                        day
                    }
                }
            budgeted.copy(days = days, modifications = validated.draft.modifications)
        } else {
            baseline.draft
        }
    return WeekPlan(
        weekIndex = result.weekIndex,
        weekKind = result.weekKind,
        templateWeek = result.templateWeek,
        days = result.days,
        omitted = baseline.omitted,
        modifications = result.modifications,
        stamp = EngineStamps.create(WeekInput.serializer(), input, config, on),
        trainingMaxBases = trainingMaxes,
        recoveryDisposition = recovery.disposition.takeIf { recovery.phase != null },
    )
}

private data class BaselineWeek(
    val draft: WeekDraft,
    val omitted: List<OmittedDay> = emptyList(),
    val safetyReference: PlanDraft = PlanDraft(draft.days),
    val elbowEnvironments: Map<String, ElbowModifierEnv> = emptyMap(),
)

private fun baselineWeek(
    input: WeekInput,
    calendarIndex: Int,
    config: RuleConfig,
    safety: SafetyConstraints,
): BaselineWeek {
    val cycle = input.cycle
    val index = input.weekIndex
    val start = formatIsoDate(input.weekStart)
    if (index == 1) {
        if (start !=
            cycle.startDate
        ) {
            throw EngineException("invalid_input", "Test nedelja mora poceti na pocetku ciklusa")
        }
        val test =
            generateTestWeek(TestWeekInput(cycle.goal, cycle.elbowMode, start, cycle.schedule, cycle.startPhases))
        return BaselineWeek(WeekDraft(index, WeekKind.TEST, days = test.days.map { it.toDraft(index, it.testRole()) }))
    }

    var slots: SlotMapResult? = null
    val caps = safety.phaseCaps
    // Legacy numbering starts at zero; keep it for the alternating slots.
    val captureReference =
        cycle.elbowMode &&
            listOfNotNull(caps.pullVolumeFactor, caps.pushVolumeFactor, caps.restFactor).any { it != 1.0 }
    val request =
        LegacyWeekRequest(
            index = calendarIndex - 1,
            start = start,
            trainingMaxes = input.trainingMaxes,
            phaseHistory = input.phaseHistory,
            captureReference = captureReference,
            elbowDeload = input.elbowDeload,
            allowMissingDipsMax = safety.forbids(ExerciseCode.PROPADANJE),
        )
    val output =
        generateLegacyWeek(cycle, request) { template, options ->
            val mapped =
                mapSlots(
                    template,
                    cycle.schedule,
                    calendarIndex - 1,
                    config,
                    SlotMapOptions(options.weekStart, options.elbowSlot3EmomOnly, input.weekStart),
                )
            slots = mapped
            mapped.week
        }
    val roles = slots?.days.orEmpty().associate { it.date to it.role }
    val days = output.days.map { day -> day.toDraft(index, roles[LocalDate.parse(day.date)] ?: day.testRole()) }
    val slotChanges = slots?.modifications.orEmpty().map { it.copy(target = it.target.copy(weekIndex = index)) }
    val draft = WeekDraft(index, output.week.weekKind, output.week.templateWeek, days, slotChanges)
    // Compare relative caps with the same template before legacy factors, so reductions never multiply.
    val reference =
        days.map { day ->
            day.copy(blocks = output.referenceBlocks[formatIsoDate(day.date)] ?: day.blocks)
        }
    return BaselineWeek(
        draft.append(elbowSubstitutions(days, config)),
        output.week.omitted,
        PlanDraft(reference),
        output.elbowEnvironments,
    )
}

private fun GeneratedDay.testRole(): TrainingDayRole =
    if (dayType == DayType.ODMOR) TrainingDayRole.REST else TrainingDayRole.TEST

private fun GeneratedDay.toDraft(
    index: Int,
    role: TrainingDayRole,
): DraftDay =
    DraftDay(
        LocalDate.parse(date),
        index,
        weekKind,
        dayType,
        role,
        templateWeek,
        templateDay,
        elbowPhase,
        dipsPhase,
        blocks,
        title,
        notes,
    )

private fun elbowSubstitutions(
    days: List<DraftDay>,
    config: RuleConfig,
): List<Modification> =
    days.flatMap { day ->
        day.blocks.flatMap { block ->
            block.items.mapNotNull { item ->
                val previous = item.substitutedFrom ?: return@mapNotNull null
                Modification(
                    seq = 0,
                    stage = PipelineStage.INJURY,
                    reason = ReasonCode.INJURY_SUBSTITUTION,
                    source = RuleRef(config.id, "injury.elbowSubstitution"),
                    target =
                        ItemRef(
                            day.date,
                            day.weekIndex,
                            block.position,
                            item.position,
                            exercise = item.exerciseCode,
                        ),
                    before = Dose(exercise = previous),
                    after =
                        Dose(
                            reps = item.reps,
                            repsScheme = item.repsScheme,
                            durationSec = item.durationSec,
                            exercise = item.exerciseCode,
                        ),
                    scope = Scope.SESSION,
                    requiresConfirmation = false,
                    action = AdjustmentAction.SUBSTITUTE,
                )
            }
        }
    }

private fun applySafety(
    draft: WeekDraft,
    safety: SafetyConstraints,
    config: RuleConfig,
    reference: PlanDraft,
    datedByDay: Map<LocalDate, SafetyConstraints>,
): WeekDraft {
    if (safety == SafetyConstraints() && datedByDay.isEmpty()) return draft
    val checked = validatePlan(PlanDraft(draft.days), config, reference) { day -> datedByDay[day.date] ?: safety }
    return draft.copy(days = checked.draft.days).append(
        checked.modifications.map { change ->
            val reason =
                when (change.reason) {
                    ReasonCode.VALIDATOR_FORBIDDEN_IN_HIDDEN_BLOCK ->
                        if (safety.hardStop) ReasonCode.SAFETY_STOP else ReasonCode.INJURY_FORBIDDEN_FAMILY
                    ReasonCode.VALIDATOR_CAP_EXCEEDED -> ReasonCode.INJURY_PHASE_CAP
                    else -> change.reason
                }
            change.copy(
                stage = PipelineStage.INJURY,
                reason = reason,
                source = RuleRef(config.id, "injury.weekConstraints"),
            )
        },
    )
}

private fun RecoveryPhase.weekKind(): WeekKind =
    when (type) {
        RecoveryPhaseType.PLANNED_DELOAD -> WeekKind.DELOAD
        RecoveryPhaseType.REACTIVE_DELOAD -> WeekKind.REAKTIVNI_DELOAD
        RecoveryPhaseType.INJURY_DELOAD -> if (elbowDeload) WeekKind.LAKAT_DELOAD else WeekKind.DELOAD
        RecoveryPhaseType.TAPER -> WeekKind.TAPER
        RecoveryPhaseType.BRIDGE -> WeekKind.BRIDGE
        RecoveryPhaseType.PAUSE -> WeekKind.PAUZA
    }

private fun ElbowModifierEnv.validationLimits(): SafetyConstraints =
    SafetyConstraints(
        elbowPhase = elbow,
        dipsPhase = dips,
        phaseCaps =
            PhaseCaps(
                pullPct = pullCapFor(elbow, elbowWeek),
                pushPct = elbowParams(elbow).pushCap,
                dipsPct = dipsParams(dips).cap?.let { byWeek(it, dipsWeek) },
                maxPullDays = elbowParams(elbow).maxPullDays,
                minEmomIntervalSec = 60.takeIf { elbow <= ElbowPhase.L2 },
            ),
    )

internal fun combinedSafety(
    first: SafetyConstraints,
    second: SafetyConstraints?,
): SafetyConstraints {
    if (second == null || first == second) return first
    val a = first.phaseCaps
    val b = second.phaseCaps
    return SafetyConstraints(
        elbowPhase = lower(first.elbowPhase, second.elbowPhase),
        dipsPhase = lower(first.dipsPhase, second.dipsPhase),
        restrictions = (first.restrictions + second.restrictions).distinct(),
        hardStop = first.hardStop || second.hardStop,
        actions = (first.effectiveActions() + second.effectiveActions()).distinct(),
        tolerated =
            (first.tolerated + second.tolerated).groupBy { it.exercise }.values.map { entries ->
                entries.first().copy(
                    repsPerSet = entries.mapNotNull { it.repsPerSet }.minOrNull(),
                    totalPerSession = entries.mapNotNull { it.totalPerSession }.minOrNull(),
                )
            },
        phaseCaps =
            PhaseCaps(
                pullPct = lower(a.pullPct, b.pullPct),
                pushPct = lower(a.pushPct, b.pushPct),
                dipsPct = lower(a.dipsPct, b.dipsPct),
                pullVolumeFactor = lower(a.pullVolumeFactor, b.pullVolumeFactor),
                pushVolumeFactor = lower(a.pushVolumeFactor, b.pushVolumeFactor),
                maxPullDays = lower(a.maxPullDays, b.maxPullDays),
                restFactor = listOfNotNull(a.restFactor, b.restFactor).maxOrNull(),
                minEmomIntervalSec = listOfNotNull(a.minEmomIntervalSec, b.minEmomIntervalSec).maxOrNull(),
            ),
        forbiddenBlockKinds = (first.forbiddenBlockKinds + second.forbiddenBlockKinds).distinct(),
    )
}

private fun SafetyConstraints.effectiveActions(): List<SafetyAction> =
    if (hardStop && actions.isEmpty()) listOf(SafetyAction.STOP_SESSION) else actions

private fun <T : Comparable<T>> lower(
    a: T?,
    b: T?,
): T? = listOfNotNull(a, b).minOrNull()

private fun WeekInput.activeRecovery(): List<RecoveryPhase> {
    val lastDay = weekStart.plusDays(6)
    val explicit = recoveryPhases.filter { it.start <= lastDay && it.end >= weekStart }
    return explicit + listOfNotNull(recovery?.let { RecoveryPhase("week-$weekIndex", it, weekStart, lastDay) })
}

private fun pauseWeek(
    draft: WeekDraft,
    disposition: RecoveryDisposition,
    config: RuleConfig,
): WeekDraft =
    draft
        .copy(
            weekKind = WeekKind.PAUZA,
            days =
                draft.days.map {
                    it.copy(
                        weekKind = WeekKind.PAUZA,
                        dayType = DayType.ODMOR,
                        role = TrainingDayRole.REST,
                        blocks = emptyList(),
                        title = "Odmor",
                    )
                },
        ).append(
            listOf(
                Modification(
                    seq = 0,
                    stage = PipelineStage.RECOVERY,
                    reason = ReasonCode.PAUSE_ENTRY,
                    source = RuleRef(config.id, "recovery.unavailableDose"),
                    target = ItemRef(weekIndex = draft.weekIndex),
                    scope = Scope.WEEK,
                    requiresConfirmation = false,
                    action = AdjustmentAction.SKIP_SESSION,
                    args = mapOf("disposition" to disposition.name),
                ),
            ),
        )

private fun WeekDraft.append(additions: List<Modification>): WeekDraft =
    copy(
        modifications =
            modifications + additions.mapIndexed { index, change -> change.copy(seq = modifications.size + index + 1) },
    )
