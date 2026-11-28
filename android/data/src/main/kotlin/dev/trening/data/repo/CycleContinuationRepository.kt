package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.RecoveryPhaseEntity
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.mapper.ScheduleJson
import dev.trening.data.db.mapper.decodePlannedCycles
import dev.trening.data.db.mapper.ruleConfigEntity
import dev.trening.data.db.mapper.toPlannedCyclesJson
import dev.trening.data.db.mapper.toProfile
import dev.trening.data.tx.AuditedChange
import dev.trening.data.tx.StaleStateException
import dev.trening.data.tx.TransitionCommand
import dev.trening.data.tx.TransitionRunner
import dev.trening.data.tx.VersionedState
import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.canonical.Canonical
import dev.trening.engine.legacy.cycleCalendar
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EngineStorageJson
import dev.trening.engine.model.Goal
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.periodization.NextCycleInput
import dev.trening.engine.recovery.RecoveryLimits
import dev.trening.engine.recovery.defaultRecoveryLimits
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.state.Event
import dev.trening.engine.state.Events
import dev.trening.engine.state.GuardContext
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import dev.trening.engine.templates.TemplateMetas
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

sealed interface BridgeContinuation {
    data object Continued : BridgeContinuation

    data object Unavailable : BridgeContinuation

    data class Blocked(
        val reason: ReasonCode,
        val missing: List<TestCode> = emptyList(),
    ) : BridgeContinuation
}

class CycleContinuationRepository(
    private val db: TreningDatabase,
) {
    private val cycles = db.cycleDao()
    private val macros = db.macrocycleDao()
    private val tests = db.testDao()
    private val profiles = db.profileDao()
    private val runner = TransitionRunner(db)

    @Suppress("LongMethod")
    suspend fun continueAfterRetest(
        evaluation: CycleEvaluation,
        goal: Goal?,
        now: Instant,
        today: LocalDate,
        generate: suspend (Long) -> BaselineResult,
    ): Boolean =
        attempt {
            val shown = evaluation.cycle
            val key = "continue:cycle:${shown.id}:v${shown.version}"
            if (applied(key)) return@attempt true
            val current = CycleEvaluationReader(db).read(shown.id, today) ?: return@attempt false
            val cycle = current.cycle
            val macrocycle = current.macrocycle
            val battery = cycle.retestBatteryId?.let { tests.battery(it) } ?: return@attempt false
            val next = current.plannedNext
            if (cycle.version != shown.version || cycle.status != CycleStatus.RETESTING ||
                macrocycle.version != evaluation.macrocycle.version || macrocycle.status != MacrocycleStatus.ACTIVE ||
                db.cycleDao().activeCycle()?.id != cycle.id || battery.cycleId != cycle.id ||
                battery.status != TestBatteryStatus.LOCKED || battery.kind !in RETEST_KINDS ||
                next?.id != evaluation.plannedNext?.id || next?.version != evaluation.plannedNext?.version
            ) {
                return@attempt false
            }
            val recommendation = current.recommendation
            val candidate = goal ?: recommendation?.recommended?.goal
            if (candidate != null && recommendation?.candidates?.any { it.goal == candidate && it.allowed } != true) {
                return@attempt false
            }
            val saved = cycles.saveEvaluation(cycle.id, cycle.version, current.evaluationJson(), now)
            if (saved != 1) throw Rejected()
            val closing = cycles.cycle(cycle.id) ?: throw Rejected()
            changeCycle(closing, Events.Cycle.COMPLETE, CycleStatus.COMPLETED, now, today, key = key) { version ->
                cycles.updateCycleState(
                    closing.id,
                    version,
                    CycleStatus.COMPLETED,
                    null,
                    EntityMarkers.ONE,
                    endDate = maxOf(today, closing.startDate ?: today),
                    completedAt = now,
                )
            }
            if (next == null) {
                beginMacrocycleReview(macrocycle.id, now, today)
            } else {
                val firstTraining = maxOf(today, battery.endDate).plusDays(1)
                val selected =
                    if (candidate != null && candidate != next.goal) {
                        reviseGoal(current, next, candidate, battery, firstTraining, now, today)
                    } else {
                        next
                    }
                activateWithLockedBattery(
                    selected,
                    battery,
                    firstTraining,
                    now,
                    today,
                    bridge = recommendation?.bridge == true,
                    generate = generate,
                )
            }
            true
        }

    /** Poziva se unutar transakcije koja je prethodno zatvorila aktivni ciklus. */
    @Suppress("LongParameterList")
    internal suspend fun activateWithLockedBattery(
        cycle: CycleEntity,
        battery: TestBatteryEntity,
        start: LocalDate,
        now: Instant,
        today: LocalDate,
        bridge: Boolean = false,
        generate: suspend (Long) -> BaselineResult,
    ) {
        if (battery.status != TestBatteryStatus.LOCKED) throw Rejected()
        val activated = activateForTesting(cycle, battery.id, start, now, today)
        val profile = profiles.trainingProfile()
        val restricted =
            profile?.medicalTrainingRestriction == true || profile?.thyroidStatus == ThyroidStatus.UNREGULATED ||
                db.injuryDao().unresolvedSafetyEventCount() > 0
        val baseline = if (bridge || restricted) null else generate(activated.id)
        when (baseline) {
            is BaselineResult.Written -> beginTraining(activated.id, baseline.planVersionId, now, today)
            null, is BaselineResult.NotReady -> beginBridge(activated, start, now, today)
            else -> throw Rejected()
        }
    }

    internal suspend fun activateForTesting(
        cycle: CycleEntity,
        batteryId: Long,
        start: LocalDate,
        now: Instant,
        today: LocalDate,
    ): CycleEntity {
        if (cycle.status != CycleStatus.PROPOSED || cycles.setInitialBattery(cycle.id, cycle.version, batteryId) != 1) {
            throw Rejected()
        }
        val profile = profiles.trainingProfile()?.toProfile() ?: throw Rejected()
        if (cycles.saveScheduleSnapshot(cycle.id, cycle.version + 1, ScheduleJson.encode(profile.schedule)) != 1) {
            throw Rejected()
        }
        val prepared = cycles.cycle(cycle.id) ?: throw Rejected()
        changeCycle(
            prepared,
            Events.Cycle.START_TESTING,
            CycleStatus.TESTING,
            now,
            today,
            guards = { GuardContext(otherCycleActive = cycles.activeCycle() != null, batteryExists = true) },
        ) { version ->
            cycles.updateCycleState(
                cycle.id,
                version,
                CycleStatus.TESTING,
                EntityMarkers.ONE,
                EntityMarkers.ONE,
                startDate = start,
                activatedAt = now,
            )
        }
        return cycles.cycle(cycle.id) ?: throw Rejected()
    }

    suspend fun confirmBridge(
        cycleId: Long,
        today: LocalDate,
        now: Instant,
        generate: suspend (Long) -> BaselineResult,
    ): BridgeContinuation =
        try {
            db.withTransaction {
                val key = "bridge:resume_training:cycle:$cycleId"
                if (applied(key)) return@withTransaction BridgeContinuation.Continued
                val cycle =
                    cycles.activeCycle()?.takeIf { it.id == cycleId }
                        ?: return@withTransaction BridgeContinuation.Unavailable
                val phase =
                    dueContinuationBridge(db, cycle, today)
                        ?: return@withTransaction BridgeContinuation.Unavailable
                val reason = bridgeBlock(today)
                if (reason != null) return@withTransaction BridgeContinuation.Blocked(reason)

                when (val baseline = generate(cycleId)) {
                    is BaselineResult.NotReady -> BridgeContinuation.Blocked(baseline.reason, baseline.missing)
                    is BaselineResult.Written -> {
                        val closed =
                            phase.copy(
                                status = RecoveryStatus.COMPLETED,
                                actualEndDate = phase.plannedEndDate,
                                version = phase.version + 1,
                            )
                        if (db.injuryDao().updateRecoveryPhase(closed) != 1) throw Rejected()
                        beginTraining(cycleId, baseline.planVersionId, now, today, bridgeKey = key)
                        BridgeContinuation.Continued
                    }
                    else -> throw Rejected()
                }
            }
        } catch (_: Rejected) {
            BridgeContinuation.Unavailable
        } catch (_: StaleStateException) {
            BridgeContinuation.Unavailable
        }

    private suspend fun bridgeBlock(today: LocalDate): ReasonCode? {
        val profile = profiles.trainingProfile()
        if (profile?.medicalTrainingRestriction == true || profile?.thyroidStatus == ThyroidStatus.UNREGULATED ||
            db.injuryDao().unresolvedSafetyEventCount() > 0 ||
            db.todayDao().activeInjuries().any { it.status == InjuryStatus.ASSESSMENT_REQUIRED }
        ) {
            return ReasonCode.SAFETY_STOP
        }
        val log = db.sessionDao().readinessOn(today)
        return when (log?.status) {
            ReadinessStatus.GREEN -> null
            ReadinessStatus.YELLOW -> ReasonCode.GUARD_CRITERIA_UNMET
            ReadinessStatus.RED -> ReasonCode.READINESS_RED
            ReadinessStatus.MISSING, null -> ReasonCode.MISSING_CHECK_IN
        }
    }

    private suspend fun beginTraining(
        cycleId: Long,
        planId: Long,
        now: Instant,
        today: LocalDate,
        bridgeKey: String? = null,
    ) {
        val cycle = cycles.cycle(cycleId) ?: throw Rejected()
        changeCycle(
            cycle,
            if (bridgeKey == null) Events.Cycle.BEGIN_TRAINING else Events.Cycle.RESUME_TRAINING,
            CycleStatus.TRAINING,
            now,
            today,
            key = bridgeKey,
            guards = {
                val baseline = db.planDao().baseline(cycleId)
                GuardContext(
                    criteriaMet = bridgeKey != null,
                    batteryLocked =
                        cycle.initialBatteryId?.let { tests.battery(it)?.status } == TestBatteryStatus.LOCKED,
                    baselineConfirmed =
                        baseline?.id == planId && baseline.status == DecisionStatus.CONFIRMED &&
                            cycle.currentPlanVersionId == planId,
                )
            },
        ) { version ->
            cycles.updateCycleState(cycleId, version, CycleStatus.TRAINING, EntityMarkers.ONE, EntityMarkers.ONE)
        }
    }

    private suspend fun beginBridge(
        cycle: CycleEntity,
        start: LocalDate,
        now: Instant,
        today: LocalDate,
    ) {
        val type = RecoveryPhaseType.BRIDGE
        val overrides = profiles.trainingProfile()?.toProfile()?.ruleOverrides ?: throw Rejected()
        val configId = profiles.ensureRuleConfig(ruleConfigEntity(overrides, now))
        val limits = defaultRecoveryLimits(type, overrides.applyTo(RuleConfigs.current))
        changeCycle(cycle, Events.Cycle.ENTER_BRIDGE, CycleStatus.BRIDGE, now, today) { version ->
            val changed =
                cycles.updateCycleState(
                    cycle.id,
                    version,
                    CycleStatus.BRIDGE,
                    EntityMarkers.ONE,
                    EntityMarkers.ONE,
                )
            if (changed == 1) {
                db.injuryDao().insertRecoveryPhase(
                    RecoveryPhaseEntity(
                        cycleId = cycle.id,
                        type = type,
                        status = RecoveryStatus.ACTIVE,
                        plannedStartDate = start,
                        plannedEndDate = start.plusWeeks(2).minusDays(1),
                        actualStartDate = start,
                        constraintsJson = EngineStorageJson.encodeToString(RecoveryLimits.serializer(), limits),
                        engineVersion = ENGINE_VERSION,
                        ruleConfigId = configId,
                        basedOnVersion = version,
                        proposedAt = now,
                        decidedAt = now,
                        decidedBy = ChangeSource.USER,
                    ),
                )
            }
            changed
        }
    }

    internal suspend fun beginMacrocycleReview(
        id: Long,
        now: Instant,
        today: LocalDate,
    ) {
        val macrocycle = macros.macrocycle(id) ?: throw Rejected()
        if (macrocycle.status == MacrocycleStatus.REVIEW) return
        changeMacrocycle(macrocycle, Events.Macrocycle.BEGIN_REVIEW, MacrocycleStatus.REVIEW, now, today)
    }

    suspend fun completeMacrocycle(
        macrocycleId: Long,
        expectedVersion: Int,
        now: Instant,
        today: LocalDate,
    ): Boolean =
        attempt {
            val key = "complete:macrocycle:$macrocycleId:v$expectedVersion"
            if (applied(key)) return@attempt true
            val macrocycle = macros.macrocycle(macrocycleId) ?: return@attempt false
            if (macrocycle.version != expectedVersion ||
                macrocycle.status != MacrocycleStatus.REVIEW
            ) {
                return@attempt false
            }
            changeMacrocycle(macrocycle, Events.Macrocycle.COMPLETE, MacrocycleStatus.COMPLETED, now, today)
            true
        }

    private suspend fun changeMacrocycle(
        macrocycle: MacrocycleEntity,
        event: Event,
        target: MacrocycleStatus,
        now: Instant,
        today: LocalDate,
    ) {
        val pending = cycles.plannedCyclesOf(macrocycle.id)
        if (pending.isEmpty() || pending.any { it.status !in CLOSED }) throw Rejected()
        val completed = target == MacrocycleStatus.COMPLETED
        val transition =
            runner.run(
                command =
                    TransitionCommand(
                        "${event.code}:macrocycle:${macrocycle.id}:v${macrocycle.version}",
                        "Macrocycle.${event.code}",
                        Machine.MACROCYCLE,
                        macrocycle.id,
                        macrocycle.version,
                        event,
                        ChangeSource.USER,
                        now,
                        today,
                    ),
                load = { macros.macrocycle(macrocycle.id)?.let { VersionedState(State(it.status.code), it.version) } },
                update = { _, version ->
                    macros.updateMacrocycleState(
                        macrocycle.id,
                        version,
                        target,
                        EntityMarkers.activeMacrocycle(target),
                        actualEndDate = today.takeIf { completed },
                        completedAt = now.takeIf { completed },
                    )
                },
            )
        if (transition.status != CommandStatus.APPLIED) throw Rejected()
    }

    @Suppress("LongParameterList")
    private suspend fun changeCycle(
        cycle: CycleEntity,
        event: Event,
        target: CycleStatus,
        now: Instant,
        today: LocalDate,
        key: String? = null,
        guards: suspend () -> GuardContext = { GuardContext() },
        update: suspend (Int) -> Int,
    ) {
        val transition =
            runner.run(
                command =
                    TransitionCommand(
                        key ?: "${event.code}:cycle:${cycle.id}:v${cycle.version}",
                        "Cycle.${event.code}",
                        Machine.CYCLE,
                        cycle.id,
                        cycle.version,
                        event,
                        ChangeSource.USER,
                        now,
                        today,
                    ),
                load = { cycles.cycle(cycle.id)?.let { VersionedState(State(it.status.code), it.version) } },
                update = { _, version -> update(version) },
                guards = guards,
            )
        if (transition.status != CommandStatus.APPLIED || transition.toState != target.code) throw Rejected()
    }

    @Suppress("LongParameterList")
    private suspend fun reviseGoal(
        evaluation: CycleEvaluation,
        next: CycleEntity,
        goal: Goal,
        battery: TestBatteryEntity,
        trainingStart: LocalDate,
        now: Instant,
        today: LocalDate,
    ): CycleEntity {
        val macrocycle = evaluation.macrocycle
        val current = macros.currentRevision(macrocycle.id) ?: throw Rejected()
        val future = cycles.plannedCyclesOf(macrocycle.id).filter { it.sequenceNo >= next.sequenceNo }
        if (future.any { it.status != CycleStatus.PROPOSED }) throw Rejected()
        val meta = TemplateMetas.forGoal(goal)
        val anchor = maxOf(battery.startDate, trainingStart.minusWeeks(1))
        val input = evaluation.recommendationInput ?: throw Rejected()
        val elbow = input.elbowMode
        val calendar = cycleCalendar(goal, anchor.toString(), elbow, meta.templateId)
        val end = LocalDate.parse(calendar.last().endDate)
        val shift = ChronoUnit.DAYS.between(next.plannedEndDate, end)
        val planned = decodePlannedCycles(current.plannedCyclesJson)
        if (planned.none { it.ordinal == next.sequenceNo }) throw Rejected()
        val revised =
            planned.map { item ->
                when {
                    item.ordinal == next.sequenceNo ->
                        item.copy(
                            goal = goal,
                            templateVersion = meta.templateVersion,
                            developmentWeeks = meta.developmentWeeks,
                            startDate = anchor,
                            endDate = end,
                            provisional = false,
                        )
                    item.ordinal > next.sequenceNo ->
                        item.copy(startDate = item.startDate.plusDays(shift), endDate = item.endDate.plusDays(shift))
                    else -> item
                }
            }
        val inputs =
            buildJsonObject {
                put("recommendation_input", EngineJson.encodeToJsonElement(NextCycleInput.serializer(), input))
                put("goal", goal.code)
                put("first_training", trainingStart.toString())
            }
        val draft =
            current.copy(
                reasonCode = ReasonCode.NEXT_CYCLE_RECOMMENDATION,
                source = ChangeSource.USER,
                plannedEndDate = revised.last().endDate,
                plannedCyclesJson = revised.toPlannedCyclesJson(),
                explanation = "Posle evaluacije odabran je naredni ciklus i pomereni su okvirni datumi.",
                engineVersion = ENGINE_VERSION,
                inputsJson = inputs.toString(),
                inputsHash = Canonical.inputsHash(inputs),
                basedOnVersion = macrocycle.version,
            )
        MacrocycleRevisionRepository(
            db,
        ).confirm(draft, "choose:cycle:${next.id}:v${next.version}", today, now) { revisionId ->
            future.map { row ->
                val item = revised.singleOrNull { it.ordinal == row.sequenceNo } ?: throw Rejected()
                val template = if (row.id == next.id) meta.templateId else row.templateId
                val changed =
                    cycles.reviseProvisionalCycle(
                        row.id,
                        row.version,
                        revisionId,
                        item.goal,
                        template,
                        item.templateVersion,
                        item.developmentWeeks,
                        item.startDate,
                        item.endDate,
                    )
                if (changed != 1) throw Rejected()
                AuditedChange(AuditEntity.CYCLE, row.id, "cycle_provisional_revised")
            }
        } ?: throw Rejected()
        return cycles.cycle(next.id) ?: throw Rejected()
    }

    private suspend fun applied(key: String): Boolean =
        db.auditDao().stateTransitionByKey(key)?.status == CommandStatus.APPLIED

    private suspend fun attempt(block: suspend () -> Boolean): Boolean =
        try {
            db.withTransaction { block() }
        } catch (_: Rejected) {
            false
        } catch (_: StaleStateException) {
            false
        }

    internal class Rejected : RuntimeException()

    private companion object {
        val CLOSED = setOf(CycleStatus.COMPLETED, CycleStatus.ABORTED)
        val RETEST_KINDS = setOf(TestBatteryKind.RETEST, TestBatteryKind.PARTIAL_RETEST)
    }
}

internal suspend fun dueContinuationBridge(
    db: TreningDatabase,
    cycle: CycleEntity,
    on: LocalDate,
): RecoveryPhaseEntity? {
    if (cycle.status != CycleStatus.BRIDGE || cycle.currentPlanVersionId != null) return null
    return db.injuryDao().effectiveRecoveryPhases(cycle.id).singleOrNull {
        it.type == RecoveryPhaseType.BRIDGE && it.status == RecoveryStatus.ACTIVE && on > it.plannedEndDate
    }
}
