package dev.trening.app.feature.wizard

import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.entity.SpecializationTargetEntity
import dev.trening.data.db.entity.TrainingProfileEntity
import dev.trening.data.db.entity.WizardDraftEntity
import dev.trening.data.db.mapper.ScheduleJson
import dev.trening.data.db.mapper.toEntity
import dev.trening.data.repo.WizardConfirmation
import dev.trening.engine.Engine
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.Goal
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.periodization.MacrocycleInput
import dev.trening.engine.periodization.MacrocyclePlan
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.templates.TEST_DEFS
import dev.trening.engine.trainingmax.TestResolutionInput
import java.time.Instant
import java.time.LocalDate

internal data class WizardProposal(
    val input: MacrocycleInput,
    val plan: MacrocyclePlan,
    val tests: List<TestCode>,
    val calibrating: Boolean,
    val deferTests: Boolean,
) {
    val canConfirm: Boolean get() = plan.horizonWarning?.fittingCycles != 0 && (tests.isNotEmpty() || deferTests)
}

internal fun WizardPayload.proposal(today: LocalDate): WizardProposal? {
    if (!WizardFlow.canProceed(dev.trening.engine.model.WizardStep.GOALS, this, today)) return null
    if (ScheduleCheck.problems(schedule, state.elbowInjury).isNotEmpty()) return null
    val start = horizon.startDate(today) ?: return null
    val target = TargetDate.parse(goals.targetDateText, today) as? TargetDate.Valid
    val preferred = firstGoal?.takeIf { priorities.getOrDefault(it, 0) > 0 }
    val original =
        MacrocycleInput(
            startDate = start,
            horizonWeeks = horizon.weeks,
            priorities = priorities,
            mostImportant = goals.mostImportant,
            elbowMode = state.elbowInjury,
            schedule = resolvedSchedule,
            targetDate = target?.date,
            firstGoal = preferred,
        )
    val config = RuleConfigs.current
    val baseline = Engine.buildMacrocycle(original, config, today)
    val warning = baseline.horizonWarning
    val input =
        if (extendHorizon && warning != null) {
            original.copy(horizonWeeks = maxOf(original.horizonWeeks, warning.requiredWeeks), targetDate = null)
        } else {
            original
        }
    val plan = if (input == original) baseline else Engine.buildMacrocycle(input, config, today)
    val safety = SafetyConstraints(restrictions = restrictions)
    val forbidden = TEST_DEFS.filterValues { safety.forbids(it.exercise) }.keys.toList()
    val goal = plan.cycles.first().goal
    val resolution =
        Engine.resolveTests(
            TestResolutionInput(
                goal = goal,
                elbowMode = state.elbowInjury,
                elbowPhase = ElbowPhase.L0.takeIf { state.elbowInjury },
                dipsPhase = DipsPhase.P0.takeIf { state.elbowInjury },
                forbiddenTests = forbidden,
            ),
            config,
            today,
        )
    val actionable = resolution.tests.filter { it.status == null }
    val defer = state.medicalRestriction || state.thyroidStatus == ThyroidStatus.UNREGULATED
    return WizardProposal(
        input,
        plan,
        actionable.map { it.testCode },
        actionable.isNotEmpty() && actionable.all { it.protocol == TestProtocol.KALIBRACIJA },
        defer,
    )
}

internal fun WizardPayload.confirmation(
    draft: WizardDraftEntity,
    proposal: WizardProposal,
    now: Instant,
    today: LocalDate,
    timezone: String,
): WizardConfirmation {
    check(proposal.canConfirm)
    val grades = goals.answers
    val priorities = proposal.plan.priorities
    val goal =
        proposal.plan.cycles
            .first()
            .goal
    return WizardConfirmation(
        completionKey = draft.completionKey,
        expectedVersion = draft.version,
        payloadJson = WizardPayloadCodec.encode(this),
        input = proposal.input,
        plan = proposal.plan,
        profile =
            TrainingProfileEntity(
                scheduleJson = ScheduleJson.encode(resolvedSchedule),
                defaultHorizonWeeks = horizon.weeks,
                goalAnswerMax = grades.getValue(Goal.MAX),
                goalAnswerIzdrzljivost = grades.getValue(Goal.IZDRZLJIVOST),
                goalAnswerIzgled = grades.getValue(Goal.IZGLED),
                priorityMaxPct = priorities.getValue(Goal.MAX),
                priorityIzdrzljivostPct = priorities.getValue(Goal.IZDRZLJIVOST),
                priorityIzgledPct = priorities.getValue(Goal.IZGLED),
                priorityTiebreakGoal = goals.mostImportant,
                hashimoto = state.hashimoto,
                thyroidStatus = state.thyroidStatus,
                medicalTrainingRestriction = state.medicalRestriction,
                timezone = timezone,
                createdAt = now,
                updatedAt = now,
            ),
        equipment =
            equipmentItems.map {
                EquipmentItemEntity(
                    kind = it.kind,
                    label = it.label,
                    loadG = it.loadG,
                    quantity = it.quantity,
                    heightCm = it.heightCm,
                    resistanceRank = it.resistanceRank,
                    addedAt = now,
                )
            },
        restrictions = restrictions.map { it.toEntity(activeFrom = today, createdAt = now) },
        tolerated = toleratedVolumes,
        targets =
            specializationTargets.map {
                SpecializationTargetEntity(
                    muscleGroup = it.muscle,
                    priority = it.priority,
                    source = ChangeSource.ENGINE,
                    activatedAt = now,
                )
            },
        requiredTests = proposal.tests,
        batteryKind = if (proposal.calibrating) TestBatteryKind.CALIBRATION else TestBatteryKind.INITIAL,
        explanation = "Potvrđen početni redosled. Prvi cilj je ${dev.trening.app.format.Labels.goal(goal)}.",
        now = now,
        today = today,
    )
}
