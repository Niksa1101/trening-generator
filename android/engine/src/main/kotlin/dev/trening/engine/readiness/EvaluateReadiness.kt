package dev.trening.engine.readiness

import dev.trening.engine.catalog.Tissue
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.injury.InjuryInput
import dev.trening.engine.injury.Restriction
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.injury.injuryConstraints
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.provenance.EngineStamps
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.validation.validatePlan
import java.time.LocalDate

/** Dnevna izmena je ograničena na ovu sesiju, a trend daje samo predlog. */
fun evaluateReadiness(
    input: ReadinessInput,
    config: RuleConfig,
    on: LocalDate,
): ReadinessOutcome {
    val checkIn = input.checkIn?.takeIf { it.date == on }?.verify()
    val history =
        input.recentCheckIns
            .filter { it.date < on }
            .sortedByDescending { it.date }
            .distinctBy { it.date }
    val comparable = comparableSessions(input.comparison, input.recentSessions, on, config.trend.windowSessions)
    val latestSession = comparable.firstOrNull()
    val drop = latestSession?.confirmedPerformanceDrop(config) == true
    val mildDrop = latestSession?.performanceRatio?.let { it in 0.0..<1.0 } == true
    val fatigueTrend = consecutiveFatigue(history + listOfNotNull(checkIn), on, config.readiness)
    val window = relevantSessions(input.recentSessions, on, config.trend.windowSessions)
    val poorTolerance =
        window.size == config.trend.windowSessions &&
            window.count { !it.toleratedWell } >= config.trend.badSessionsInWindow

    val safety = input.safety ?: phaseSafety(input, on)
    val activeRegions =
        (
            input.activeInjuryRegions +
                listOfNotNull(BodyRegion.ELBOW.takeIf { safety.elbowPhase != null || safety.dipsPhase != null })
        ).distinct()
    val uncheckedRegions = activeRegions.filter { region -> checkIn?.pain?.none { it.region == region } != false }
    val painful = currentlyPainfulRegions(checkIn)
    val worsening = worseningPainRegions(checkIn, history)
    val severe =
        checkIn?.isRed() == true || safety.hardStop || safety.actions.any { it != SafetyAction.SEEK_ASSESSMENT }
    val signalCount =
        if (checkIn == null) {
            0
        } else {
            checkIn.systemicYellowSignals(config.readiness) +
                listOf(mildDrop, elevatedRestingHeartRate(checkIn, history, config.readiness)).count { it }
        }
    val reduce = signalCount >= config.readiness.yellowMultiSignals || drop
    val status =
        when {
            severe -> ReadinessStatus.RED
            checkIn == null || uncheckedRegions.isNotEmpty() -> ReadinessStatus.MISSING
            reduce || signalCount > 0 || painful.isNotEmpty() -> ReadinessStatus.YELLOW
            else -> ReadinessStatus.GREEN
        }
    val readinessReason =
        when (status) {
            ReadinessStatus.RED -> ReasonCode.READINESS_RED
            ReadinessStatus.MISSING -> ReasonCode.MISSING_CHECK_IN
            ReadinessStatus.YELLOW ->
                when {
                    reduce -> ReasonCode.READINESS_YELLOW_MULTI
                    signalCount > 0 -> ReasonCode.READINESS_YELLOW_SINGLE
                    else -> ReasonCode.LOCAL_PAIN
                }
            ReadinessStatus.GREEN -> null
        }
    val holdRegions = (worsening + uncheckedRegions).distinct()
    val constraints = constrainReadiness(safety, holdRegions, severe, on)
    val draft =
        input.plannedDay?.let { day ->
            if (status == ReadinessStatus.YELLOW && reduce) reduceDay(day, config) else PlanDraft(listOf(day))
        }
    val validated =
        draft?.let { plan ->
            // Izostavljanje jedne vežbe iz rotacije bi povećalo broj intervala ostalih vežbi.
            val unsafeHiit =
                plan.days.any { day ->
                    day.blocks.any { block ->
                        block.kind == BlockKind.HIIT && block.items.any { constraints.forbids(it.exerciseCode) }
                    }
                }
            val effective =
                if (unsafeHiit) {
                    constraints.copy(
                        forbiddenBlockKinds = (constraints.forbiddenBlockKinds + BlockKind.HIIT).distinct(),
                    )
                } else {
                    constraints
                }
            val combine =
                config.isCombinable(ReasonCode.READINESS_YELLOW_MULTI, ReasonCode.INJURY_PHASE_CAP)
            val capReference = if (combine) plan else PlanDraft(listOfNotNull(input.plannedDay))
            validatePlan(plan, effective, config, capReference)
        }
    val reasons =
        buildList {
            readinessReason?.let(::add)
            if (painful.isNotEmpty()) add(ReasonCode.LOCAL_PAIN)
            if (checkIn?.newSymptoms.orEmpty().isNotEmpty() || safety.hardStop) add(ReasonCode.SAFETY_STOP)
            if (poorTolerance || fatigueTrend) add(ReasonCode.REACTIVE_DELOAD)
            if (drop) add(ReasonCode.TM_TREND_DOWN)
            validated?.verdicts?.forEach { add(it.reason) }
        }.distinct()
    return ReadinessOutcome(
        status = status,
        adjustedDay = validated?.draft?.days?.singleOrNull(),
        proposeReactiveDeload = poorTolerance || fatigueTrend,
        reasons = reasons,
        modifications = validated?.draft?.modifications.orEmpty(),
        stamp = EngineStamps.create(ReadinessInput.serializer(), input, config, on),
        proposeTrainingMaxRevision = drop,
        requiresSafetyCheck = uncheckedRegions.isNotEmpty(),
    )
}

private fun phaseSafety(
    input: ReadinessInput,
    on: LocalDate,
): SafetyConstraints {
    val elbow = input.plannedDay?.elbowPhase
    val dips = input.plannedDay?.dipsPhase
    if (elbow == null && dips == null) return SafetyConstraints()
    return injuryConstraints(InjuryInput(BodyRegion.ELBOW), elbow, dips, emptyList(), on)
}

private fun constrainReadiness(
    safety: SafetyConstraints,
    regions: List<BodyRegion>,
    severe: Boolean,
    on: LocalDate,
): SafetyConstraints {
    if (severe) {
        return safety.copy(hardStop = true, actions = (safety.actions + SafetyAction.STOP_SESSION).distinct())
    }
    if (regions.isEmpty()) return safety
    val restrictions = regions.flatMap { affectedRestrictions(it, on) }
    return safety.copy(
        restrictions = (safety.restrictions + restrictions).distinct(),
        forbiddenBlockKinds = (safety.forbiddenBlockKinds + BlockKind.TEST).distinct(),
    )
}

/** Zadržava i pravila tkiva za ugnježdene stavke (ABS/HIIT, accessory i active rest). */
private fun affectedRestrictions(
    region: BodyRegion,
    on: LocalDate,
): List<Restriction> {
    val injuries =
        injuryConstraints(InjuryInput(region), null, null, listOf(SafetyAction.STOP_AFFECTED), on)
    val tissues =
        when (region) {
            BodyRegion.ELBOW -> setOf(Tissue.ELBOW_OUTER, Tissue.ELBOW_INNER, Tissue.ELBOW_POSTERIOR)
            BodyRegion.SHOULDER -> setOf(Tissue.SHOULDER)
            BodyRegion.WRIST -> setOf(Tissue.WRIST_GRIP)
            BodyRegion.KNEE -> setOf(Tissue.KNEE)
            BodyRegion.LOWER_BACK -> setOf(Tissue.LOWER_BACK)
            BodyRegion.OTHER -> emptySet()
        }
    val noHang = region in setOf(BodyRegion.ELBOW, BodyRegion.SHOULDER, BodyRegion.WRIST)
    val tissueRestrictions =
        ExerciseCode.entries
            .filter { code -> getExercise(code).tissues.any { it.tissue in tissues } }
            .map { Restriction(RestrictionKind.FORBID_EXERCISE, exercise = it, reason = ReasonCode.LOCAL_PAIN) }
    val hangRestriction =
        Restriction(RestrictionKind.FORBID_HANG, reason = ReasonCode.LOCAL_PAIN).takeIf { noHang }
    return (
        injuries.restrictions.map { it.copy(reason = ReasonCode.LOCAL_PAIN) } +
            tissueRestrictions + listOfNotNull(hangRestriction)
    ).distinct()
}
