package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.AuditLogEntity
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.data.db.entity.PhaseDecisionEntity
import dev.trening.data.db.entity.SafetyEventEntity
import dev.trening.data.db.entity.StateTransitionEntity
import dev.trening.data.db.mapper.AuditDetails
import dev.trening.data.db.mapper.PhaseEvidence
import dev.trening.data.db.mapper.SafetySymptoms
import dev.trening.data.db.mapper.ruleConfigEntity
import dev.trening.data.db.mapper.symptoms
import dev.trening.data.db.mapper.toElbowPhases
import dev.trening.data.db.mapper.toEngine
import dev.trening.data.db.mapper.toGeneratedDay
import dev.trening.data.db.mapper.toGeneratedWeek
import dev.trening.data.db.mapper.toHistoryEntry
import dev.trening.data.db.mapper.toProfile
import dev.trening.data.db.mapper.toRestriction
import dev.trening.data.revision.ProposeResult
import dev.trening.data.revision.RevisionDraft
import dev.trening.data.revision.RevisionInputs
import dev.trening.data.tx.TransitionRunner
import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.injury.InjuryInput
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.injury.evaluateInjury
import dev.trening.engine.model.AdjustmentScope
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EngineStorageJson
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.InjuryActivationSource
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.PhaseTrigger
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RomStatus
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.WeekKind
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.rules.RuleOverrides
import dev.trening.engine.safety.SafetyReplanInput
import dev.trening.engine.safety.replanForSafety
import dev.trening.engine.week.CyclePlanInput
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.LocalDate

/**
 * "Prijavi problem" (T079, PRD F7.1, F17, F22.1, DB 5.5, TECH 5.4 `ReportProblemUseCase`).
 *
 * [report] radi lokalni bezbednosni deo u **jednoj** transakciji sa idempotency ključem (D102): `safety_event`,
 * uključivanje ili pooštravanje lakat režima (`injury_state` + potvrđene `phase_decision`), prekid preostalih serija
 * pogođenih stavki treninga u toku (`cancelled_from_set`, `plan_adjustment` `stop_remaining`) i zatvaranje ili
 * preskakanje današnjeg treninga. Ponovljen poziv sa istim ključem vraća sačuvan ishod i ništa ne upisuje (AT23).
 *
 * Tek posle toga [replanPending] preračunava buduće dane i upisuje ih kao bezbednosnu reviziju koja je odmah
 * potvrđena (T059). Taj korak ima svoj ključ (`safety_replan:{ključ prijave}`), pa ga ubijen proces samo odlaže:
 * ekran ga ponavlja pri sledećem otvaranju. Prošli dani, serije i testovi se ne diraju.
 *
 * Nema sata: `now` i `today` daje pozivalac. Zdravstveni podaci se ne loguju.
 */
class ReportProblemRepository internal constructor(
    private val db: TreningDatabase,
    private val revisions: PlanRevisionRepository,
    private val faults: ReportFaults,
) {
    constructor(db: TreningDatabase) : this(db, PlanRevisionRepository(db), ReportFaults())

    private val injury get() = db.injuryDao()
    private val sessions get() = db.sessionDao()
    private val plans get() = db.planDao()
    private val audit get() = db.auditDao()
    private val sessionSafety = SessionSafety(db)
    private val runner = TransitionRunner(db)

    // region čitanje

    suspend fun state(today: LocalDate): ProblemState =
        db.withTransaction {
            ProblemState(
                today = today,
                unresolved = injury.unresolvedSafetyEvents().map { it.toView(today) },
                elbow = injury.activeInjury(BodyRegion.ELBOW)?.toElbowPhases(),
                sessionInProgress = sessions.sessionOn(today)?.status == SessionStatus.IN_PROGRESS,
            )
        }

    // endregion

    // region prijava

    /** [evidencePainLogIds] su unosi bola koji su izazvali prijavu; odluke o fazi ih čuvaju kao dokaz (D229). */
    suspend fun report(
        report: ProblemReport,
        key: String,
        now: Instant,
        today: LocalDate,
        evidencePainLogIds: List<String> = emptyList(),
    ): ReportOutcome {
        val local =
            db.withTransaction {
                reportInTransaction(report, key, now, today, evidencePainLogIds)
                    .also { faults.beforeLocalCommit() }
            }
        faults.beforeReplan()
        // Lokalni stop je već upisan; preračun budućih dana ide posle (i ponavlja se ako je prekinut).
        val replan = replanPending(now, today)
        if (local.elbow == null || local.elbow.kind == ElbowChangeKind.UNCHANGED) return local
        return local.copy(replan = replan)
    }

    /**
     * Ključ sledeće prijave iz istog izvora (D231): [base], pa `{base}:2`, `{base}:3`... Prijava čiji je bezbednosni
     * događaj rešen ("Simptomi su prošli") se preskače, pa nov unos pravi nov stop. Neupisan ili još otvoren stop
     * zadržava svoj ključ, pa je ponovljen unos i dalje idempotentan.
     */
    internal suspend fun nextKey(base: String): String = db.withTransaction { nextKeyInTransaction(base) }

    private suspend fun nextKeyInTransaction(base: String): String {
        var generation = 1
        while (true) {
            val key = if (generation == 1) base else "$base:$generation"
            val eventId = audit.stateTransitionByKey(key)?.toStoredOutcome()?.safetyEventId ?: return key
            if (injury.safetyEvent(eventId)?.resolvedAt == null) return key
            generation++
        }
    }

    private suspend fun reportInTransaction(
        report: ProblemReport,
        key: String,
        now: Instant,
        today: LocalDate,
        evidencePainLogIds: List<String>,
    ): ReportOutcome {
        audit.stateTransitionByKey(key)?.let { stored -> return stored.toStoredOutcome().copy(repeated = true) }
        val config = effectiveConfig()
        val configId = db.profileDao().ensureRuleConfig(ruleConfigEntity(overrides(), now))
        val restrictions = db.profileDao().activeUserRestrictions(today).map { it.toRestriction() }

        val hardStop = report as? ProblemReport.HardStop
        val symptoms =
            hardStop
                ?.symptoms
                ?.toList()
                ?.sortedBy { it.ordinal }
                .orEmpty()
        val todaySession = sessions.sessionOn(today)
        val symptomConstraints =
            hardStop?.let {
                evaluateInjury(
                    InjuryInput(it.region ?: BodyRegion.OTHER, symptoms = symptoms, userRestrictions = restrictions),
                    config,
                    today,
                ).constraints
            }
        val action = symptomConstraints?.let { strongest(it.actions) }
        val eventId =
            action?.let {
                injury.insertSafetyEvent(
                    SafetyEventEntity(
                        occurredAt = now,
                        localDate = today,
                        sessionId = todaySession?.id,
                        symptomsJson = SafetySymptoms.encode(symptoms),
                        region = hardStop.region,
                        action = it,
                        adviceCode = it.code,
                    ),
                )
            }

        // Lakat režim: "Imam bol / ograničenje" uvek, hard stop samo kad je regija lakat.
        val elbowReport =
            report is ProblemReport.Limitation || hardStop?.region == BodyRegion.ELBOW
        val elbow =
            if (elbowReport) {
                applyElbow(
                    ElbowRequest(
                        symptoms = symptoms,
                        rom = (report as? ProblemReport.Limitation)?.rom,
                        functionLoss = (report as? ProblemReport.Limitation)?.functionLoss,
                        safetyEventId = eventId,
                        restrictions = restrictions,
                        evidencePainLogIds = evidencePainLogIds,
                    ),
                    config,
                    configId,
                    now,
                    today,
                )
            } else {
                null
            }
        if (eventId != null && elbow != null) {
            val event = checkNotNull(injury.safetyEvent(eventId))
            injury.updateSafetyEvent(event.copy(injuryStateId = elbow.injuryStateId))
        }

        val elbowConstraints = elbow?.let { elbowConstraints(it.phases, restrictions, it.history, config, today) }
        val stopReason =
            when {
                action != null -> ReasonCode.SAFETY_STOP
                elbow?.change?.kind == ElbowChangeKind.ACTIVATED -> ReasonCode.INJURY_ACTIVATED
                else -> ReasonCode.INJURY_TIGHTENED
            }
        val stop =
            sessionSafety.stopToday(
                todaySession,
                listOfNotNull(symptomConstraints, elbowConstraints),
                SessionSafety.StopContext(stopReason, hardStop != null, key, now, today, elbow?.history.orEmpty()),
                config,
                elbowConstraints?.takeIf { elbow.change.kind != ElbowChangeKind.UNCHANGED },
            )

        val outcome =
            ReportOutcome(
                safetyEventId = eventId,
                action = action,
                elbow = elbow?.change,
                stoppedItems = stop.stoppedItems,
                sessionClosed = stop.sessionClosed,
                todaySkipped = stop.todaySkipped,
            )
        val stored =
            StoredReport(
                outcome = outcome,
                replan = elbow != null && elbow.change.kind != ElbowChangeKind.UNCHANGED,
                reason = if (elbow?.change?.kind == ElbowChangeKind.ACTIVATED) "activated" else "tightened",
            )
        val entity = if (elbow != null) AuditEntity.INJURY_STATE else AuditEntity.SAFETY_EVENT
        val entityId = elbow?.injuryStateId ?: eventId ?: 0L
        val transitionId =
            audit.insertStateTransition(
                StateTransitionEntity(
                    idempotencyKey = key,
                    command = COMMAND,
                    status = CommandStatus.APPLIED,
                    entityType = entity,
                    entityId = entityId,
                    toState = elbow?.let { InjuryStatus.ACTIVE.code },
                    reasonCode = stopReason,
                    source = ChangeSource.SAFETY,
                    resultJson = EngineJson.encodeToString(StoredReport.serializer(), stored),
                    occurredAt = now,
                ),
            )
        val logs =
            listOfNotNull(
                eventId?.let {
                    log(
                        transitionId,
                        AuditEntity.SAFETY_EVENT,
                        it,
                        "safety_event_recorded",
                        ReasonCode.SAFETY_STOP,
                        now,
                        today,
                    )
                },
                elbow?.let {
                    log(
                        transitionId,
                        AuditEntity.INJURY_STATE,
                        it.injuryStateId,
                        "injury_${it.change.kind.name.lowercase()}",
                        if (it.change.kind ==
                            ElbowChangeKind.ACTIVATED
                        ) {
                            ReasonCode.INJURY_ACTIVATED
                        } else {
                            ReasonCode.INJURY_TIGHTENED
                        },
                        now,
                        today,
                    )
                },
            )
        if (logs.isNotEmpty()) audit.insertAuditLogs(logs)
        return outcome
    }

    // endregion

    // region lakat režim

    private class ElbowRequest(
        val symptoms: List<SafetySymptom>,
        val rom: RomStatus?,
        val functionLoss: FunctionLoss?,
        val safetyEventId: Long?,
        val restrictions: List<dev.trening.engine.injury.Restriction>,
        val evidencePainLogIds: List<String>,
    )

    private class ElbowResult(
        val injuryStateId: Long,
        val phases: ElbowPhases,
        val change: ElbowChange,
        val history: List<PhaseHistoryEntry>,
    )

    /** Uključuje režim (L0/P0 ili bezbedan prenos, F7.2) ili ga pooštrava jednu fazu nazad, odmah i potvrđeno. */
    private suspend fun applyElbow(
        request: ElbowRequest,
        config: RuleConfig,
        configId: Long,
        now: Instant,
        today: LocalDate,
    ): ElbowResult {
        val active = injury.activeInjury(BodyRegion.ELBOW)
        return if (active == null) {
            activate(request, config, configId, now, today)
        } else {
            tighten(active, request, configId, now, today)
        }
    }

    private suspend fun activate(
        request: ElbowRequest,
        config: RuleConfig,
        configId: Long,
        now: Instant,
        today: LocalDate,
    ): ElbowResult {
        val previous = injury.injuryHistory(BodyRegion.ELBOW).firstOrNull()
        val history =
            previous?.let { episode ->
                injury.confirmedPhaseDecisions(episode.id).map { it.toHistoryEntry() }
            }
        val pain =
            injury.painLogsBetween(BodyRegion.ELBOW, today.minusDays(PAIN_LOOKBACK_DAYS), today).map {
                it.toEngine("day:${it.referenceDate}")
            }
        val outcome =
            evaluateInjury(
                InjuryInput(
                    region = BodyRegion.ELBOW,
                    symptoms = request.symptoms,
                    painLogs = pain,
                    phaseHistory = history.orEmpty(),
                    functionLoss = request.functionLoss,
                    rom = request.rom,
                    userRestrictions = request.restrictions,
                ),
                config,
                today,
            )
        val phases =
            ElbowPhases(
                checkNotNull(outcome.constraints.elbowPhase) { "Aktivacija bez L faze" },
                checkNotNull(outcome.constraints.dipsPhase) { "Aktivacija bez P faze" },
            )
        val id =
            injury.insertInjuryState(
                InjuryStateEntity(
                    activationSource =
                        if (request.safetyEventId != null) {
                            InjuryActivationSource.SAFETY_EVENT
                        } else {
                            InjuryActivationSource.REPORT_PROBLEM
                        },
                    previousInjuryStateId = previous?.id,
                    safetyEventId = request.safetyEventId,
                    activatedOn = today,
                    activatedAt = now,
                    currentLPhase = phases.elbow,
                    currentPPhase = phases.dips,
                    lPhaseSince = today,
                    pPhaseSince = today,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        val decisions =
            listOf(PhaseKind.L to phases.elbow.code, PhaseKind.P to phases.dips.code).map { (kind, to) ->
                decision(
                    id,
                    kind,
                    null,
                    to,
                    PhaseDecisionKind.POCETNA,
                    PhaseTrigger.ACTIVATION,
                    configId,
                    1,
                    now,
                    today,
                    request.evidencePainLogIds,
                )
            }
        decisions.forEach { injury.insertPhaseDecision(it) }
        val carried = phases.elbow != ElbowPhase.L0 || phases.dips != DipsPhase.P0
        return ElbowResult(
            injuryStateId = id,
            phases = phases,
            change =
                ElbowChange(
                    ElbowChangeKind.ACTIVATED,
                    elbow = phases.elbow,
                    dips = phases.dips,
                    carriedOver = carried,
                ),
            history = injury.confirmedPhaseDecisions(id).map { it.toHistoryEntry() },
        )
    }

    private suspend fun tighten(
        active: InjuryStateEntity,
        request: ElbowRequest,
        configId: Long,
        now: Instant,
        today: LocalDate,
    ): ElbowResult {
        val current = active.toElbowPhases()
        val target =
            ElbowPhases(
                ElbowPhase.entries[(current.elbow.ordinal - 1).coerceAtLeast(0)],
                DipsPhase.entries[(current.dips.ordinal - 1).coerceAtLeast(0)],
            )
        val hardStop = request.safetyEventId != null
        val decisionKind = if (hardStop) PhaseDecisionKind.NAZAD else PhaseDecisionKind.RUCNO
        val trigger = if (hardStop) PhaseTrigger.IMMEDIATE_REGRESSION else PhaseTrigger.USER_REQUEST
        val changes =
            listOfNotNull(
                (PhaseKind.L to (current.elbow.code to target.elbow.code)).takeIf { target.elbow != current.elbow },
                (PhaseKind.P to (current.dips.code to target.dips.code)).takeIf { target.dips != current.dips },
            )
        for ((kind, phases) in changes) {
            injury.openPhaseDecision(active.id, kind)?.let { open ->
                // Otvoren predlog iste vrste više ne važi: faza se upravo promenila.
                check(
                    injury.decidePhaseDecision(
                        open.id,
                        open.version,
                        DecisionStatus.OBSOLETE,
                        now,
                        ChangeSource.SAFETY,
                        null,
                        null,
                    ) == 1,
                )
            }
            injury.insertPhaseDecision(
                decision(
                    active.id,
                    kind,
                    phases.first,
                    phases.second,
                    decisionKind,
                    trigger,
                    configId,
                    active.version,
                    now,
                    today,
                    request.evidencePainLogIds,
                ),
            )
        }
        val resumed = active.status == InjuryStatus.PAUSED
        if (changes.isNotEmpty() || resumed) {
            val updated =
                active.copy(
                    status = if (resumed) InjuryStatus.ACTIVE else active.status,
                    currentLPhase = target.elbow,
                    currentPPhase = target.dips,
                    lPhaseSince = if (target.elbow != current.elbow) today else active.lPhaseSince,
                    pPhaseSince = if (target.dips != current.dips) today else active.pPhaseSince,
                    safetyEventId = request.safetyEventId ?: active.safetyEventId,
                    updatedAt = now,
                    version = active.version + 1,
                )
            check(injury.updateInjuryState(updated) == 1)
        }
        val kind = if (changes.isEmpty()) ElbowChangeKind.UNCHANGED else ElbowChangeKind.TIGHTENED
        return ElbowResult(
            injuryStateId = active.id,
            phases = target,
            change = ElbowChange(kind, current.elbow, current.dips, target.elbow, target.dips),
            history = injury.confirmedPhaseDecisions(active.id).map { it.toHistoryEntry() },
        )
    }

    @Suppress("LongParameterList")
    private fun decision(
        injuryStateId: Long,
        kind: PhaseKind,
        from: String?,
        to: String,
        decision: PhaseDecisionKind,
        trigger: PhaseTrigger,
        configId: Long,
        basedOn: Int,
        now: Instant,
        today: LocalDate,
        painLogIds: List<String>,
    ) = PhaseDecisionEntity(
        injuryStateId = injuryStateId,
        phaseKind = kind,
        fromPhase = from,
        toPhase = to,
        decision = decision,
        trigger = trigger,
        status = DecisionStatus.CONFIRMED,
        evidenceJson = PhaseEvidence(painLogIds = painLogIds, reason = REPORT_REASON).toJson(),
        effectiveFrom = today,
        engineVersion = ENGINE_VERSION,
        ruleConfigId = configId,
        basedOnVersion = basedOn,
        proposedAt = now,
        decidedAt = now,
        decidedBy = ChangeSource.SAFETY,
    )

    /** Ograničenja aktivnog lakat režima za današnji trening i buduće dane (bez današnjeg hard stop-a). */
    private fun elbowConstraints(
        phases: ElbowPhases,
        restrictions: List<dev.trening.engine.injury.Restriction>,
        history: List<PhaseHistoryEntry>,
        config: RuleConfig,
        today: LocalDate,
    ): SafetyConstraints =
        evaluateInjury(
            InjuryInput(
                region = BodyRegion.ELBOW,
                status = InjuryStatus.ACTIVE,
                elbowPhase = phases.elbow,
                dipsPhase = phases.dips,
                phaseHistory = history,
                userRestrictions = restrictions,
            ),
            config,
            today,
        ).constraints

    // endregion

    // region budući dani

    /**
     * Bezbednosna revizija budućih dana za poslednju prijavu koja je promenila lakat režim, ako još nije urađena.
     * Idempotentno: ključ `safety_replan:{ključ prijave}` se upisuje u istoj transakciji kao revizija.
     */
    suspend fun replanPending(
        now: Instant,
        today: LocalDate,
    ): ReplanOutcome =
        db.withTransaction {
            val report = audit.latestInjuryChange(COMMAND) ?: return@withTransaction ReplanOutcome.NotNeeded
            val stored = report.storedReport()
            if (!stored.replan) return@withTransaction ReplanOutcome.NotNeeded
            val markerKey = "$REPLAN_PREFIX${report.idempotencyKey}"
            audit.stateTransitionByKey(markerKey)?.let { marker ->
                return@withTransaction EngineStorageJson.decodeFromString(ReplanOutcome.serializer(), marker.resultJson)
            }
            val reason = if (stored.reason == "activated") ReasonCode.INJURY_ACTIVATED else ReasonCode.INJURY_TIGHTENED
            val outcome = replan(reason, now, today)
            if (outcome != ReplanOutcome.Pending) {
                audit.insertStateTransition(
                    StateTransitionEntity(
                        idempotencyKey = markerKey,
                        command = REPLAN_COMMAND,
                        status = CommandStatus.APPLIED,
                        entityType = AuditEntity.INJURY_STATE,
                        entityId = report.entityId,
                        reasonCode = reason,
                        source = ChangeSource.SAFETY,
                        resultJson = EngineJson.encodeToString(ReplanOutcome.serializer(), outcome),
                        occurredAt = now,
                    ),
                )
            }
            outcome
        }

    private suspend fun replan(
        reason: ReasonCode,
        now: Instant,
        today: LocalDate,
    ): ReplanOutcome {
        val active = injury.activeInjury(BodyRegion.ELBOW) ?: return ReplanOutcome.NotNeeded
        val cycle = db.cycleDao().activeCycle()
        if (cycle?.currentPlanVersionId == null) return ReplanOutcome.NoPlan
        val from = revisions.effectiveFrom(cycle.id, today) ?: return ReplanOutcome.NothingToRevise
        val config = effectiveConfig()
        val configId = db.profileDao().ensureRuleConfig(ruleConfigEntity(overrides(), now))
        val restrictions = db.profileDao().activeUserRestrictions(today).map { it.toRestriction() }
        val history = injury.confirmedPhaseDecisions(active.id).map { it.toHistoryEntry() }
        val constraints = elbowConstraints(active.toElbowPhases(), restrictions, history, config, today)
        val weeks = plans.currentPlanWeeks(cycle.id)
        val kinds = weeks.associate { it.weekIndex to it.weekKind }
        val trees = plans.currentPlanDayTreesFrom(cycle.id, from)
        if (trees.isEmpty()) return ReplanOutcome.NothingToRevise
        val source = plans.currentPlanDay(cycle.id, from)?.planVersionId ?: cycle.currentPlanVersionId
        val sourceVersion = plans.planVersion(source)
        val trainingMaxes = plans.trainingMaxesOfVersion(source)
        val baseline = plans.baseline(cycle.id)?.inputsJson?.let(::decodeBaselineInput)
        val weekSource =
            baseline?.let {
                val currentMaxes =
                    trainingMaxes.associate { link ->
                        val revision = checkNotNull(db.testDao().trainingMaxRevision(link.trainingMaxRevisionId))
                        link.baseCode to revision.value
                    }
                it.copy(
                    cycle = it.cycle.copy(elbowMode = true, startPhases = active.toElbowPhases()),
                    trainingMaxes = currentMaxes.ifEmpty { it.trainingMaxes },
                    safety = constraints,
                    phaseHistory = history,
                    equipment =
                        db
                            .profileDao()
                            .availableEquipment()
                            .map { item ->
                                item.kind
                            }.distinct()
                            .sortedBy { kind -> kind.code },
                )
            }
        val input =
            SafetyReplanInput(
                from = from,
                days = trees.map { it.toGeneratedDay(kinds[it.day.weekIndex] ?: WeekKind.TRENING) },
                weeks = weeks.map { it.toGeneratedWeek() },
                roles = trees.associate { it.day.date.toString() to it.day.dayRole },
                constraints = constraints,
                endDate = cycle.plannedEndDate.toString(),
                trainingWeeks = cycle.developmentWeeks,
                source = weekSource,
                phaseHistory = history,
            )
        val result = replanForSafety(input, config, today)
        if (!result.changed) return ReplanOutcome.NothingToRevise
        val draft =
            RevisionDraft(
                cycleId = cycle.id,
                plan = result.plan,
                basedOnVersion = cycle.version,
                reason = reason,
                source = ChangeSource.SAFETY,
                inputs =
                    RevisionInputs(
                        inputsJson = EngineJson.encodeToString(SafetyReplanInput.serializer(), input),
                        inputsHash = result.stamp.inputsHash,
                        templateVersion = sourceVersion?.templateVersion ?: cycle.templateVersion,
                        ruleConfigId = configId,
                    ),
                scope = AdjustmentScope.CYCLE,
                dayRoles = result.roles,
                modifications = result.modifications,
                recoveryPhaseByWeek =
                    weeks.mapNotNull { week -> week.recoveryPhaseId?.let { week.weekIndex to it } }.toMap(),
                trainingMaxes = trainingMaxes.associate { it.baseCode to it.trainingMaxRevisionId },
            )
        return when (val proposed = revisions.propose(draft, now, today)) {
            is ProposeResult.Proposed ->
                ReplanOutcome.Revised(
                    proposed.planVersionId,
                    proposed.effectiveFrom.toString(),
                )
            ProposeResult.NothingToRevise -> ReplanOutcome.NothingToRevise
            is ProposeResult.NotRevisable -> ReplanOutcome.NoPlan
            ProposeResult.Stale -> ReplanOutcome.Pending
        }
    }

    private fun decodeBaselineInput(json: String): CyclePlanInput? =
        try {
            val envelope = EngineStorageJson.parseToJsonElement(json) as? JsonObject
            envelope?.get("input")?.let { EngineStorageJson.decodeFromJsonElement(CyclePlanInput.serializer(), it) }
        } catch (_: SerializationException) {
            null
        }

    // endregion

    // region uputstvo

    /** Korisnik je video uputstvo; to nije override (stop ostaje). Vraća `false` kad događaj ne postoji. */
    suspend fun acknowledge(
        eventId: Long,
        now: Instant,
    ): Boolean =
        db.withTransaction {
            val event = injury.safetyEvent(eventId) ?: return@withTransaction false
            if (event.acknowledgedAt == null) injury.updateSafetyEvent(event.copy(acknowledgedAt = now))
            true
        }

    /**
     * "Simptomi su prošli": rešava događaj najranije narednog dana (istog dana nema načina da se stop zaobiđe,
     * AT11). Lakat režim i njegova ograničenja ostaju. Vraća `false` kad rešavanje nije dozvoljeno.
     */
    suspend fun resolve(
        eventId: Long,
        now: Instant,
        today: LocalDate,
    ): Boolean =
        db.withTransaction {
            val event = injury.safetyEvent(eventId) ?: return@withTransaction false
            if (event.resolvedAt != null) return@withTransaction true
            if (!event.localDate.isBefore(today)) return@withTransaction false
            injury.updateSafetyEvent(event.copy(resolvedAt = now, acknowledgedAt = event.acknowledgedAt ?: now))
            audit.insertAuditLog(
                log(
                    null,
                    AuditEntity.SAFETY_EVENT,
                    event.id,
                    "safety_event_resolved",
                    null,
                    now,
                    today,
                    ChangeSource.USER,
                ),
            )
            true
        }

    // endregion

    private suspend fun overrides(): RuleOverrides =
        runCatching {
            db
                .profileDao()
                .trainingProfile()
                ?.toProfile()
                ?.ruleOverrides
        }.getOrNull() ?: RuleOverrides.NONE

    private suspend fun effectiveConfig(): RuleConfig =
        runCatching { overrides().applyTo(dev.trening.engine.rules.RuleConfigs.current) }
            .getOrDefault(dev.trening.engine.rules.RuleConfigs.current)

    @Suppress("LongParameterList")
    private fun log(
        transitionId: Long?,
        entity: AuditEntity,
        id: Long,
        event: String,
        reason: ReasonCode?,
        now: Instant,
        today: LocalDate,
        source: ChangeSource = ChangeSource.SAFETY,
    ) = AuditLogEntity(
        stateTransitionId = transitionId,
        entityType = entity,
        entityId = id,
        event = event,
        reasonCode = reason,
        source = source,
        detailsJson = AuditDetails.EMPTY.json,
        engineVersion = ENGINE_VERSION,
        occurredAt = now,
        localDate = today,
    )

    @kotlinx.serialization.Serializable
    private data class StoredReport(
        val outcome: ReportOutcome,
        val replan: Boolean,
        val reason: String,
    )

    private fun StateTransitionEntity.storedReport(): StoredReport =
        EngineStorageJson.decodeFromString(StoredReport.serializer(), resultJson)

    private fun StateTransitionEntity.toStoredOutcome(): ReportOutcome = storedReport().outcome

    private fun SafetyEventEntity.toView(today: LocalDate) =
        SafetyEventView(
            id = id,
            localDate = localDate,
            symptoms = symptoms(),
            region = region,
            action = action,
            acknowledged = acknowledgedAt != null,
            canResolve = localDate.isBefore(today),
        )

    companion object {
        const val COMMAND = "ReportProblem"
        private const val REPLAN_COMMAND = "InjuryState.safetyReplan"
        private const val REPLAN_PREFIX = "safety_replan:"
        private const val REPORT_REASON = "report_problem"

        /** Svež bol za bezbedan prenos faze (F7.2: trening pre 1-2 dana). */
        private const val PAIN_LOOKBACK_DAYS = 3L
        private val ACTION_ORDER =
            listOf(
                SafetyAction.URGENT_CARE,
                SafetyAction.STOP_SESSION,
                SafetyAction.STOP_AFFECTED,
                SafetyAction.SEEK_ASSESSMENT,
            )

        /** Najstroža akcija (jedna kolona `safety_event.action`); svaki simptom ima bar jednu (D148). */
        internal fun strongest(actions: List<SafetyAction>): SafetyAction? = ACTION_ORDER.firstOrNull { it in actions }
    }
}

/** Test: simulira pad procesa usred prijave (pre commit-a lokalnog stopa, ili posle njega a pre preračuna). */
internal class ReportFaults(
    val beforeLocalCommit: () -> Unit = {},
    val beforeReplan: () -> Unit = {},
)
