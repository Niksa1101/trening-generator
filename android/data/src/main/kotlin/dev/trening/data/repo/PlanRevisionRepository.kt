package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.dao.PlanDao
import dev.trening.data.db.entity.AccessoryProgressEntity
import dev.trening.data.db.entity.AuditLogEntity
import dev.trening.data.db.entity.PhaseDecisionEntity
import dev.trening.data.db.entity.PlanVersionEntity
import dev.trening.data.db.entity.PlanVersionTrainingMaxEntity
import dev.trening.data.db.entity.RecoveryPhaseEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.StateTransitionEntity
import dev.trening.data.db.mapper.AdjustmentTarget
import dev.trening.data.db.mapper.AuditDetails
import dev.trening.data.db.mapper.toAdjustment
import dev.trening.data.db.mapper.toGeneratedDay
import dev.trening.data.db.relation.PlanDayWithBlocks
import dev.trening.data.revision.ProposeResult
import dev.trening.data.revision.RevisionCause
import dev.trening.data.revision.RevisionDates
import dev.trening.data.revision.RevisionDecision
import dev.trening.data.revision.RevisionDiff
import dev.trening.data.revision.RevisionDiffs
import dev.trening.data.revision.RevisionDraft
import dev.trening.data.revision.RevisionPreview
import dev.trening.data.revision.RevisionPreviewState
import dev.trening.data.tx.AuditedChange
import dev.trening.data.tx.StaleStateException
import dev.trening.data.tx.TransitionCommand
import dev.trening.data.tx.TransitionKeys
import dev.trening.data.tx.TransitionRunner
import dev.trening.data.tx.VersionedState
import dev.trening.engine.canonical.Canonical
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PlanVersionKind
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.fromCode
import dev.trening.engine.state.Event
import dev.trening.engine.state.Events
import dev.trening.engine.state.GuardContext
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import dev.trening.engine.state.TransitionResult
import dev.trening.engine.state.transition
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Generički tok revizije plana (T059, DB 5.4, TECH 5.4). Engine računa van ove klase; ovde se rezultat upisuje kao
 * predlog, potvrđuje, odbija ili (bezbednosna revizija) potvrđuje odmah.
 *
 * - [propose]: nova `plan_version` (`proposed`) sa nedeljama, danima, blokovima i stavkama od `effective_from`,
 *   sažetkom razlike i izmenama; prethodni otvoren predlog ciklusa postaje `obsolete`.
 * - [confirm]: DB 5.4 koraci 1-10 u jednoj transakciji kroz [TransitionRunner] (ključ
 *   `confirm:plan_version:{id}:v{version}`): ili sve, ili ništa.
 * - [reject]: predlog (i njegovi uzroci) postaju `rejected`, plan ostaje.
 *
 * Nema sata: `now` i `today` dolaze od pozivaoca (`AppClock`).
 */
class PlanRevisionRepository(
    private val db: TreningDatabase,
) {
    private val plans = db.planDao()
    private val cycles = db.cycleDao()
    private val macrocycles = db.macrocycleDao()
    private val sessions = db.sessionDao()
    private val injury = db.injuryDao()
    private val elbowEvidence = ElbowEvidence(db)
    private val tests = db.testDao()
    private val audit = db.auditDao()
    private val runner = TransitionRunner(db)

    /** `effective_from` za ciklus kako bi važio danas (DB 5.4); `null` kad nema dana koji može da se zameni. */
    suspend fun effectiveFrom(
        cycleId: Long,
        today: LocalDate,
    ): LocalDate? = db.withTransaction { computeEffectiveFrom(cycleId, today) }

    /** Retest može produžiti plan i kad su svi prvobitni dani već prošli. */
    internal suspend fun effectiveForRetest(
        cycleId: Long,
        today: LocalDate,
    ): LocalDate =
        computeEffectiveFrom(cycleId, today) ?: startedDates(cycleId, today).maxOrNull()?.plusDays(1) ?: today

    // region predlog

    suspend fun propose(
        draft: RevisionDraft,
        now: Instant,
        today: LocalDate,
    ): ProposeResult = db.withTransaction { proposeInTransaction(draft, now, today) }

    private suspend fun proposeInTransaction(
        draft: RevisionDraft,
        now: Instant,
        today: LocalDate,
    ): ProposeResult {
        val cycle = cycles.cycle(draft.cycleId) ?: return ProposeResult.NotRevisable(ReasonCode.TRANSITION_NOT_ALLOWED)
        // Hash celog izlaza (ne okrnjenog od `effective_from`): ponovljen predlog daje isti ključ i posle potvrde.
        val outputHash = outputHash(draft.plan)
        val key = TransitionKeys.proposePlanVersion(cycle.id, draft.basedOnVersion, draft.inputs.inputsHash, outputHash)
        audit.stateTransitionByKey(key)?.let { stored -> return existing(stored.entityId) }

        if (cycle.activeMarker == null) return ProposeResult.NotRevisable(ReasonCode.TRANSITION_NOT_ALLOWED)
        val lastRevision = plans.maxRevisionNo(cycle.id)
        if (lastRevision < 1) return ProposeResult.NotRevisable(ReasonCode.GUARD_BASELINE_MISSING)
        if (cycle.version != draft.basedOnVersion) return ProposeResult.Stale
        val from =
            if (draft.reason in RETEST_EXTENSIONS) {
                effectiveForRetest(cycle.id, today)
            } else {
                computeEffectiveFrom(cycle.id, today) ?: return ProposeResult.NothingToRevise
            }
        val days = draft.plan.days.filter { LocalDateIso.parse(it.date) >= from }
        if (days.isEmpty()) return ProposeResult.NothingToRevise
        val weekIndexes = days.map { it.weekIndex }.toSet()
        val plan = draft.plan.copy(days = days, weeks = draft.plan.weeks.filter { it.weekIndex in weekIndexes })

        val related = mutableListOf<AuditedChange>()
        plans.openProposal(cycle.id)?.let { old -> related += supersedeOpen(old, draft, now) }

        val diff =
            RevisionDiffs.compute(
                from = from,
                before = plans.currentPlanDayTreesFrom(cycle.id, from).map { it.toGeneratedDay(WeekKind.TRENING) },
                after = days,
                endBefore = cycle.plannedEndDate,
                endAfter = LocalDateIso.parse(draft.plan.endDate),
                reasonArgs = draft.reasonArgs,
            )
        val versionId =
            plans.insertPlanVersion(
                PlanVersionEntity(
                    cycleId = cycle.id,
                    revisionNo = lastRevision + 1,
                    kind = PlanVersionKind.REVISION,
                    scope = draft.scope,
                    parentVersionId = plans.currentPlanDay(cycle.id, from)?.planVersionId ?: cycle.currentPlanVersionId,
                    effectiveFrom = from,
                    effectiveTo = draft.effectiveTo,
                    reasonCode = draft.reason,
                    source = draft.source,
                    explanation = draft.explanation?.take(MAX_EXPLANATION),
                    diffSummaryJson = diff.toJson(),
                    engineVersion = draft.plan.engineVersion,
                    templateVersion = draft.inputs.templateVersion,
                    ruleConfigId = draft.inputs.ruleConfigId,
                    inputsJson = draft.inputs.inputsJson,
                    inputsHash = draft.inputs.inputsHash,
                    outputHash = outputHash,
                    basedOnVersion = draft.basedOnVersion,
                    proposedAt = now,
                ),
            )
        plans.insertGeneratedPlan(
            plan = plan,
            planVersionId = versionId,
            cycleId = cycle.id,
            roles = draft.dayRoles,
            modifications = draft.modifications,
            trainingMaxRevisions = draft.trainingMaxes,
            recoveryPhases = draft.recoveryPhaseByWeek,
        )
        for ((base, revisionId) in draft.trainingMaxes) {
            plans.insertPlanVersionTrainingMax(PlanVersionTrainingMaxEntity(versionId, base, revisionId))
        }
        writeAdjustments(draft.modifications, versionId, from, now)
        linkCauses(draft.causes, versionId)

        val primary =
            audit.insertStateTransition(
                StateTransitionEntity(
                    idempotencyKey = key,
                    command = "PlanVersion.propose",
                    status = CommandStatus.APPLIED,
                    entityType = AuditEntity.PLAN_VERSION,
                    entityId = versionId,
                    toState = DecisionStatus.PROPOSED.code,
                    reasonCode = draft.reason,
                    source = draft.source,
                    resultJson = """{"status":"applied"}""",
                    occurredAt = now,
                ),
            )
        val log =
            AuditLogEntity(
                stateTransitionId = primary,
                entityType = AuditEntity.PLAN_VERSION,
                entityId = versionId,
                event = "plan_version_proposed",
                toState = DecisionStatus.PROPOSED.code,
                reasonCode = draft.reason,
                source = draft.source,
                detailsJson = AuditDetails.of { id("cycle_id", cycle.id) }.json,
                engineVersion = draft.plan.engineVersion,
                occurredAt = now,
                localDate = today,
            )
        val accessoryLinks =
            draft.causes.filterIsInstance<RevisionCause.Accessory>().map {
                AuditedChange(
                    AuditEntity.ACCESSORY_PROGRESS,
                    it.progressId,
                    "accessory_plan_proposed",
                    to = State(DecisionStatus.PROPOSED.code),
                    details = planDetails(versionId),
                )
            }
        audit.insertAuditLogs(
            listOf(log) +
                (related + accessoryLinks).map {
                    it.toLog(
                        primary,
                        draft.source,
                        draft.plan.engineVersion,
                        now,
                        today,
                    )
                },
        )

        if (draft.source != ChangeSource.SAFETY) {
            return ProposeResult.Proposed(versionId, DecisionStatus.PROPOSED, from, created = true)
        }
        // Bezbednosna revizija: koraci 2-10 odmah, bez koraka korisnika. Bilo kakva greška poništava i predlog.
        val decision = confirmCore(versionId, STARTING_VERSION, now, today, ChangeSource.SAFETY)
        check(decision is RevisionDecision.Applied) { "Bezbednosna revizija nije potvrđena: $decision" }
        return ProposeResult.Proposed(versionId, DecisionStatus.CONFIRMED, from, created = true)
    }

    private suspend fun existing(versionId: Long): ProposeResult {
        val version = checkNotNull(plans.planVersion(versionId)) { "Predlog $versionId ne postoji" }
        return ProposeResult.Proposed(version.id, version.status, version.effectiveFrom, created = false)
    }

    /** Prethodni otvoren predlog istog ciklusa postaje `obsolete`; uzroci koje nov predlog ponovo koristi ostaju. */
    private suspend fun supersedeOpen(
        old: PlanVersionEntity,
        draft: RevisionDraft,
        now: Instant,
    ): List<AuditedChange> {
        check(plans.decideOpenPlanVersion(old.id, old.version, DecisionStatus.OBSOLETE, now, ChangeSource.SYSTEM) == 1)
        val kept =
            Kept(
                phases =
                    draft.causes
                        .filterIsInstance<RevisionCause.Phase>()
                        .map { it.decisionId }
                        .toSet(),
                recoveries =
                    draft.causes
                        .filterIsInstance<RevisionCause.Recovery>()
                        .map { it.phaseId }
                        .toSet(),
                trainingMaxes = draft.trainingMaxes.values.toSet(),
                accessories =
                    draft.causes
                        .filterIsInstance<RevisionCause.Accessory>()
                        .map { it.progressId }
                        .toSet(),
            )
        val change =
            AuditedChange(
                AuditEntity.PLAN_VERSION,
                old.id,
                "plan_version_superseded",
                from = State(DecisionStatus.PROPOSED.code),
                to = State(DecisionStatus.OBSOLETE.code),
            )
        return listOf(change) + decideCauses(old.id, Events.Proposal.SUPERSEDE, ChangeSource.SYSTEM, now, null, kept)
    }

    private suspend fun linkCauses(
        causes: List<RevisionCause>,
        versionId: Long,
    ) {
        for (cause in causes) {
            when (cause) {
                is RevisionCause.Accessory ->
                    require(injury.accessoryProgress(cause.progressId)?.status == DecisionStatus.PROPOSED)
                is RevisionCause.Phase -> {
                    val decision = requireNotNull(injury.phaseDecision(cause.decisionId)) { "Predlog faze ne postoji" }
                    if (decision.status == DecisionStatus.PROPOSED) {
                        check(injury.linkPhaseDecisionToPlan(decision.id, versionId) == 1)
                    } else {
                        require(decision.status == DecisionStatus.CONFIRMED) { "Predlog faze je zatvoren" }
                    }
                }
                is RevisionCause.Recovery -> {
                    val phase = requireNotNull(injury.recoveryPhase(cause.phaseId)) { "Prelazna faza ne postoji" }
                    if (phase.status == RecoveryStatus.PROPOSED) {
                        check(injury.linkRecoveryPhaseToPlan(phase.id, versionId) == 1)
                    } else {
                        require(phase.status in LIVE_RECOVERY) { "Prelazna faza je zatvorena" }
                    }
                }
            }
        }
    }

    /** `plan_adjustment` sažetak: izmene pipeline-a koje pogađaju dane od `effective_from` (i izmene bez datuma). */
    private suspend fun writeAdjustments(
        modifications: List<Modification>,
        versionId: Long,
        from: LocalDate,
        now: Instant,
    ) {
        if (modifications.isEmpty()) return
        val trees = plans.dayTreesOfVersion(versionId).associateBy { it.day.date }
        val rows =
            modifications.mapNotNull { modification ->
                val date = modification.target.date
                if (date ==
                    null
                ) {
                    return@mapNotNull modification.toAdjustment(AdjustmentTarget(planVersionId = versionId), now)
                }
                if (date < from) return@mapNotNull null
                val tree = trees[date] ?: return@mapNotNull null
                modification.toAdjustment(target(versionId, tree, modification), now)
            }
        if (rows.isNotEmpty()) sessions.insertPlanAdjustments(rows)
    }

    private fun target(
        versionId: Long,
        tree: PlanDayWithBlocks,
        modification: Modification,
    ): AdjustmentTarget {
        val block =
            modification.target.blockIndex?.let { index ->
                tree.blocks.firstOrNull { it.block.position == index }
            }
        val item = modification.target.itemIndex?.let { index -> block?.items?.firstOrNull { it.position == index } }
        return AdjustmentTarget(
            planVersionId = versionId,
            planDayId = tree.day.id,
            planBlockId = block?.block?.id,
            planItemId = item?.id,
        )
    }

    // endregion

    // region potvrda

    /**
     * Potvrda predloga (jedna komanda, jedan korisnički korak). [expectedVersion] je `plan_version.version` koji je
     * ekran prikazao; ključ je deterministički pa dupli tap vraća sačuvan rezultat.
     */
    suspend fun confirm(
        planVersionId: Long,
        expectedVersion: Int,
        now: Instant,
        today: LocalDate,
    ): RevisionDecision {
        if (plans.planVersion(planVersionId) == null) return RevisionDecision.Missing
        return confirmCore(planVersionId, expectedVersion, now, today, ChangeSource.USER)
    }

    private suspend fun confirmCore(
        versionId: Long,
        expectedVersion: Int,
        now: Instant,
        today: LocalDate,
        source: ChangeSource,
    ): RevisionDecision {
        val command =
            TransitionCommand(
                idempotencyKey = TransitionKeys.confirm(Machine.PLAN_VERSION, versionId, expectedVersion),
                name = "PlanVersion.confirm",
                machine = Machine.PLAN_VERSION,
                entityId = versionId,
                expectedVersion = expectedVersion,
                event = Events.Proposal.CONFIRM,
                source = source,
                occurredAt = now,
                localDate = today,
            )
        val stored =
            try {
                runner.run(
                    command = command,
                    load = { loadState(versionId) },
                    // Korak 3: početak predloga mora da važi i dalje (nije u prošlosti, ništa nije započeto).
                    guards = { GuardContext(basedOnCurrent = startStillValid(versionId, today)) },
                    update = { _, expected -> confirmWrites(versionId, expected, now, today, source) },
                    effects = { confirmEffects(versionId, now, source) },
                )
            } catch (stale: StaleStateException) {
                return RevisionDecision.Stale
            }
        return when {
            stored.status == CommandStatus.APPLIED -> RevisionDecision.Applied(versionId, DecisionStatus.CONFIRMED)
            stored.reasonCode == ReasonCode.GUARD_STALE_BASIS -> {
                db.withTransaction { obsoleteIfOpen(versionId, now, today) }
                RevisionDecision.Stale
            }
            else -> RevisionDecision.NotAllowed(stored.reasonCode ?: ReasonCode.TRANSITION_NOT_ALLOWED)
        }
    }

    private suspend fun loadState(versionId: Long): VersionedState? =
        plans.planVersion(versionId)?.let { VersionedState(State(it.status.code), it.version) }

    private suspend fun startStillValid(
        versionId: Long,
        today: LocalDate,
    ): Boolean {
        val version = plans.planVersion(versionId) ?: return false
        return RevisionDates.stillValid(
            version.effectiveFrom,
            today,
            startedDates(version.cycleId, version.effectiveFrom),
        )
    }

    /**
     * DB 5.4 koraci 2, 6, 4, 5 (redosled 6 pre 4 i 5 je isti u transakciji; unique `(cycle_id, date, marker)`
     * traži da stari dani izgube marker pre nego što novi dobiju). Nula redova na koraku 2 znači `rejected_stale`:
     * predlog i njegovi uzroci postaju `obsolete` u istoj transakciji, pre ikakvog drugog upisa.
     */
    private suspend fun confirmWrites(
        versionId: Long,
        expectedVersion: Int,
        now: Instant,
        today: LocalDate,
        source: ChangeSource,
    ): Int {
        val version = checkNotNull(plans.planVersion(versionId))
        if (phaseEvidenceChanged(version, today) || causesStale(version) ||
            cycles.bumpVersion(version.cycleId, version.basedOnVersion) == 0
        ) {
            obsoleteIfOpen(versionId, now, today)
            return 0
        }
        check(plans.confirmPlanVersion(versionId, expectedVersion, now, source) == 1)
        plans.supersedeCurrentDays(version.cycleId, version.effectiveFrom, now, versionId)
        plans.activateDaysOfVersion(versionId)
        return 1
    }

    private suspend fun phaseEvidenceChanged(
        version: PlanVersionEntity,
        today: LocalDate,
    ): Boolean {
        if (version.reasonCode != ReasonCode.PHASE_FORWARD &&
            version.reasonCode != ReasonCode.PHASE_REPEAT
        ) {
            return false
        }
        return injury.phaseDecisionsOfPlan(version.id).any {
            it.status == DecisionStatus.PROPOSED && !elbowEvidence.proposalStillEligible(it, today)
        }
    }

    /** DB 5.4 koraci 7-9; audit redovi (korak 10) idu preko [TransitionRunner]-a. */
    private suspend fun confirmEffects(
        versionId: Long,
        now: Instant,
        source: ChangeSource,
    ): List<AuditedChange> {
        val version = checkNotNull(plans.planVersion(versionId))
        val cycle = checkNotNull(cycles.cycle(version.cycleId))
        val changes = mutableListOf<AuditedChange>()
        changes += resetOpenSessions(cycle.id, version, now)
        val plannedEnd = RevisionDiff.parse(version.diffSummaryJson)?.endAfter?.let(LocalDate::parse)
        val newEnd = plannedEnd ?: cycle.plannedEndDate
        check(cycles.applyRevisedPlan(cycle.id, versionId, newEnd) == 1)
        changes += AuditedChange(AuditEntity.CYCLE, cycle.id, "cycle_plan_revised", details = planDetails(versionId))
        changes += shiftMacrocycle(cycle.macrocycleId, ChronoUnit.DAYS.between(cycle.plannedEndDate, newEnd), versionId)
        changes += decideCauses(versionId, Events.Proposal.CONFIRM, source, now, version.effectiveFrom, Kept.NONE)
        return changes
    }

    /** Korak 7: neodrađene sesije od `effective_from` gube snapshot i pokazuju na nov dan; check-in ostaje. */
    private suspend fun resetOpenSessions(
        cycleId: Long,
        version: PlanVersionEntity,
        now: Instant,
    ): List<AuditedChange> =
        sessions
            .sessionsFrom(cycleId, version.effectiveFrom)
            .filter { it.status in OPEN_SESSIONS }
            .map { session -> resetSession(session, version, now) }

    private suspend fun resetSession(
        session: SessionEntity,
        version: PlanVersionEntity,
        now: Instant,
    ): AuditedChange {
        sessions.deleteAdjustmentsOfSession(session.id)
        sessions.deleteSnapshot(session.id)
        val day = plans.currentPlanDay(session.cycleId, session.localDate)
        check(sessions.resetOpenSession(session.id, session.version, day?.id ?: session.planDayId, now) == 1)
        return AuditedChange(
            AuditEntity.SESSION,
            session.id,
            "session_plan_replaced",
            from = State(session.status.code),
            to = State(SessionStatus.PLANNED.code),
            details = planDetails(version.id),
        )
    }

    /** Korak 8: pomeranje kraja ciklusa pomera i planirani kraj makrociklusa (`macrocycle.version`). */
    private suspend fun shiftMacrocycle(
        macrocycleId: Long,
        deltaDays: Long,
        versionId: Long,
    ): List<AuditedChange> {
        if (deltaDays == 0L) return emptyList()
        val macrocycle = macrocycles.macrocycle(macrocycleId) ?: return emptyList()
        val planned = macrocycle.plannedEndDate ?: return emptyList()
        check(macrocycles.shiftPlannedEnd(macrocycle.id, macrocycle.version, planned.plusDays(deltaDays)) == 1)
        return listOf(
            AuditedChange(
                AuditEntity.MACROCYCLE,
                macrocycle.id,
                "macrocycle_planned_end_shifted",
                details = planDetails(versionId),
            ),
        )
    }

    // endregion

    // region odbijanje

    /** Odbijanje: predlog i njegovi uzroci postaju `rejected`; važeći plan ostaje, sa svim danima. */
    suspend fun reject(
        planVersionId: Long,
        expectedVersion: Int,
        now: Instant,
        today: LocalDate,
    ): RevisionDecision {
        if (plans.planVersion(planVersionId) == null) return RevisionDecision.Missing
        val command =
            TransitionCommand(
                idempotencyKey = TransitionKeys.reject(Machine.PLAN_VERSION, planVersionId, expectedVersion),
                name = "PlanVersion.reject",
                machine = Machine.PLAN_VERSION,
                entityId = planVersionId,
                expectedVersion = expectedVersion,
                event = Events.Proposal.REJECT,
                source = ChangeSource.USER,
                occurredAt = now,
                localDate = today,
            )
        val stored =
            try {
                runner.run(
                    command = command,
                    load = { loadState(planVersionId) },
                    update = { _, expected ->
                        plans.decideOpenPlanVersion(
                            planVersionId,
                            expected,
                            DecisionStatus.REJECTED,
                            now,
                            ChangeSource.USER,
                        )
                    },
                    effects = {
                        decideCauses(
                            planVersionId,
                            Events.Proposal.REJECT,
                            ChangeSource.USER,
                            now,
                            null,
                            Kept.NONE,
                        )
                    },
                )
            } catch (stale: StaleStateException) {
                return RevisionDecision.Stale
            }
        return if (stored.status == CommandStatus.APPLIED) {
            RevisionDecision.Applied(planVersionId, DecisionStatus.REJECTED)
        } else {
            RevisionDecision.NotAllowed(stored.reasonCode ?: ReasonCode.TRANSITION_NOT_ALLOWED)
        }
    }

    // endregion

    // region prikaz

    /** Podaci za ekran "Potvrdi promenu"; `null` kad predlog ne postoji. */
    suspend fun preview(
        planVersionId: Long,
        today: LocalDate,
    ): RevisionPreview? =
        db.withTransaction {
            val version = plans.planVersion(planVersionId) ?: return@withTransaction null
            val state =
                when (version.status) {
                    DecisionStatus.PROPOSED ->
                        if (isCurrent(
                                version,
                                today,
                            )
                        ) {
                            RevisionPreviewState.OPEN
                        } else {
                            RevisionPreviewState.STALE
                        }
                    DecisionStatus.CONFIRMED -> RevisionPreviewState.CONFIRMED
                    DecisionStatus.REJECTED -> RevisionPreviewState.REJECTED
                    DecisionStatus.EXPIRED, DecisionStatus.OBSOLETE -> RevisionPreviewState.STALE
                }
            RevisionPreview(
                planVersionId = version.id,
                version = version.version,
                state = state,
                reason = version.reasonCode,
                source = version.source,
                explanation = version.explanation,
                effectiveFrom = version.effectiveFrom,
                diff = RevisionDiff.parse(version.diffSummaryJson),
            )
        }

    private suspend fun isCurrent(
        version: PlanVersionEntity,
        today: LocalDate,
    ): Boolean {
        val cycle = cycles.cycle(version.cycleId) ?: return false
        return cycle.version == version.basedOnVersion &&
            RevisionDates.stillValid(
                version.effectiveFrom,
                today,
                startedDates(version.cycleId, version.effectiveFrom),
            ) &&
            !causesStale(version)
    }

    // endregion

    // region zajedničko

    private suspend fun computeEffectiveFrom(
        cycleId: Long,
        today: LocalDate,
    ): LocalDate? {
        val planDays = plans.currentPlanDays(cycleId, today, FAR_FUTURE).map { it.date }
        return RevisionDates.effectiveFrom(today, planDays, startedDates(cycleId, today))
    }

    /**
     * Datumi koji se više ne smeju zameniti: sesije u toku, završene, delimične i preskočene, i neodrađene sesije
     * koje već imaju zapis serije (preskočena serija ne pokreće sesiju, ali je korisnik već radio sa danom).
     */
    private suspend fun startedDates(
        cycleId: Long,
        from: LocalDate,
    ): List<LocalDate> =
        sessions
            .sessionsFrom(cycleId, from)
            .filter { it.status in RevisionDates.STARTED || sessions.setLogsOfSession(it.id).isNotEmpty() }
            .map { it.localDate }

    private suspend fun causesStale(version: PlanVersionEntity): Boolean {
        val cycle = cycles.cycle(version.cycleId) ?: return true
        val phaseStale =
            injury.phaseDecisionsOfPlan(version.id).any { decision ->
                when (decision.status) {
                    DecisionStatus.PROPOSED ->
                        injury.injuryState(decision.injuryStateId)?.version !=
                            decision.basedOnVersion
                    DecisionStatus.CONFIRMED -> false
                    else -> true
                }
            }
        val recoveryStale =
            injury.recoveryPhasesOfPlan(version.id).any { phase ->
                when (phase.status) {
                    RecoveryStatus.PROPOSED -> phase.basedOnVersion != cycle.version
                    in LIVE_RECOVERY -> false
                    else -> true
                }
            }
        val trainingMaxStale =
            plans.trainingMaxesOfVersion(version.id).any { row ->
                val status = tests.trainingMaxRevision(row.trainingMaxRevisionId)?.status
                status != DecisionStatus.PROPOSED && status != DecisionStatus.CONFIRMED
            }
        val accessoryStale =
            audit.accessoryProgressOfPlan(planDetails(version.id).json).any { id ->
                val progress = injury.accessoryProgress(id)
                progress?.status != DecisionStatus.PROPOSED || !accessoryEquipmentAvailable(progress)
            }
        return phaseStale || recoveryStale || trainingMaxStale || accessoryStale
    }

    private suspend fun accessoryEquipmentAvailable(progress: AccessoryProgressEntity): Boolean {
        val equipment = db.profileDao().availableEquipment()
        return when (progress.exerciseCode) {
            ExerciseCode.ODRUCENJE_BUCICAMA.code ->
                equipment.any { it.kind == EquipmentKind.DUMBBELL && it.loadG == progress.loadG }
            ExerciseCode.DECLINE_SKLEK.code ->
                equipment.any { it.kind == EquipmentKind.SUPPORT && it.heightCm == progress.supportHeightCm }
            else -> false
        }
    }

    /** Uzroci jedne revizije koje [Kept] ne štiti dobijaju ishod događaja (potvrda, odbijanje, zastarelost). */
    private suspend fun decideCauses(
        versionId: Long,
        event: Event,
        by: ChangeSource,
        now: Instant,
        effectiveFrom: LocalDate?,
        kept: Kept,
    ): List<AuditedChange> {
        val changes = mutableListOf<AuditedChange>()
        for (decision in injury.phaseDecisionsOfPlan(versionId)) {
            if (decision.status != DecisionStatus.PROPOSED || decision.id in kept.phases) continue
            changes += decidePhase(decision, event, by, now, effectiveFrom, versionId)
        }
        for (phase in injury.recoveryPhasesOfPlan(versionId)) {
            if (phase.status != RecoveryStatus.PROPOSED || phase.id in kept.recoveries) continue
            changes += decideRecovery(phase, event, by, now, versionId)
        }
        for (row in plans.trainingMaxesOfVersion(versionId)) {
            val revision = tests.trainingMaxRevision(row.trainingMaxRevisionId) ?: continue
            if (revision.status != DecisionStatus.PROPOSED || revision.id in kept.trainingMaxes) continue
            val to = target(Machine.TRAINING_MAX_REVISION, event)
            val status = checkNotNull(fromCode<DecisionStatus>(to.code))
            check(tests.decideTrainingMax(revision.id, revision.version, status, null, now) == 1)
            changes += cause(AuditEntity.TRAINING_MAX_REVISION, revision.id, event, to, versionId)
        }
        for (id in audit.accessoryProgressOfPlan(planDetails(versionId).json)) {
            val progress = injury.accessoryProgress(id) ?: continue
            if (progress.status != DecisionStatus.PROPOSED || id in kept.accessories) continue
            val to = target(Machine.ACCESSORY_PROGRESS, event)
            val status = checkNotNull(fromCode<DecisionStatus>(to.code))
            check(
                injury.updateAccessoryProgress(
                    progress.copy(
                        status = status,
                        openMarker = null,
                        decidedAt = now,
                        version = progress.version + 1,
                    ),
                ) == 1,
            )
            changes += cause(AuditEntity.ACCESSORY_PROGRESS, id, event, to, versionId)
        }
        return changes
    }

    private suspend fun decidePhase(
        decision: PhaseDecisionEntity,
        event: Event,
        by: ChangeSource,
        now: Instant,
        effectiveFrom: LocalDate?,
        versionId: Long,
    ): AuditedChange {
        val to = target(Machine.PHASE_DECISION, event)
        val status = checkNotNull(fromCode<DecisionStatus>(to.code))
        val link = if (event == Events.Proposal.CONFIRM) versionId else null
        check(injury.decidePhaseDecision(decision.id, decision.version, status, now, by, link, effectiveFrom) == 1)
        // DB 3.7: keš `injury_state.current_*_phase` se menja u istoj transakciji kao potvrda odluke (T080).
        if (event == Events.Proposal.CONFIRM) ElbowPhaseCache.apply(db, decision.id, now)
        return cause(AuditEntity.PHASE_DECISION, decision.id, event, to, versionId)
    }

    private suspend fun decideRecovery(
        phase: RecoveryPhaseEntity,
        event: Event,
        by: ChangeSource,
        now: Instant,
        versionId: Long,
    ): AuditedChange {
        val to = target(Machine.RECOVERY_PHASE, event)
        val status = checkNotNull(fromCode<RecoveryStatus>(to.code))
        val link = if (event == Events.Proposal.CONFIRM) versionId else null
        check(injury.decideRecoveryPhase(phase.id, phase.version, status, now, by, link) == 1)
        return cause(AuditEntity.RECOVERY_PHASE, phase.id, event, to, versionId)
    }

    /** Ciljno stanje predloga po tabeli prelaza (`:engine` `state/`): jedan izvor istine za statuse uzroka. */
    private fun target(
        machine: Machine,
        event: Event,
    ): State {
        val result =
            transition(machine, State(DecisionStatus.PROPOSED.code), event, GuardContext(basedOnCurrent = true))
        return checkNotNull(
            (result as? TransitionResult.Allowed)?.to,
        ) { "Prelaz ${machine.code}/${event.code} nije dozvoljen" }
    }

    private fun cause(
        entity: AuditEntity,
        id: Long,
        event: Event,
        to: State,
        versionId: Long,
    ) = AuditedChange(
        entity,
        id,
        "${entity.code}_${verb(event)}",
        from = State(DecisionStatus.PROPOSED.code),
        to = to,
        details = planDetails(versionId),
    )

    private fun verb(event: Event): String =
        when (event) {
            Events.Proposal.CONFIRM -> "confirmed"
            Events.Proposal.REJECT -> "rejected"
            else -> "obsolete"
        }

    /** Predlog koji je još otvoren postaje `obsolete`, zajedno sa uzrocima (engine računa ponovo). */
    private suspend fun obsoleteIfOpen(
        versionId: Long,
        now: Instant,
        today: LocalDate,
    ) {
        val version = plans.planVersion(versionId) ?: return
        if (version.status != DecisionStatus.PROPOSED) return
        check(
            plans.decideOpenPlanVersion(
                version.id,
                version.version,
                DecisionStatus.OBSOLETE,
                now,
                ChangeSource.SYSTEM,
            ) ==
                1,
        )
        val changes =
            listOf(
                AuditedChange(
                    AuditEntity.PLAN_VERSION,
                    version.id,
                    "plan_version_obsolete",
                    from = State(DecisionStatus.PROPOSED.code),
                    to = State(DecisionStatus.OBSOLETE.code),
                    reason = ReasonCode.GUARD_STALE_BASIS,
                ),
            ) + decideCauses(version.id, Events.Proposal.SUPERSEDE, ChangeSource.SYSTEM, now, null, Kept.NONE)
        audit.insertAuditLogs(changes.map { it.toLog(null, ChangeSource.SYSTEM, version.engineVersion, now, today) })
    }

    private fun AuditedChange.toLog(
        transitionId: Long?,
        source: ChangeSource,
        engineVersion: String,
        now: Instant,
        today: LocalDate,
    ) = AuditLogEntity(
        stateTransitionId = transitionId,
        entityType = entity,
        entityId = id,
        event = event,
        fromState = from?.code,
        toState = to?.code,
        reasonCode = reason,
        source = source,
        detailsJson = details.json,
        engineVersion = engineVersion,
        occurredAt = now,
        localDate = today,
    )

    private fun outputHash(plan: GeneratedPlan): String =
        Canonical.inputsHash(EngineJson.encodeToJsonElement(GeneratedPlan.serializer(), plan))

    private fun planDetails(versionId: Long): AuditDetails = AuditDetails.of { id("plan_version_id", versionId) }

    /** Uzroci koje nov predlog ponovo koristi pa se ne zatvaraju zajedno sa starim predlogom. */
    private class Kept(
        val phases: Set<Long>,
        val recoveries: Set<Long>,
        val trainingMaxes: Set<Long>,
        val accessories: Set<Long>,
    ) {
        companion object {
            val NONE = Kept(emptySet(), emptySet(), emptySet(), emptySet())
        }
    }

    // endregion

    private companion object {
        val RETEST_EXTENSIONS = setOf(ReasonCode.RETEST_DEFERRED, ReasonCode.BRIDGE_ENTRY)
        const val MAX_EXPLANATION = 600
        const val STARTING_VERSION = 1
        val FAR_FUTURE: LocalDate = LocalDate.of(9999, 12, 31)
        val OPEN_SESSIONS = setOf(SessionStatus.PLANNED, SessionStatus.READY, SessionStatus.ADJUSTED)
        val LIVE_RECOVERY = setOf(RecoveryStatus.SCHEDULED, RecoveryStatus.ACTIVE)
    }
}

/** Veze verzije imaju prednost; stariji zapisi mogu da ih imaju samo na važećim budućim stavkama. */
internal suspend fun PlanDao.trainingMaxRefs(
    versionId: Long,
    trees: List<PlanDayWithBlocks>,
    from: LocalDate,
): Map<TestCode, Long> {
    val itemRefs =
        trees
            .filter { it.day.date >= from }
            .flatMap { it.blocks.flatMap { block -> block.items } }
            .mapNotNull { item -> item.baseCode?.let { base -> item.trainingMaxRevisionId?.let { base to it } } }
            .toMap()
    return itemRefs + trainingMaxesOfVersion(versionId).associate { it.baseCode to it.trainingMaxRevisionId }
}
