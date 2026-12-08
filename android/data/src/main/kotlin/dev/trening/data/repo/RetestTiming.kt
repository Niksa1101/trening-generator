package dev.trening.data.repo

import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.entity.RecoveryPhaseEntity
import dev.trening.data.db.mapper.AuditDetails
import dev.trening.data.db.mapper.decodePlannedCycles
import dev.trening.data.db.mapper.toGeneratedDay
import dev.trening.data.db.mapper.toPlannedCyclesJson
import dev.trening.data.revision.ProposeResult
import dev.trening.data.revision.RevisionDecision
import dev.trening.data.revision.RevisionDraft
import dev.trening.data.revision.RevisionInputs
import dev.trening.data.tx.AuditedChange
import dev.trening.data.tx.TransitionCommand
import dev.trening.data.tx.TransitionRunner
import dev.trening.data.tx.VersionedState
import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.canonical.Canonical
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.injury.relativeToStoredPhases
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.EngineStorageJson
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.GeneratedWeek
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.RetestReadiness
import dev.trening.engine.model.WeekKind
import dev.trening.engine.readiness.reduceDayByUser
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.safety.forStoredPhases
import dev.trening.engine.state.Event
import dev.trening.engine.state.Events
import dev.trening.engine.state.GuardContext
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import dev.trening.engine.validation.validatePlan
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

internal class RetestTiming(
    private val db: TreningDatabase,
) {
    private val cycles = db.cycleDao()
    private val plans = db.planDao()
    private val macros = db.macrocycleDao()
    private val revisions = PlanRevisionRepository(db)
    private val runner = TransitionRunner(db)

    suspend fun effectiveDate(
        cycleId: Long,
        date: LocalDate,
    ): LocalDate = revisions.effectiveForRetest(cycleId, date)

    /** Bridge ima samo dodatno smanjene ravne serije iz poslednje podnete sesije rasterećenja. */
    suspend fun bridgeDay(
        toleratedOn: LocalDate,
        safety: SafetyConstraints,
        config: RuleConfig,
    ): GeneratedDay? {
        val session = db.sessionDao().sessionOn(toleratedOn) ?: return null
        val tree = db.sessionDao().snapshotOfSession(session.id) ?: return null
        val kind = plans.currentPlanWeek(session.cycleId, tree.day.weekIndex)?.weekKind
        if (kind != WeekKind.DELOAD && kind != WeekKind.TAPER && kind != WeekKind.LAKAT_DELOAD) return null
        val draft = tree.toDraftDay(WeekKind.BRIDGE)
        val recorded = db.sessionDao().setLogsOfSession(session.id).groupBy { it.planItemId }
        val proven =
            tree.blocks
                .mapNotNull { entry ->
                    val item = entry.items.singleOrNull() ?: return@mapNotNull null
                    val reps = item.reps ?: return@mapNotNull null
                    val sets = entry.block.sets ?: return@mapNotNull null
                    if (entry.block.kind != BlockKind.RAVNE ||
                        item.role != ItemRole.MAIN ||
                        item.loadG != null ||
                        item.cancelledFromSet != null
                    ) {
                        return@mapNotNull null
                    }
                    val captured = recorded[item.id].orEmpty()
                    val completed =
                        captured
                            .filter { log ->
                                log.done && log.techniqueOk != false &&
                                    (log.actualReps ?: log.targetReps ?: 0) >= reps &&
                                    (log.bandLabel == null || log.bandLabel == item.bandLabel) &&
                                    (log.supportHeightCm == null || log.supportHeightCm == item.supportHeightCm)
                            }.map { it.setIndex }
                            .toSet()
                    entry.block.position.takeIf { (0 until sets).all { it in completed } }
                }.toSet()
        val simple =
            draft.copy(
                blocks = draft.blocks.filter { it.position in proven }.take(1),
            )
        val reduced = reduceDayByUser(simple, config).adjustedDay
        val limits =
            safety
                .forStoredPhases(draft.elbowPhase, draft.dipsPhase, emptyList(), toleratedOn)
                .relativeToStoredPhases(draft.elbowPhase, draft.dipsPhase)
        val checked = validatePlan(PlanDraft(listOf(reduced)), limits, config).draft.days.single()
        if (checked.blocks.none { it.items.isNotEmpty() }) return null
        return tree.toGeneratedDay(WeekKind.BRIDGE).copy(
            title = "Lagani trening",
            elbowPhase = limits.elbowPhase,
            dipsPhase = limits.dipsPhase,
            blocks = checked.blocks,
        )
    }

    suspend fun shift(
        cycle: CycleEntity,
        oldWeek: PlanWeekEntity,
        proposal: RetestPreparation.Proposal,
        now: Instant,
    ): Boolean {
        val from = effectiveDate(cycle.id, proposal.date)
        val version = cycle.currentPlanVersionId?.let { plans.planVersion(it) } ?: return false
        val delta = ChronoUnit.DAYS.between(oldWeek.startDate, proposal.retestStart)
        if (delta <= 0 || plans.openProposal(cycle.id) != null) return false
        val reason =
            if (proposal.outcome.decision ==
                RetestReadiness.BRIDGE
            ) {
                ReasonCode.BRIDGE_ENTRY
            } else {
                ReasonCode.RETEST_DEFERRED
            }
        val snapshot =
            buildJsonObject {
                put("from", oldWeek.startDate.toString())
                put("to", proposal.retestStart.toString())
                put("readiness", proposal.outcome.decision.code)
                put("readinessInputsHash", proposal.outcome.stamp.inputsHash)
            }
        val hash = Canonical.inputsHash(snapshot)
        val shifted = shiftedPlan(cycle, oldWeek, proposal, from, hash) ?: return false
        val reasonSummary =
            if (reason == ReasonCode.BRIDGE_ENTRY) {
                "Prelazni rad koristi manju dozu iz poslednje podnete sesije rasterećenja."
            } else {
                "Pomeramo retest i naredne cikluse da ostane dovoljno vremena za oporavak."
            }
        val proposed =
            revisions.propose(
                RevisionDraft(
                    cycleId = cycle.id,
                    plan = shifted,
                    basedOnVersion = cycle.version,
                    reason = reason,
                    source = ChangeSource.USER,
                    inputs = RevisionInputs(snapshot.toString(), hash, version.templateVersion, version.ruleConfigId),
                    explanation = reasonSummary,
                    trainingMaxes =
                        plans.trainingMaxRefs(
                            version.id,
                            plans.currentPlanDayTreesFrom(cycle.id, from),
                            from,
                        ),
                ),
                now,
                proposal.date,
            )
        if (proposed !is ProposeResult.Proposed) return false
        val stored = plans.planVersion(proposed.planVersionId) ?: return false
        if (revisions.confirm(stored.id, stored.version, now, proposal.date) !is RevisionDecision.Applied) return false
        if (!shiftMacrocycle(
                cycle,
                proposal,
                delta,
                reason,
                reasonSummary,
                snapshot.toString(),
                hash,
                now,
            )
        ) {
            return false
        }
        closeBridge(cycle.id, proposal.outcome.decision, proposal.date, now)
        if (proposal.outcome.decision == RetestReadiness.BRIDGE) {
            val updated = cycles.cycle(cycle.id) ?: return false
            openBridge(updated, from, proposal, stored.id, version.ruleConfigId, now)
        }
        return true
    }

    private suspend fun shiftedPlan(
        cycle: CycleEntity,
        oldWeek: PlanWeekEntity,
        proposal: RetestPreparation.Proposal,
        from: LocalDate,
        hash: String,
    ): GeneratedPlan? {
        val newStart = proposal.retestStart
        val bridge = proposal.bridgeDay
        val recoveryKind = if (bridge == null) WeekKind.DELOAD else WeekKind.BRIDGE
        val recoveryEnd = newStart.minusDays(1)
        val insertsRecovery = from <= recoveryEnd
        val recoveryIndex = oldWeek.weekIndex + 1
        val retestIndex = if (insertsRecovery) recoveryIndex + 1 else recoveryIndex
        val bridgeDate =
            bridge
                ?.let { from.with(TemporalAdjusters.nextOrSame(LocalDate.parse(it.date).dayOfWeek)) }
                ?.takeUnless { it > recoveryEnd }
        val recovering =
            generateSequence(from) { it.plusDays(1) }
                .takeWhile { it <= recoveryEnd }
                .map { date ->
                    if (bridge != null && date == bridgeDate) {
                        bridge.copy(
                            date = date.toString(),
                            weekIndex = recoveryIndex,
                            templateWeek = null,
                            templateDay = null,
                        )
                    } else {
                        GeneratedDay(
                            date.toString(),
                            recoveryIndex,
                            recoveryKind,
                            dayType = DayType.ODMOR,
                            title = "Oporavak pred retest",
                            blocks = emptyList(),
                        )
                    }
                }.toList()
        val offset = ChronoUnit.DAYS.between(oldWeek.startDate, newStart)
        val planned =
            plans
                .currentPlanDayTreesFrom(cycle.id, oldWeek.startDate)
                .filter { it.day.weekIndex == oldWeek.weekIndex }
                .map {
                    it.toGeneratedDay(WeekKind.RETEST).copy(
                        date =
                            it.day.date
                                .plusDays(offset)
                                .toString(),
                        weekIndex = retestIndex,
                    )
                }
        if (planned.isEmpty()) return null
        val newEnd = newStart.plusDays(6).toString()
        val weeks =
            listOfNotNull(
                GeneratedWeek(
                    recoveryIndex,
                    recoveryKind,
                    startDate = from.toString(),
                    endDate = recoveryEnd.toString(),
                    omitted = emptyList(),
                ).takeIf { insertsRecovery },
                GeneratedWeek(
                    retestIndex,
                    WeekKind.RETEST,
                    startDate = newStart.toString(),
                    endDate = newEnd,
                    omitted = emptyList(),
                ),
            )
        return GeneratedPlan(ENGINE_VERSION, hash, recovering + planned, newEnd, cycle.developmentWeeks, weeks)
    }

    @Suppress("LongParameterList")
    private suspend fun shiftMacrocycle(
        cycle: CycleEntity,
        proposal: RetestPreparation.Proposal,
        delta: Long,
        reason: ReasonCode,
        summary: String,
        inputs: String,
        hash: String,
        now: Instant,
    ): Boolean {
        val macrocycle = macros.macrocycle(cycle.macrocycleId) ?: return false
        val current = macros.currentRevision(macrocycle.id) ?: return false
        val tail =
            cycles.plannedCyclesOf(macrocycle.id).filter {
                it.sequenceNo > cycle.sequenceNo &&
                    it.status == CycleStatus.PROPOSED
            }
        val byOrdinal = tail.associateBy { it.sequenceNo }
        val planned =
            decodePlannedCycles(current.plannedCyclesJson).map { planned ->
                when {
                    planned.ordinal == cycle.sequenceNo -> planned.copy(endDate = proposal.retestStart.plusDays(6))
                    planned.ordinal in byOrdinal ->
                        planned.copy(
                            startDate = byOrdinal.getValue(planned.ordinal).plannedStartDate.plusDays(delta),
                            endDate = byOrdinal.getValue(planned.ordinal).plannedEndDate.plusDays(delta),
                        )
                    else -> planned
                }
            }
        val end = tail.lastOrNull()?.plannedEndDate?.plusDays(delta) ?: proposal.retestStart.plusDays(6)
        val draft =
            current.copy(
                reasonCode = reason,
                source = ChangeSource.USER,
                plannedEndDate = end,
                plannedCyclesJson = planned.toPlannedCyclesJson(),
                explanation = summary,
                engineVersion = ENGINE_VERSION,
                inputsJson = inputs,
                inputsHash = hash,
                basedOnVersion = macrocycle.version,
            )
        val key = "confirm:retest_schedule:${cycle.id}:v${cycle.version}"
        return MacrocycleRevisionRepository(db).confirm(draft, key, proposal.date, now) { revisionId ->
            val details = AuditDetails.of { id("macrocycle_revision_id", revisionId) }
            tail.map {
                val updated =
                    cycles.updatePlannedDates(
                        it.id,
                        it.version,
                        it.plannedStartDate.plusDays(delta),
                        it.plannedEndDate.plusDays(delta),
                    )
                if (updated != 1) throw RetestWriteRejected()
                AuditedChange(AuditEntity.CYCLE, it.id, "cycle_dates_shifted", details = details)
            }
        } != null
    }

    suspend fun resumeRetest(
        cycle: CycleEntity,
        decision: RetestReadiness,
        today: LocalDate,
        now: Instant,
    ): CycleEntity {
        if (cycle.status == CycleStatus.RETESTING) return cycle
        val event =
            if (cycle.status == CycleStatus.BRIDGE) {
                closeBridge(cycle.id, decision, today, now)
                Events.Cycle.RESUME_RETESTING
            } else {
                Events.Cycle.START_RETEST
            }
        return cycleTransition(cycle, CycleStatus.RETESTING, event, decision, today, now)
    }

    @Suppress("LongParameterList")
    private suspend fun openBridge(
        cycle: CycleEntity,
        from: LocalDate,
        proposal: RetestPreparation.Proposal,
        planVersionId: Long,
        ruleConfigId: Long,
        now: Instant,
    ) {
        val phase =
            RecoveryPhaseEntity(
                cycleId = cycle.id,
                type = RecoveryPhaseType.BRIDGE,
                status = RecoveryStatus.SCHEDULED,
                plannedStartDate = from,
                plannedEndDate = proposal.retestStart.minusDays(1),
                reasonsJson = EngineStorageJson.encodeToString(proposal.outcome.reasons),
                ruleConfigId = ruleConfigId,
                engineVersion = ENGINE_VERSION,
                planVersionId = planVersionId,
                basedOnVersion = cycle.version,
                proposedAt = now,
                decidedAt = now,
                decidedBy = ChangeSource.USER,
            )
        val id = db.injuryDao().insertRecoveryPhase(phase)
        changeRecovery(
            phase.copy(id = id),
            phase.copy(id = id, status = RecoveryStatus.ACTIVE, actualStartDate = from, version = 2),
            Events.Recovery.START,
            proposal.date,
            now,
        )
        if (cycle.status != CycleStatus.BRIDGE) {
            cycleTransition(
                cycle,
                CycleStatus.BRIDGE,
                Events.Cycle.ENTER_BRIDGE,
                proposal.outcome.decision,
                proposal.date,
                now,
            )
        }
    }

    private suspend fun closeBridge(
        cycleId: Long,
        decision: RetestReadiness,
        today: LocalDate,
        now: Instant,
    ) {
        val phase =
            db.injuryDao().recoveryPhasesForCycle(cycleId).lastOrNull {
                it.type == RecoveryPhaseType.BRIDGE && it.status == RecoveryStatus.ACTIVE && it.plannedEndDate < today
            } ?: return
        changeRecovery(
            phase,
            phase.copy(
                status = RecoveryStatus.COMPLETED,
                actualEndDate = phase.plannedEndDate,
                readinessOutcome = decision,
                version = phase.version + 1,
            ),
            Events.Recovery.COMPLETE,
            today,
            now,
        )
    }

    private suspend fun changeRecovery(
        phase: RecoveryPhaseEntity,
        updated: RecoveryPhaseEntity,
        event: Event,
        today: LocalDate,
        now: Instant,
    ) {
        val dao = db.injuryDao()
        val result =
            runner.run(
                command =
                    TransitionCommand(
                        "retest:recovery:${phase.id}:v${phase.version}:${event.code}",
                        "RetestRecovery.${event.code}",
                        Machine.RECOVERY_PHASE,
                        phase.id,
                        phase.version,
                        event,
                        ChangeSource.USER,
                        now,
                        today,
                    ),
                load = { dao.recoveryPhase(phase.id)?.let { VersionedState(State(it.status.code), it.version) } },
                update = { _, _ -> dao.updateRecoveryPhase(updated) },
            )
        if (result.status != CommandStatus.APPLIED) throw RetestWriteRejected()
    }

    @Suppress("LongParameterList")
    private suspend fun cycleTransition(
        cycle: CycleEntity,
        target: CycleStatus,
        event: Event,
        decision: RetestReadiness,
        today: LocalDate,
        now: Instant,
    ): CycleEntity {
        val result =
            runner.run(
                command =
                    TransitionCommand(
                        "retest:cycle:${cycle.id}:v${cycle.version}:${event.code}",
                        "RetestCycle.${event.code}",
                        Machine.CYCLE,
                        cycle.id,
                        cycle.version,
                        event,
                        ChangeSource.USER,
                        now,
                        today,
                    ),
                load = { cycles.cycle(cycle.id)?.let { VersionedState(State(it.status.code), it.version) } },
                guards = { GuardContext(criteriaMet = true, retestReadiness = decision) },
                update = { _, version ->
                    cycles.updateCycleState(
                        cycle.id,
                        version,
                        target,
                        EntityMarkers.activeCycle(target),
                        EntityMarkers.planCycle(target),
                    )
                },
            )
        if (result.status != CommandStatus.APPLIED) throw RetestWriteRejected()
        return cycles.cycle(cycle.id) ?: throw RetestWriteRejected()
    }
}
