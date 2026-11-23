package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.PhaseDecisionEntity
import dev.trening.data.db.entity.SpecializationTargetEntity
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.entity.TrainingProfileEntity
import dev.trening.data.db.entity.UserRestrictionEntity
import dev.trening.data.db.mapper.ruleConfigEntity
import dev.trening.data.db.mapper.toCycleEntity
import dev.trening.data.db.mapper.toEntity
import dev.trening.data.db.mapper.toRevisionEntity
import dev.trening.data.tx.TransitionCommand
import dev.trening.data.tx.TransitionRunner
import dev.trening.data.tx.VersionedState
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.InjuryActivationSource
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.PhaseTrigger
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ToleratedSource
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.model.WizardStep
import dev.trening.engine.periodization.MacrocycleInput
import dev.trening.engine.periodization.MacrocyclePlan
import dev.trening.engine.rules.RuleOverrides
import dev.trening.engine.state.Events
import dev.trening.engine.state.GuardContext
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import kotlinx.serialization.builtins.ListSerializer
import java.time.Instant
import java.time.LocalDate

data class WizardConfirmation(
    val completionKey: String,
    val expectedVersion: Int,
    val payloadJson: String,
    val input: MacrocycleInput,
    val plan: MacrocyclePlan,
    val profile: TrainingProfileEntity,
    val equipment: List<EquipmentItemEntity>,
    val restrictions: List<UserRestrictionEntity>,
    val tolerated: List<ToleratedVolume>,
    val targets: List<SpecializationTargetEntity>,
    val requiredTests: List<TestCode>,
    val batteryKind: TestBatteryKind,
    val explanation: String,
    val now: Instant,
    val today: LocalDate,
)

class WizardCompletionRepository(
    private val db: TreningDatabase,
) {
    private val profile = db.profileDao()
    private val macrocycles = db.macrocycleDao()
    private val cycles = db.cycleDao()
    private val transitions = TransitionRunner(db)

    /** Atomski upis jednog predloga. Dnevnik komande ostaje dostupan i posle brisanja nacrta. */
    suspend fun complete(request: WizardConfirmation): Long =
        db.withTransaction {
            db.auditDao().stateTransitionByKey(request.completionKey)?.let {
                check(it.command == COMPLETE && it.status == CommandStatus.APPLIED)
                return@withTransaction it.entityId
            }
            val draft = checkNotNull(profile.wizardDraft())
            check(
                draft.step == WizardStep.PROPOSAL && draft.completionKey == request.completionKey &&
                    draft.version == request.expectedVersion && draft.payloadJson == request.payloadJson,
            )
            check(macrocycles.activeMacrocycle() == null)
            val configId = profile.ensureRuleConfig(ruleConfigEntity(RuleOverrides.NONE, request.now))
            writeProfile(request)
            val macrocycleId = createPlan(request, configId)
            if (request.input.elbowMode) writeInjury(request, configId)
            val updated =
                draft.copy(
                    step = WizardStep.BACKUP,
                    macrocycleId = macrocycleId,
                    updatedAt = request.now,
                    version = draft.version + 1,
                )
            check(profile.updateWizardDraft(updated) == 1)
            macrocycleId
        }

    /** Završetak rezervne kopije je ponovljiv i može obrisati samo svoj potvrđeni nacrt. */
    suspend fun finishBackup(completionKey: String) {
        db.withTransaction {
            val draft = profile.wizardDraft() ?: return@withTransaction
            check(draft.completionKey == completionKey && draft.step == WizardStep.BACKUP && draft.macrocycleId != null)
            check(profile.deleteWizardDraft() == 1)
        }
    }

    private suspend fun writeProfile(request: WizardConfirmation) {
        val existing = profile.trainingProfile()
        if (existing == null) {
            profile.insertTrainingProfile(request.profile)
        } else {
            check(
                profile.updateTrainingProfile(
                    request.profile.copy(
                        sessionMinutesTarget = existing.sessionMinutesTarget,
                        rehabEnabled = existing.rehabEnabled,
                        rehabText = existing.rehabText,
                        prehabEnabled = existing.prehabEnabled,
                        prehabText = existing.prehabText,
                        createdAt = existing.createdAt,
                        version = existing.version + 1,
                    ),
                ) == 1,
            )
        }
        val existingItems = profile.availableEquipment()
        for (item in request.equipment) {
            if (existingItems.none {
                    it.copy(
                        id = 0,
                        addedAt = item.addedAt,
                    ) == item
                }
            ) {
                profile.insertEquipmentItem(item)
            }
        }
        val existingRestrictions = profile.activeUserRestrictions(request.today)
        for (restriction in request.restrictions) {
            if (existingRestrictions.none { it.kind == restriction.kind && it.targetCode == restriction.targetCode }) {
                profile.insertUserRestriction(restriction)
            }
        }
        val injury = db.injuryDao()
        val currentTargets = injury.activeSpecializationTargets().associateBy { it.muscleGroup }
        for (target in request.targets) {
            val current = currentTargets[target.muscleGroup]
            if (current != null) {
                if (current.priority == target.priority) continue
                check(injury.deactivateSpecializationTarget(current.id, request.now) == 1)
            }
            injury.insertSpecializationTarget(target)
        }
    }

    private suspend fun createPlan(
        request: WizardConfirmation,
        configId: Long,
    ): Long {
        val last = request.plan.cycles.last()
        val start = request.input.startDate
        val macrocycleId =
            macrocycles.insertMacrocycle(
                MacrocycleEntity(
                    horizonWeeks = request.input.horizonWeeks,
                    startDate = start,
                    targetEndDate =
                        minOf(
                            request.input.targetDate ?: LocalDate.MAX,
                            start.plusWeeks(request.input.horizonWeeks.toLong()).minusDays(1),
                        ),
                    plannedEndDate = last.endDate,
                    createdAt = request.now,
                ),
            )
        val revision =
            request.plan.toRevisionEntity(
                macrocycleId = macrocycleId,
                revisionNo = 1,
                reasonCode = ReasonCode.INITIAL_PLAN,
                source = ChangeSource.USER,
                ruleConfigId = configId,
                horizonWeeks = request.input.horizonWeeks,
                explanation = request.explanation,
                inputsJson = EngineJson.encodeToString(MacrocycleInput.serializer(), request.input),
                basedOnVersion = 1,
                proposedAt = request.now,
            )
        val revisionId = macrocycles.insertMacrocycleRevision(revision)
        check(macrocycles.decideRevision(revisionId, 1, DecisionStatus.CONFIRMED, null, request.now) == 1)
        var previousId: Long? = null
        for (planned in request.plan.cycles) {
            val cycle = planned.toCycleEntity(macrocycleId, revisionId, request.now, previousId)
            val cycleId = cycles.insertCycle(cycle)
            if (planned.ordinal == 1) startCycle(request, cycleId)
            previousId = cycleId
        }
        check(macrocycles.setCurrentRevision(macrocycleId, 1, revisionId, last.endDate) == 1)
        val activated =
            transitions.run(
                command =
                    TransitionCommand(
                        request.completionKey,
                        COMPLETE,
                        Machine.MACROCYCLE,
                        macrocycleId,
                        2,
                        Events.Macrocycle.ACTIVATE,
                        ChangeSource.USER,
                        request.now,
                        request.today,
                        request.plan.stamp,
                    ),
                load = {
                    macrocycles
                        .macrocycle(
                            macrocycleId,
                        )?.let { VersionedState(State(it.status.code), it.version) }
                },
                update = { _, version ->
                    macrocycles.updateMacrocycleState(
                        macrocycleId,
                        version,
                        MacrocycleStatus.ACTIVE,
                        1,
                        activatedAt = request.now,
                    )
                },
                guards = { GuardContext(macrocycleRevisionConfirmed = true, firstCycleExists = true) },
            )
        check(activated.status == CommandStatus.APPLIED)
        return macrocycleId
    }

    private suspend fun startCycle(
        request: WizardConfirmation,
        cycleId: Long,
    ) {
        val start = request.input.startDate
        val batteryId =
            db.testDao().insertTestBattery(
                TestBatteryEntity(
                    cycleId = cycleId,
                    kind = request.batteryKind,
                    startDate = start,
                    endDate = start.plusDays(6),
                    requiredCodesJson =
                        EngineJson.encodeToString(
                            ListSerializer(TestCode.serializer()),
                            request.requiredTests,
                        ),
                    createdAt = request.now,
                ),
            )
        check(cycles.setInitialBattery(cycleId, 1, batteryId) == 1)
        check(cycles.saveScheduleSnapshot(cycleId, 2, request.profile.scheduleJson) == 1)
        val calibrating = request.batteryKind == TestBatteryKind.CALIBRATION
        val status = if (calibrating) CycleStatus.CALIBRATING else CycleStatus.TESTING
        val event = if (calibrating) Events.Cycle.START_CALIBRATING else Events.Cycle.START_TESTING
        val started =
            transitions.run(
                command =
                    TransitionCommand(
                        "${request.completionKey}:cycle",
                        "StartWizardCycle",
                        Machine.CYCLE,
                        cycleId,
                        3,
                        event,
                        ChangeSource.USER,
                        request.now,
                        request.today,
                        request.plan.stamp,
                    ),
                load = { cycles.cycle(cycleId)?.let { VersionedState(State(it.status.code), it.version) } },
                update = { _, version ->
                    cycles.updateCycleState(
                        cycleId,
                        version,
                        status,
                        EntityMarkers.activeCycle(status),
                        EntityMarkers.planCycle(status),
                        startDate = start,
                        activatedAt = request.now,
                    )
                },
                guards = { GuardContext(batteryExists = true, otherCycleActive = cycles.activeCycle() != null) },
            )
        check(started.status == CommandStatus.APPLIED)
    }

    private suspend fun writeInjury(
        request: WizardConfirmation,
        configId: Long,
    ) {
        val dao = db.injuryDao()
        check(dao.activeInjury(dev.trening.engine.model.BodyRegion.ELBOW) == null)
        val injuryId =
            dao.insertInjuryState(
                InjuryStateEntity(
                    activationSource = InjuryActivationSource.WIZARD,
                    activatedOn = request.today,
                    activatedAt = request.now,
                    createdAt = request.now,
                    updatedAt = request.now,
                    currentLPhase = ElbowPhase.L0,
                    currentPPhase = DipsPhase.P0,
                ),
            )
        for ((kind, phase) in listOf(PhaseKind.L to ElbowPhase.L0.code, PhaseKind.P to DipsPhase.P0.code)) {
            dao.insertPhaseDecision(
                PhaseDecisionEntity(
                    injuryStateId = injuryId,
                    phaseKind = kind,
                    toPhase = phase,
                    decision = PhaseDecisionKind.POCETNA,
                    trigger = PhaseTrigger.ACTIVATION,
                    status = DecisionStatus.CONFIRMED,
                    effectiveFrom = request.today,
                    engineVersion = request.plan.stamp.engineVersion,
                    ruleConfigId = configId,
                    basedOnVersion = 1,
                    proposedAt = request.now,
                    decidedAt = request.now,
                    decidedBy = ChangeSource.USER,
                ),
            )
        }
        for (dose in request.tolerated) {
            profile.replaceToleratedReference(
                dose.toEntity(ToleratedSource.WIZARD, request.today, request.now, injuryStateId = injuryId),
            )
        }
    }

    private companion object {
        const val COMPLETE = "CompleteWizard"
    }
}
