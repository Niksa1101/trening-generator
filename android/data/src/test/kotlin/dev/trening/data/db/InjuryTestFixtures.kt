package dev.trening.data.db

import dev.trening.data.db.entity.AccessoryProgressEntity
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.entity.PainLogEntity
import dev.trening.data.db.entity.PhaseDecisionEntity
import dev.trening.data.db.entity.PlanVersionEntity
import dev.trening.data.db.entity.RecoveryPhaseEntity
import dev.trening.data.db.entity.RuleConfigEntity
import dev.trening.data.db.entity.SafetyEventEntity
import dev.trening.data.db.entity.SpecializationTargetEntity
import dev.trening.engine.model.AccessoryState
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.InjuryActivationSource
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.PhaseTrigger
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.Side
import dev.trening.engine.model.SpecPriority
import kotlinx.coroutines.runBlocking
import java.time.Instant
import java.time.LocalDate

/**
 * Roditeljski redovi i uzorci za testove oblasti povrede (T033). Svi roditelji izvan oblasti se prave na jednom
 * mestu ([insertParents]), pa promena tuđeg entiteta menja samo ovaj fajl.
 */
object InjuryTestFixtures {
    val NOW: Instant = TestDatabases.FIXED_INSTANT
    val TODAY: LocalDate = LocalDate.parse("2026-11-16")
    const val ENGINE_VERSION = "2.0.0"

    /** Id-jevi redova koje oblast povrede referiše (FK-ovi ka rule_config, cycle, plan_version). */
    data class Parents(
        val ruleConfig: Long,
        val cycle: Long,
        val planVersion: Long,
    )

    /** rule_config -> makrociklus -> revizija -> ciklus -> plan_version. */
    fun insertParents(db: TreningDatabase): Parents =
        runBlocking {
            val ruleConfig = db.profileDao().insertRuleConfig(RuleConfigEntity(configHash = "hash-1", createdAt = NOW))
            val macrocycle = db.macrocycleDao().insertMacrocycle(MacrocycleEntity(createdAt = NOW))
            val revision =
                db.macrocycleDao().insertMacrocycleRevision(
                    MacrocycleRevisionEntity(macrocycleId = macrocycle, revisionNo = 1, ruleConfigId = ruleConfig),
                )
            val cycle =
                db.cycleDao().insertCycle(
                    CycleEntity(
                        macrocycleId = macrocycle,
                        macrocycleRevisionId = revision,
                        sequenceNo = 1,
                        createdAt = NOW,
                    ),
                )
            val planVersion =
                db.planDao().insertPlanVersion(
                    PlanVersionEntity(cycleId = cycle, revisionNo = 1, ruleConfigId = ruleConfig),
                )
            Parents(ruleConfig, cycle, planVersion)
        }

    fun injuryState(
        region: BodyRegion = BodyRegion.ELBOW,
        status: InjuryStatus = InjuryStatus.ACTIVE,
        previous: Long? = null,
    ): InjuryStateEntity =
        InjuryStateEntity(
            region = region,
            status = status,
            activationSource = InjuryActivationSource.REPORT_PROBLEM,
            previousInjuryStateId = previous,
            activatedOn = TODAY,
            activatedAt = NOW,
            resolvedOn = TODAY.takeIf { status == InjuryStatus.RESOLVED },
            resolvedAt = NOW.takeIf { status == InjuryStatus.RESOLVED },
            createdAt = NOW,
            updatedAt = NOW,
        )

    @Suppress("LongParameterList")
    fun phaseDecision(
        injuryStateId: Long,
        ruleConfigId: Long,
        kind: PhaseKind = PhaseKind.L,
        from: String? = "L0",
        to: String = "L1",
        decision: PhaseDecisionKind = PhaseDecisionKind.NAPRED,
        trigger: PhaseTrigger = PhaseTrigger.PAIN_RULE,
        status: DecisionStatus = DecisionStatus.PROPOSED,
        decidedAt: Instant? = null,
        decidedBy: ChangeSource? = null,
        effectiveFrom: LocalDate? = null,
    ): PhaseDecisionEntity =
        PhaseDecisionEntity(
            injuryStateId = injuryStateId,
            phaseKind = kind,
            fromPhase = from,
            toPhase = to,
            decision = decision,
            trigger = trigger,
            status = status,
            effectiveFrom = effectiveFrom,
            engineVersion = ENGINE_VERSION,
            ruleConfigId = ruleConfigId,
            basedOnVersion = 1,
            proposedAt = NOW,
            decidedAt = decidedAt,
            decidedBy = decidedBy,
        )

    fun painLog(
        date: LocalDate = TODAY,
        moment: PainMoment = PainMoment.TOKOM,
        region: BodyRegion = BodyRegion.ELBOW,
        side: Side = Side.DESNI,
        location: PainLocation = PainLocation.SPOLJA,
        score: Int = 3,
        injuryStateId: Long? = null,
    ): PainLogEntity =
        PainLogEntity(
            referenceDate = date,
            moment = moment,
            region = region,
            side = side,
            location = location,
            score = score,
            injuryStateId = injuryStateId,
            loggedAt = NOW,
            updatedAt = NOW,
        )

    fun safetyEvent(
        symptomsJson: String = "[\"sharp_pain\"]",
        action: SafetyAction = SafetyAction.STOP_AFFECTED,
        injuryStateId: Long? = null,
        resolvedAt: Instant? = null,
        occurredAt: Instant = NOW,
    ): SafetyEventEntity =
        SafetyEventEntity(
            occurredAt = occurredAt,
            localDate = TODAY,
            symptomsJson = symptomsJson,
            action = action,
            adviceCode = "advice_stop_affected",
            injuryStateId = injuryStateId,
            resolvedAt = resolvedAt,
        )

    @Suppress("LongParameterList")
    fun recoveryPhase(
        cycleId: Long,
        ruleConfigId: Long,
        start: String,
        end: String,
        type: RecoveryPhaseType = RecoveryPhaseType.PLANNED_DELOAD,
        status: RecoveryStatus = RecoveryStatus.SCHEDULED,
        mergedIntoId: Long? = null,
    ): RecoveryPhaseEntity =
        RecoveryPhaseEntity(
            cycleId = cycleId,
            type = type,
            status = status,
            plannedStartDate = LocalDate.parse(start),
            plannedEndDate = LocalDate.parse(end),
            mergedIntoId = mergedIntoId,
            engineVersion = ENGINE_VERSION,
            ruleConfigId = ruleConfigId,
            basedOnVersion = 1,
            proposedAt = NOW,
        )

    fun specializationTarget(
        group: MuscleGroup = MuscleGroup.CHEST_UPPER,
        priority: SpecPriority = SpecPriority.HIGH,
    ): SpecializationTargetEntity =
        SpecializationTargetEntity(
            muscleGroup = group,
            priority = priority,
            source = ChangeSource.ENGINE,
            activatedAt = NOW,
        )

    @Suppress("LongParameterList")
    fun accessory(
        ruleConfigId: Long,
        exercise: String = "decline_sklek",
        variant: String = "std",
        status: DecisionStatus = DecisionStatus.PROPOSED,
        sets: Int = 3,
        effectiveFrom: LocalDate = TODAY,
        loadG: Int? = null,
        previousRevisionId: Long? = null,
    ): AccessoryProgressEntity =
        AccessoryProgressEntity(
            exerciseCode = exercise,
            variantCode = variant,
            status = status,
            state = AccessoryState.PROGRESSING,
            loadG = loadG,
            sets = sets,
            repMin = 8,
            repMax = 12,
            targetRirMin = 1,
            targetRirMax = 3,
            exposuresPerWeek = 2,
            reasonCode = ReasonCode.INITIAL_PLAN,
            source = ChangeSource.ENGINE,
            previousRevisionId = previousRevisionId,
            effectiveFrom = effectiveFrom,
            engineVersion = ENGINE_VERSION,
            ruleConfigId = ruleConfigId,
            proposedAt = NOW,
        )
}
