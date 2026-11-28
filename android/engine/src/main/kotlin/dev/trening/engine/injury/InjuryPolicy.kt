package dev.trening.engine.injury

import dev.trening.engine.calendar.formatIsoDate
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.elbow.PainLogEntry
import dev.trening.engine.elbow.PainRule
import dev.trening.engine.elbow.PhaseCandidate
import dev.trening.engine.elbow.PhaseProposal
import dev.trening.engine.elbow.ProposeOptions
import dev.trening.engine.elbow.TrainingPain
import dev.trening.engine.elbow.WorstTraining
import dev.trening.engine.elbow.phaseCandidate
import dev.trening.engine.elbow.trainingPains
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RomStatus
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.Scope
import dev.trening.engine.provenance.EngineStamps
import dev.trening.engine.rules.RuleConfig
import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal fun evaluateInjuryPolicy(
    input: InjuryInput,
    config: RuleConfig,
    on: LocalDate,
): InjuryOutcome {
    for (log in input.painLogs) {
        if (log.score !in 0..PainRule.SCORE_MAX) {
            throw EngineException("invalid_input", "Skor bola mora biti 0–10, dobijeno ${log.score}")
        }
    }
    val actions =
        (
            input.symptoms
                .distinct()
                .flatMap { fixedStopActions(it) + config.hardStopActions(it) } +
                if (input.functionLoss == FunctionLoss.SIGNIFICANT) {
                    listOf(SafetyAction.STOP_AFFECTED, SafetyAction.SEEK_ASSESSMENT)
                } else {
                    emptyList()
                }
        ).distinct()
    val activeElbow = input.region == BodyRegion.ELBOW && input.status != InjuryStatus.RESOLVED
    val initial = if (activeElbow) effectivePhases(input, on) else null
    var elbow = initial?.first
    var dips = initial?.second
    val reasons = linkedSetOf<ReasonCode>()
    if (activeElbow && input.status == null) reasons += ReasonCode.INJURY_ACTIVATED
    if (actions.isNotEmpty()) reasons += ReasonCode.SAFETY_STOP
    val proposals = mutableListOf<PhaseProposal>()
    val missing = mutableListOf<MissingEvidence>()

    if (elbow != null && dips != null) {
        for (kind in listOf(PhaseKind.L, PhaseKind.P)) {
            val currentCode = if (kind == PhaseKind.L) checkNotNull(elbow).code else checkNotNull(dips).code
            val anchor = phaseAnchor(input, kind, currentCode, on)
            val painLogs = painLogsFor(input, kind)
            val candidate =
                acuteProposal(painLogs, kind, currentCode, anchor, on)?.let { PhaseCandidate(it, emptyList()) }
                    ?: phaseCandidate(
                        kind,
                        painLogs,
                        emptyList(),
                        formatIsoDate(on),
                        ProposeOptions(formatIsoDate(anchor), ElbowPhases(checkNotNull(elbow), checkNotNull(dips))),
                    ) ?: continue
            val proposed = candidate.proposal
            when (proposed.decision) {
                PhaseDecisionKind.NAZAD -> {
                    proposals += proposed
                    if (kind == PhaseKind.L) elbow = ElbowPhase.entries.first { it.code == proposed.to }
                    if (kind == PhaseKind.P) dips = DipsPhase.entries.first { it.code == proposed.to }
                    reasons += ReasonCode.PHASE_IMMEDIATE_REGRESSION
                    reasons += ReasonCode.INJURY_TIGHTENED
                }
                PhaseDecisionKind.PONOVI -> {
                    proposals += proposed
                    reasons += ReasonCode.PHASE_REPEAT
                }
                PhaseDecisionKind.NAPRED -> {
                    val evidence = progressEvidence(kind, candidate.trainings, input.phaseChecks)
                    missing += evidence.missing
                    if (evidence.canAdvance && input.functionLoss != FunctionLoss.SIGNIFICANT &&
                        input.rom != RomStatus.LIMITED && actions.isEmpty()
                    ) {
                        proposals += proposed
                        reasons += ReasonCode.PHASE_FORWARD
                    } else {
                        reasons += ReasonCode.PHASE_REPEAT
                    }
                }
                PhaseDecisionKind.POCETNA, PhaseDecisionKind.RUCNO -> Unit
            }
        }
    }

    val assessment =
        actions.isNotEmpty() || input.status == InjuryStatus.ASSESSMENT_REQUIRED ||
            input.functionLoss == FunctionLoss.SIGNIFICANT || input.rom == RomStatus.LIMITED || missing.isNotEmpty()
    val constraints = injuryConstraints(input, elbow, dips, actions, on)
    val sessionStop = SafetyAction.STOP_SESSION in actions || SafetyAction.URGENT_CARE in actions
    val modifications =
        if (actions.isEmpty()) {
            emptyList()
        } else {
            listOf(
                Modification(
                    seq = 1,
                    stage = PipelineStage.INJURY,
                    reason = ReasonCode.SAFETY_STOP,
                    source = RuleRef(config.id, "hardStop"),
                    target = ItemRef(date = on),
                    scope = Scope.SESSION,
                    requiresConfirmation = false,
                    action = if (sessionStop) AdjustmentAction.SKIP_SESSION else AdjustmentAction.STOP_REMAINING,
                    changeSource = ChangeSource.SAFETY,
                    args = mapOf("region" to input.region.code),
                ),
            )
        }
    return InjuryOutcome(
        constraints = constraints,
        proposals = proposals,
        assessmentRequired = assessment,
        reasons = reasons.toList(),
        modifications = modifications,
        stamp = EngineStamps.create(InjuryInput.serializer(), input, config, on),
        missingEvidence =
            missing.distinct().sortedWith(
                compareBy({ it.kind.code }, { it.planDayId }, { it.field.ordinal }),
            ),
    )
}

/** Svi kodovi simptoma zaustavljaju rad, i kad efektivna konfiguracija ne navede akciju. */
private fun fixedStopActions(symptom: SafetySymptom): List<SafetyAction> =
    when (symptom) {
        SafetySymptom.CHEST_PAIN, SafetySymptom.FAINTING, SafetySymptom.SEVERE_DYSPNEA, SafetySymptom.PALPITATIONS ->
            listOf(SafetyAction.STOP_SESSION, SafetyAction.URGENT_CARE)
        SafetySymptom.ACUTE_ILLNESS -> listOf(SafetyAction.STOP_SESSION)
        else -> listOf(SafetyAction.STOP_AFFECTED, SafetyAction.SEEK_ASSESSMENT)
    }

private fun effectivePhases(
    input: InjuryInput,
    on: LocalDate,
): Pair<ElbowPhase, DipsPhase> {
    val priorL =
        input.phaseHistory
            .filterIsInstance<PhaseHistoryEntry.Elbow>()
            .filter { !LocalDateIso.parse(it.effectiveFrom).isAfter(on) }
            .sortedWith(compareByDescending<PhaseHistoryEntry.Elbow> { it.effectiveFrom }.thenBy { it.phase.ordinal })
            .firstOrNull()
            ?.phase
    val priorP =
        input.phaseHistory
            .filterIsInstance<PhaseHistoryEntry.Dips>()
            .filter { !LocalDateIso.parse(it.effectiveFrom).isAfter(on) }
            .sortedWith(compareByDescending<PhaseHistoryEntry.Dips> { it.effectiveFrom }.thenBy { it.phase.ordinal })
            .firstOrNull()
            ?.phase
    val safe = input.functionLoss == FunctionLoss.NONE && input.rom == RomStatus.FULL && input.symptoms.isEmpty()

    fun fresh(kind: PhaseKind): Boolean =
        safe &&
            trainingPains(input.painLogs, kind).any { pain ->
                val age = ChronoUnit.DAYS.between(LocalDateIso.parse(pain.date), on)
                age in 1..2 && stablePain(pain)
            }
    return Pair(
        input.elbowPhase ?: priorL?.takeIf { fresh(PhaseKind.L) } ?: ElbowPhase.L0,
        input.dipsPhase ?: priorP?.takeIf { fresh(PhaseKind.P) } ?: DipsPhase.P0,
    )
}

/** Unosi bez treninga koji su za tu vrstu već vratili fazu: novi unos istog treninga ne vraća je opet (D227). */
internal fun painLogsFor(
    input: InjuryInput,
    kind: PhaseKind,
): List<PainLogEntry> {
    val spent =
        input.spentTrainings
            .filter { it.kind == kind }
            .map { it.planDayId }
            .toSet()
    return input.painLogs.filter { it.planDayId !in spent }
}

internal fun phaseAnchor(
    input: InjuryInput,
    kind: PhaseKind,
    phaseCode: String,
    on: LocalDate,
): LocalDate {
    val latestAny =
        input.phaseHistory
            .filter { entry ->
                (kind == PhaseKind.L && entry is PhaseHistoryEntry.Elbow) ||
                    (kind == PhaseKind.P && entry is PhaseHistoryEntry.Dips)
            }.filter { !LocalDateIso.parse(it.effectiveFrom).isAfter(on) }
            // Kod istog datuma važi kasnija odluka (D228), kao u `Projection.lastAnchor`.
            .sortedBy { it.effectiveFrom }
            .lastOrNull()
    val latestCode =
        when (latestAny) {
            is PhaseHistoryEntry.Elbow -> latestAny.phase.code
            is PhaseHistoryEntry.Dips -> latestAny.phase.code
            null -> null
        }
    if (latestCode != null && latestCode != phaseCode) return on
    val matching =
        input.phaseHistory
            .filter { entry ->
                when (entry) {
                    is PhaseHistoryEntry.Elbow -> kind == PhaseKind.L && entry.phase.code == phaseCode
                    is PhaseHistoryEntry.Dips -> kind == PhaseKind.P && entry.phase.code == phaseCode
                }
            }.map { LocalDateIso.parse(it.effectiveFrom) }
            .filter { !it.isAfter(on) }
            .maxOrNull()
    return matching ?: input.cycleStart?.takeUnless { it.isAfter(on) } ?: on
}

/** v2 `pre_treninga` i `posle` ne ulaze u legacy pravilo; jak bol ipak poostrava odmah. */
private fun acuteProposal(
    painLogs: List<PainLogEntry>,
    kind: PhaseKind,
    current: String,
    anchor: LocalDate,
    on: LocalDate,
): PhaseProposal? {
    val acute =
        painLogs
            .filter { log ->
                val date = LocalDateIso.parse(log.date)
                val family = log.exerciseCode?.let { getExercise(it).family }
                val dipRelated = family == ExerciseFamily.PROPADANJE || family == ExerciseFamily.P_PREVEZBA
                val relevant = log.exerciseCode == null || (kind == PhaseKind.P) == dipRelated
                relevant && !date.isBefore(anchor) && !date.isAfter(on) && log.score > PainRule.REPEAT_MAX &&
                    log.moment in listOf(PainMoment.PRE_TRENINGA, PainMoment.POSLE)
            }.sortedWith(
                compareByDescending<PainLogEntry> { it.score }
                    .thenByDescending { it.date }
                    .thenBy { it.id },
            ).firstOrNull() ?: return null
    val phases = if (kind == PhaseKind.L) ElbowPhase.entries.map { it.code } else DipsPhase.entries.map { it.code }
    val target = phases[(phases.indexOf(current) - 1).coerceAtLeast(0)]
    return PhaseProposal(
        kind = kind,
        from = current,
        to = target,
        decision = PhaseDecisionKind.NAZAD,
        evidence = listOf(acute.id),
        worst = WorstTraining(acute.planDayId, acute.date, acute.score, null),
        windowStart = formatIsoDate(anchor),
        trainings = 1,
    )
}

private fun stablePain(pain: TrainingPain): Boolean =
    pain.during != null && pain.nextDay != null && pain.during <= PainRule.OK_MAX && pain.nextDay <= pain.during

private data class ProgressEvidence(
    val missing: List<MissingEvidence>,
    val canAdvance: Boolean,
)

private fun progressEvidence(
    kind: PhaseKind,
    trainings: List<TrainingPain>,
    checks: List<PhaseCheck>,
): ProgressEvidence {
    val missing = mutableListOf<MissingEvidence>()
    var eligible = trainings.isNotEmpty()
    for (pain in trainings) {
        fun add(field: MissingEvidenceField) {
            missing += MissingEvidence(kind, pain.planDayId, field)
        }
        if (pain.during == null) add(MissingEvidenceField.DURING_LOG)
        if (pain.nextDay == null) add(MissingEvidenceField.MORNING_LOG)
        if (!stablePain(pain)) eligible = false
        val matchingChecks = checks.filter { it.kind == kind && it.planDayId == pain.planDayId }
        if (matchingChecks.isEmpty()) {
            add(MissingEvidenceField.PHASE_CHECK)
            eligible = false
        } else {
            for (check in matchingChecks) {
                if (check.plannedDoseCompleted == null) add(MissingEvidenceField.PLANNED_DOSE)
                if (check.goodTechnique == null) add(MissingEvidenceField.TECHNIQUE)
                if (check.functionLoss == null) add(MissingEvidenceField.FUNCTION)
                if (check.rom == null) add(MissingEvidenceField.ROM)
                if (check.adverseTrend == null) add(MissingEvidenceField.TREND)
                if (check.plannedDoseCompleted != true || check.goodTechnique != true ||
                    check.functionLoss != FunctionLoss.NONE || check.rom != RomStatus.FULL ||
                    check.adverseTrend != false
                ) {
                    eligible = false
                }
            }
        }
    }
    return ProgressEvidence(missing, eligible && missing.isEmpty())
}
