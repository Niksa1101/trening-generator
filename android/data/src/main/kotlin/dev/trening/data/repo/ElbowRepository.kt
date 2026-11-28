package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.data.db.entity.PainLogEntity
import dev.trening.data.db.entity.PhaseDecisionEntity
import dev.trening.data.db.entity.PlanVersionEntity
import dev.trening.data.db.mapper.PhaseEvidence
import dev.trening.data.db.mapper.toDecisionEntity
import dev.trening.data.db.mapper.toElbowPhases
import dev.trening.data.db.mapper.toGeneratedDay
import dev.trening.data.db.mapper.toGeneratedWeek
import dev.trening.data.db.mapper.toProposal
import dev.trening.data.revision.ProposeResult
import dev.trening.data.revision.RevisionCause
import dev.trening.data.revision.RevisionDecision
import dev.trening.data.revision.RevisionDraft
import dev.trening.data.revision.RevisionInputs
import dev.trening.data.tx.StaleStateException
import dev.trening.data.tx.TransitionCommand
import dev.trening.data.tx.TransitionKeys
import dev.trening.data.tx.TransitionRunner
import dev.trening.data.tx.VersionedState
import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.elbow.PhaseProposal
import dev.trening.engine.elbow.ProjectionWeek
import dev.trening.engine.injury.ElbowExitCheck
import dev.trening.engine.injury.PhaseRevisionInput
import dev.trening.engine.injury.elbowExitCheck
import dev.trening.engine.injury.evaluateInjury
import dev.trening.engine.injury.revisePlanForPhases
import dev.trening.engine.model.AdjustmentScope
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.PhaseTrigger
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.fromCode
import dev.trening.engine.state.Event
import dev.trening.engine.state.Events
import dev.trening.engine.state.GuardContext
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.LocalDate

/**
 * Bol log lakta, ekran Lakat i odluke o L/P fazi (T080, PRD F7.7-F7.11, F17, DB 3.7, 5.5 korak 4).
 *
 * - [save]: upsert četiri unosa po prirodnom ključu, pa [evaluate]; neuspeh procene ne poništava unos.
 *   Značajan gubitak funkcije za današnji ili jučerašnji trening pre procene ide kroz hard stop "Prijavi problem"
 *   (D229); njegova greška se prosleđuje, a ponovljen unos je bezbedan. Posle rešenog stopa nov unos pravi nov (D231).
 * - [evaluate]: `evaluateInjury` (T038). Nazad se primenjuje odmah (bezbednosna revizija, T059 safety put);
 *   napred i ponovi postaju `phase_decision` predlog sa revizijom plana koja čeka jednu potvrdu.
 * - [confirm] / [reject]: predlog bez otvorene revizije (nema plana); sa revizijom ide list "Potvrdi promenu".
 * - [turnOff]: isključivanje režima uz jednu potvrdu i ispunjene kriterijume.
 *
 * Nema sata: `now` i `today` daje pozivalac. Zdravstvene vrednosti se ne loguju.
 */
class ElbowRepository internal constructor(
    private val db: TreningDatabase,
    private val revisions: PlanRevisionRepository,
    private val explainer: PhaseExplainer,
    private val reports: ReportProblemRepository,
) {
    constructor(
        db: TreningDatabase,
        revisions: PlanRevisionRepository,
        explainer: PhaseExplainer,
    ) : this(db, revisions, explainer, ReportProblemRepository(db, revisions, ReportFaults()))

    private val injury get() = db.injuryDao()
    private val sessions get() = db.sessionDao()
    private val plans get() = db.planDao()
    private val evidence = ElbowEvidence(db)
    private val runner = TransitionRunner(db)
    private val sessionSafety = SessionSafety(db)

    // region čitanje

    suspend fun overview(today: LocalDate): ElbowOverview =
        db.withTransaction {
            val state = injury.activeInjury(BodyRegion.ELBOW)
            if (state == null) {
                ElbowOverview(today, null, emptyList(), emptyList(), emptyList(), emptyList(), null)
            } else {
                val context = evidence.context(state, today)
                val outcome = runCatching { evaluateInjury(context.input, context.config, today) }.getOrNull()
                val exit = runCatching { elbowExitCheck(context.input, context.config, today) }.getOrNull()
                val decisions = injury.phaseDecisionsOfInjury(state.id)
                ElbowOverview(
                    today = today,
                    episode = state.toEpisode(),
                    history =
                        decisions
                            .filter { it.status == DecisionStatus.CONFIRMED }
                            .sortedWith(
                                compareByDescending<PhaseDecisionEntity> { it.decidedAt }.thenByDescending { it.id },
                            ).map { it.toHistoryRow() },
                    proposals = decisions.filter { it.status == DecisionStatus.PROPOSED }.map { it.toOpen() },
                    pending = pending(today),
                    missing = outcome?.missingEvidence.orEmpty(),
                    exit = exit,
                    blockingPlanVersionId = openForeignRevision()?.id,
                )
            }
        }

    /** Unosi koji se čekaju: jutarnji za trening juče/prekjuče (D101 pravilo 6), posle treninga za danas/juče. */
    private suspend fun pending(today: LocalDate): List<PendingPainLog> {
        val out = mutableListOf<PendingPainLog>()
        for (offset in PENDING_DAYS downTo 0) {
            val date = today.minusDays(offset)
            val session = sessions.sessionOn(date) ?: continue
            if (session.status !in ElbowEvidence.FINISHED) continue
            val logs = injury.painLogsForDate(date).filter { it.region == BodyRegion.ELBOW }
            if (offset <= 1 && logs.none { it.moment == PainMoment.TOKOM }) {
                out += PendingPainLog(date, PainMoment.TOKOM)
            }
            if (offset >= 1 && logs.none { it.moment == PainMoment.SUTRADAN }) {
                out += PendingPainLog(date, PainMoment.SUTRADAN)
            }
        }
        // Jutarnji unos je glavna akcija (AT12), pa ide prvi.
        return out.sortedWith(compareBy({ it.moment != PainMoment.SUTRADAN }, { it.date }))
    }

    suspend fun setup(
        date: LocalDate,
        moment: PainMoment,
        today: LocalDate,
    ): PainEntrySetup =
        db.withTransaction {
            val logs =
                injury
                    .painLogsForDate(date)
                    .filter {
                        it.region == BodyRegion.ELBOW && it.moment == moment && it.location != PainLocation.OPSTE
                    }
            val session = sessions.sessionOn(date)
            val exercises =
                session
                    ?.let { sessions.snapshotOfSession(it.id) }
                    ?.blocks
                    .orEmpty()
                    .flatMap { block -> block.items.mapNotNull { fromCode<ExerciseCode>(it.exerciseCode) } }
                    .distinct()
            PainEntrySetup(
                date = date,
                moment = moment,
                notAllowed = notAllowed(date, moment, today),
                saved = logs.toEntry(date, moment),
                exercises = exercises,
                trained = session?.status in ElbowEvidence.FINISHED,
                lossStopsWork = lossIsFresh(date, today),
            )
        }

    private suspend fun notAllowed(
        date: LocalDate,
        moment: PainMoment,
        today: LocalDate,
    ): PainNotAllowed? =
        when {
            injury.activeInjury(BodyRegion.ELBOW) == null -> PainNotAllowed.NO_ELBOW_MODE
            moment != PainMoment.TOKOM && moment != PainMoment.SUTRADAN -> PainNotAllowed.WRONG_MOMENT
            date.isAfter(today) || date.isBefore(today.minusDays(MAX_PAST_DAYS)) -> PainNotAllowed.OUT_OF_RANGE
            moment == PainMoment.SUTRADAN && !date.isBefore(today) -> PainNotAllowed.MORNING_TOO_EARLY
            else -> null
        }

    // endregion

    // region upis bola

    suspend fun save(
        entry: PainEntry,
        now: Instant,
        today: LocalDate,
    ): PainSaveOutcome {
        require(entry.scores.keys == PainCellKey.ALL.toSet()) { "Unos bola traži sve četiri ćelije" }
        require(entry.scores.values.all { it in 0..MAX_SCORE }) { "Bol mora biti 0-10" }
        require((entry.note?.length ?: 0) <= MAX_NOTE) { "Beleška je predugačka" }
        var injuryId = 0L
        var logIds = emptyList<String>()
        val rejected =
            db.withTransaction {
                notAllowed(entry.date, entry.moment, today)?.also { return@withTransaction it }
                val state = checkNotNull(injury.activeInjury(BodyRegion.ELBOW))
                val sessionId = sessions.sessionOn(entry.date)?.id
                for (cell in PainCellKey.ALL) {
                    injury.upsertPainLogByKey(
                        referenceDate = entry.date,
                        moment = entry.moment,
                        region = BodyRegion.ELBOW,
                        side = cell.side,
                        location = cell.location,
                        score = checkNotNull(entry.scores[cell]),
                        rom = entry.rom,
                        functionLoss = entry.functionLoss,
                        sessionId = sessionId,
                        readinessLogId = null,
                        injuryStateId = state.id,
                        exerciseCode = entry.exercise?.code,
                        note = entry.note?.trim()?.ifEmpty { null },
                        now = now,
                    )
                }
                injuryId = state.id
                logIds =
                    injury
                        .painLogsForDate(entry.date)
                        .filter {
                            it.region == BodyRegion.ELBOW && it.moment == entry.moment &&
                                it.location != PainLocation.OPSTE
                        }.map { it.id.toString() }
                null
            }
        if (rejected != null) return PainSaveOutcome.NotAllowed(rejected)
        // Stop ide pre procene: njegovi dokazi troše trening, pa ga pravilo bola ne vraća drugi put.
        val stop =
            if (stopsWork(entry, today)) {
                reports.report(
                    report = ProblemReport.HardStop(setOf(SafetySymptom.SUDDEN_WEAKNESS), BodyRegion.ELBOW),
                    key = reports.nextKey("pain_function:$injuryId:${entry.date}"),
                    now = now,
                    today = today,
                    evidencePainLogIds = logIds,
                )
            } else {
                null
            }
        return PainSaveOutcome.Saved(evaluate(now, today), stop)
    }

    /** Značajan gubitak funkcije (PRD F17) zaustavlja rad dok je svež. */
    private fun stopsWork(
        entry: PainEntry,
        today: LocalDate,
    ): Boolean = entry.functionLoss == FunctionLoss.SIGNIFICANT && lossIsFresh(entry.date, today)

    /** Trening danas ili juče; stariji unos je istorija. */
    private fun lossIsFresh(
        date: LocalDate,
        today: LocalDate,
    ): Boolean = !date.isBefore(today.minusDays(1))

    // endregion

    // region procena i odluke

    /** Procena faze posle unosa; greška ne poništava unos (vraća `failed`). */
    suspend fun evaluate(
        now: Instant,
        today: LocalDate,
    ): PhaseEvaluation =
        try {
            db.withTransaction { evaluateInTransaction(now, today) }
        } catch (stale: StaleStateException) {
            PhaseEvaluation(failed = true)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: IllegalStateException) {
            PhaseEvaluation(failed = true)
        } catch (failure: IllegalArgumentException) {
            PhaseEvaluation(failed = true)
        } catch (failure: EngineException) {
            PhaseEvaluation(failed = true)
        }

    private suspend fun evaluateInTransaction(
        now: Instant,
        today: LocalDate,
    ): PhaseEvaluation {
        val state = injury.activeInjury(BodyRegion.ELBOW) ?: return PhaseEvaluation()
        // Pauza i procena ne menjaju faze sami (F17: pri nesigurnosti ostaje konzervativna faza).
        if (state.status != InjuryStatus.ACTIVE) return PhaseEvaluation()
        val context = evidence.context(state, today)
        val outcome = evaluateInjury(context.input, context.config, today)
        val ruleConfigId = evidence.ruleConfigId(context.overrides, now)
        val decisions = injury.phaseDecisionsOfInjury(state.id)
        val regressions = outcome.proposals.filter { it.decision == PhaseDecisionKind.NAZAD }
        val regressed = regressions.map { it.kind }
        val proposed = mutableListOf<PhaseKind>()
        if (regressions.isNotEmpty()) regress(regressions, ruleConfigId, now, today, context)
        val morningMissing = evidence.recentMorningMissing(today)
        for (proposal in outcome.proposals.filter { it.decision != PhaseDecisionKind.NAZAD }) {
            if (proposal.kind in regressed ||
                (proposal.decision == PhaseDecisionKind.NAPRED && morningMissing)
            ) {
                continue
            }
            if (propose(proposal, decisions, ruleConfigId, now, today)) proposed += proposal.kind
        }
        if (proposed.isNotEmpty()) attachRevision(now, today, context)
        return PhaseEvaluation(regressed, proposed, outcome.missingEvidence)
    }

    /** Nazad: odmah, bez potvrde (F7.8, F17). Revizija plana ide bezbednosnim putem T059; bez plana samo faza. */
    private suspend fun regress(
        proposals: List<PhaseProposal>,
        ruleConfigId: Long,
        now: Instant,
        today: LocalDate,
        context: ElbowContext,
    ) {
        val reason = ReasonCode.PHASE_IMMEDIATE_REGRESSION
        val ids = proposals.map { insertRegression(it, ruleConfigId, now, today, context.injury.id) }
        val explanation = proposals.joinToString("\n") { explainer.explain(it, today) }
        val revised = revise(ids, ChangeSource.SAFETY, reason, explanation, now, today, context)
        if (!revised) {
            for (id in ids) {
                val decision = checkNotNull(injury.phaseDecision(id))
                val result = decide(decision, Events.Proposal.CONFIRM, ChangeSource.SAFETY, now, today)
                check(result.status == CommandStatus.APPLIED)
            }
        }
        val updated = checkNotNull(injury.injuryState(context.injury.id))
        val history = evidence.history(updated.id)
        val constraints =
            evaluateInjury(
                context.input.copy(
                    elbowPhase = updated.currentLPhase,
                    dipsPhase = updated.currentPPhase,
                    phaseHistory = history,
                    symptoms = emptyList(),
                    painLogs = emptyList(),
                    phaseChecks = emptyList(),
                ),
                context.config,
                today,
            ).constraints
        sessionSafety.stopToday(
            sessions.sessionOn(today),
            listOf(constraints),
            SessionSafety.StopContext(reason, false, "elbow_regression:${ids.first()}", now, today, history),
            context.config,
            constraints,
        )
    }

    private suspend fun insertRegression(
        proposal: PhaseProposal,
        ruleConfigId: Long,
        now: Instant,
        today: LocalDate,
        injuryId: Long,
    ): Long {
        val state = checkNotNull(injury.injuryState(injuryId))
        closeOpen(state.id, proposal.kind, now)
        return injury.insertPhaseDecision(
            proposal
                .toDecisionEntity(
                    injuryStateId = state.id,
                    ruleConfigId = ruleConfigId,
                    engineVersion = ENGINE_VERSION,
                    basedOnVersion = state.version,
                    proposedAt = now,
                    trigger = PhaseTrigger.IMMEDIATE_REGRESSION,
                    explanation = explainer.explain(proposal, today).take(MAX_EXPLANATION),
                    completeness = COMPLETENESS_PAIN,
                    reason = ReasonCode.PHASE_IMMEDIATE_REGRESSION.code,
                ).copy(effectiveFrom = today),
        )
    }

    /** Napred ili ponovi: predlog sa jednom potvrdom; isti već odlučen dokaz ne pravi isti predlog ponovo. */
    private suspend fun propose(
        proposal: PhaseProposal,
        decisions: List<PhaseDecisionEntity>,
        ruleConfigId: Long,
        now: Instant,
        today: LocalDate,
    ): Boolean {
        val same =
            decisions.filter {
                it.phaseKind == proposal.kind && it.decision == proposal.decision && it.toPhase == proposal.to
            }
        if (same.any { it.status == DecisionStatus.PROPOSED }) return false
        val decided =
            same.filter { it.status == DecisionStatus.CONFIRMED || it.status == DecisionStatus.REJECTED }
        if (decided.any { PhaseEvidence.fromJson(it.evidenceJson).painLogIds.containsAll(proposal.evidence) }) {
            return false
        }
        val state = checkNotNull(injury.activeInjury(BodyRegion.ELBOW))
        closeOpen(state.id, proposal.kind, now)
        injury.insertPhaseDecision(
            proposal.toDecisionEntity(
                injuryStateId = state.id,
                ruleConfigId = ruleConfigId,
                engineVersion = ENGINE_VERSION,
                basedOnVersion = state.version,
                proposedAt = now,
                trigger = PhaseTrigger.PAIN_RULE,
                explanation = explainer.explain(proposal, today).take(MAX_EXPLANATION),
                completeness = COMPLETENESS_FULL,
                reason =
                    if (proposal.decision ==
                        PhaseDecisionKind.NAPRED
                    ) {
                        ReasonCode.PHASE_FORWARD.code
                    } else {
                        ReasonCode.PHASE_REPEAT.code
                    },
            ),
        )
        return true
    }

    /** Jedna revizija plana nosi sve otvorene predloge epizode (L i P), pa ih potvrđuje jedna potvrda. */
    private suspend fun attachRevision(
        now: Instant,
        today: LocalDate,
        context: ElbowContext,
    ) {
        val state = checkNotNull(injury.activeInjury(BodyRegion.ELBOW))
        val open = injury.openPhaseDecisions(state.id)
        if (open.isEmpty()) return
        val forward = open.any { it.decision == PhaseDecisionKind.NAPRED }
        val explanation = open.mapNotNull { it.explanation }.joinToString(" ")
        revise(
            open.map { it.id },
            ChangeSource.ENGINE,
            if (forward) ReasonCode.PHASE_FORWARD else ReasonCode.PHASE_REPEAT,
            explanation,
            now,
            today,
            context,
        )
    }

    /** Prethodni otvoren predlog iste vrste postaje `obsolete` (najviše jedan otvoren po vrsti, DB 3.7). */
    private suspend fun closeOpen(
        injuryStateId: Long,
        kind: PhaseKind,
        now: Instant,
    ) {
        val open = injury.openPhaseDecision(injuryStateId, kind) ?: return
        check(
            injury.decidePhaseDecision(
                open.id,
                open.version,
                DecisionStatus.OBSOLETE,
                now,
                ChangeSource.SYSTEM,
                null,
                null,
            ) ==
                1,
        )
    }

    /**
     * Revizija sačuvanog plana od `effective_from` (T059) sa novim fazama: `revisePlanForPhases` pooštrava dane po
     * fazi. Vraća `false` kad revizija ne može (nema ciklusa ili plana, drugi predlog plana čeka, zastarelo).
     */
    @Suppress("LongParameterList")
    private suspend fun revise(
        decisionIds: List<Long>,
        source: ChangeSource,
        reason: ReasonCode,
        explanation: String,
        now: Instant,
        today: LocalDate,
        context: ElbowContext,
    ): Boolean {
        val cycle = db.cycleDao().activeCycle() ?: return false
        val baseline = cycle.currentPlanVersionId?.let { plans.planVersion(it) } ?: return false
        // Tuđi otvoren predlog (npr. reaktivni deload) se ne gazi; bezbednosno vraćanje faze ima prednost.
        if (source != ChangeSource.SAFETY && openForeignRevision() != null) return false
        val from = revisions.effectiveFrom(cycle.id, today) ?: return false
        val decisions = decisionIds.mapNotNull { injury.phaseDecision(it) }
        val history = evidence.history(context.injury.id) + decisions.map { it.historyEntry(it.effectiveFrom ?: from) }
        val weeks = plans.currentPlanWeeks(cycle.id)
        val weekKinds = weeks.associate { it.weekIndex to it.weekKind }
        val trees = plans.currentPlanDayTreesFrom(cycle.id, from)
        if (trees.isEmpty()) return false
        val input =
            PhaseRevisionInput(
                from = from,
                days = trees.map { it.toGeneratedDay(weekKinds[it.day.weekIndex] ?: WeekKind.TRENING) },
                calendar = weeks.map { ProjectionWeek(it.startDate.toString(), it.weekKind) },
                history = history,
                decisionIds = decisionIds,
            )
        val plan = revisePlanForPhases(input, context.config)
        val roles =
            trees.associate { it.day.date.toString() to it.day.dayRole } +
                plan.restDates.associateWith { TrainingDayRole.REST }
        val draft =
            RevisionDraft(
                cycleId = cycle.id,
                plan =
                    GeneratedPlan(
                        engineVersion = ENGINE_VERSION,
                        inputsHash = plan.stamp.inputsHash,
                        days = plan.days,
                        endDate = cycle.plannedEndDate.toString(),
                        trainingWeeks = cycle.developmentWeeks,
                        weeks = weeks.map { it.toGeneratedWeek() },
                    ),
                basedOnVersion = cycle.version,
                reason = reason,
                source = source,
                inputs =
                    RevisionInputs(
                        inputsJson = EngineJson.encodeToString(PhaseRevisionInput.serializer(), input),
                        inputsHash = plan.stamp.inputsHash,
                        templateVersion = baseline.templateVersion,
                        ruleConfigId = baseline.ruleConfigId,
                    ),
                scope = AdjustmentScope.CYCLE,
                explanation = explanation.take(MAX_EXPLANATION),
                dayRoles = roles,
                modifications = plan.modifications,
                trainingMaxes =
                    plans.trainingMaxesOfVersion(baseline.id).associate {
                        it.baseCode to
                            it.trainingMaxRevisionId
                    },
                recoveryPhaseByWeek =
                    weeks
                        .mapNotNull { week ->
                            week.recoveryPhaseId?.let { week.weekIndex to it }
                        }.toMap(),
                causes = decisionIds.map { RevisionCause.Phase(it) },
            )
        val result = revisions.propose(draft, now, today)
        if (source == ChangeSource.SAFETY && result !is ProposeResult.NotRevisable) {
            check(result is ProposeResult.Proposed && result.status == DecisionStatus.CONFIRMED)
        }
        return result is ProposeResult.Proposed
    }

    private suspend fun openForeignRevision(): PlanVersionEntity? {
        val cycle = db.cycleDao().activeCycle() ?: return null
        val open = plans.openProposal(cycle.id) ?: return null
        return open.takeIf { injury.phaseDecisionsOfPlan(it.id).isEmpty() }
    }

    /** Potvrda predloga faze: aktivni plan se revidira u istoj transakciji. */
    suspend fun confirm(
        decisionId: Long,
        expectedVersion: Int,
        now: Instant,
        today: LocalDate,
    ): PhaseDecisionResult = decideByUser(decisionId, expectedVersion, Events.Proposal.CONFIRM, now, today)

    /** Odbijanje predloga; sa otvorenom revizijom odbija i nju (T059: jedna odluka, F22.2). */
    suspend fun reject(
        decisionId: Long,
        expectedVersion: Int,
        now: Instant,
        today: LocalDate,
    ): PhaseDecisionResult = decideByUser(decisionId, expectedVersion, Events.Proposal.REJECT, now, today)

    private suspend fun decideByUser(
        decisionId: Long,
        expectedVersion: Int,
        event: Event,
        now: Instant,
        today: LocalDate,
    ): PhaseDecisionResult =
        try {
            db.withTransaction {
                val decision = injury.phaseDecision(decisionId) ?: return@withTransaction PhaseDecisionResult.Missing
                if (decision.version != expectedVersion || decision.status != DecisionStatus.PROPOSED) {
                    return@withTransaction PhaseDecisionResult.Stale
                }
                val previousPlan = openRevisionOf(decision)
                if (previousPlan != null) {
                    return@withTransaction decideRevision(previousPlan, event, now, today)
                }
                if (event == Events.Proposal.CONFIRM && !evidence.proposalStillEligible(decision, today)) {
                    closeOpen(decision.injuryStateId, decision.phaseKind, now)
                    return@withTransaction PhaseDecisionResult.Stale
                }
                if (event == Events.Proposal.CONFIRM && hasFuturePlan(today)) {
                    val state = injury.injuryState(decision.injuryStateId)
                    if (state?.status != InjuryStatus.ACTIVE || state.version != decision.basedOnVersion) {
                        return@withTransaction PhaseDecisionResult.Stale
                    }
                    attachRevision(now, today, evidence.context(state, today))
                    val revision = injury.phaseDecision(decisionId)?.let { openRevisionOf(it) }
                    return@withTransaction if (revision != null) {
                        decideRevision(revision, event, now, today)
                    } else {
                        PhaseDecisionResult.Stale
                    }
                }
                val stored = decide(decision, event, ChangeSource.USER, now, today)
                if (stored.status == CommandStatus.APPLIED) PhaseDecisionResult.Applied else PhaseDecisionResult.Stale
            }
        } catch (_: StaleStateException) {
            PhaseDecisionResult.Stale
        }

    private suspend fun hasFuturePlan(today: LocalDate): Boolean {
        val cycle = db.cycleDao().activeCycle() ?: return false
        return cycle.currentPlanVersionId != null && revisions.effectiveFrom(cycle.id, today) != null
    }

    private suspend fun openRevisionOf(decision: PhaseDecisionEntity): PlanVersionEntity? =
        decision.planVersionId?.let { plans.planVersion(it) }?.takeIf { it.status == DecisionStatus.PROPOSED }

    private suspend fun decideRevision(
        version: PlanVersionEntity,
        event: Event,
        now: Instant,
        today: LocalDate,
    ): PhaseDecisionResult {
        val result =
            if (event == Events.Proposal.CONFIRM) {
                revisions.confirm(version.id, version.version, now, today)
            } else {
                revisions.reject(version.id, version.version, now, today)
            }
        return when (result) {
            is RevisionDecision.Applied -> PhaseDecisionResult.Applied
            RevisionDecision.Missing -> PhaseDecisionResult.Missing
            else -> PhaseDecisionResult.Stale
        }
    }

    /** Prelaz predloga kroz tabelu stanja (T023) sa ključem `confirm|reject:phase_decision:{id}:v{version}`. */
    private suspend fun decide(
        decision: PhaseDecisionEntity,
        event: Event,
        by: ChangeSource,
        now: Instant,
        today: LocalDate,
    ) = runner.run(
        command =
            TransitionCommand(
                idempotencyKey =
                    if (event == Events.Proposal.CONFIRM) {
                        TransitionKeys.confirm(Machine.PHASE_DECISION, decision.id, decision.version)
                    } else {
                        TransitionKeys.reject(Machine.PHASE_DECISION, decision.id, decision.version)
                    },
                name = "PhaseDecision.${event.code}",
                machine = Machine.PHASE_DECISION,
                entityId = decision.id,
                expectedVersion = decision.version,
                event = event,
                source = by,
                occurredAt = now,
                localDate = today,
            ),
        load = {
            injury.phaseDecision(decision.id)?.let { VersionedState(State(it.status.code), it.version) }
        },
        update = { to, version ->
            val status = checkNotNull(fromCode<DecisionStatus>(to.code))
            val from = if (event == Events.Proposal.CONFIRM) today else null
            injury.decidePhaseDecision(decision.id, version, status, now, by, null, from)
        },
        guards = {
            val state = injury.injuryState(decision.injuryStateId)
            val samePhase =
                when (decision.phaseKind) {
                    PhaseKind.L -> state?.currentLPhase?.code == decision.fromPhase
                    PhaseKind.P -> state?.currentPPhase?.code == decision.fromPhase
                }
            val immediate = by == ChangeSource.SAFETY && decision.decision == PhaseDecisionKind.NAZAD
            GuardContext(basedOnCurrent = state?.version == decision.basedOnVersion || (immediate && samePhase))
        },
        effects = {
            if (event == Events.Proposal.CONFIRM) ElbowPhaseCache.apply(db, decision.id, now)
            emptyList()
        },
    )

    // endregion

    // region isključivanje

    /** Isključivanje lakat režima (jedna potvrda, ispunjeni kriterijumi, F7.1, D7). */
    suspend fun turnOff(
        expectedVersion: Int,
        now: Instant,
        today: LocalDate,
    ): TurnOffResult =
        try {
            db.withTransaction { turnOffInTransaction(expectedVersion, now, today) }
        } catch (_: StaleStateException) {
            TurnOffResult.Stale
        }

    private suspend fun turnOffInTransaction(
        expectedVersion: Int,
        now: Instant,
        today: LocalDate,
    ): TurnOffResult {
        val overview = overview(today)
        val episode = overview.episode ?: return TurnOffResult.Stale
        if (episode.version != expectedVersion) return TurnOffResult.Stale
        if (!overview.canTurnOff) return TurnOffResult.NotAllowed
        val stored =
            runner.run(
                command =
                    TransitionCommand(
                        idempotencyKey = TransitionKeys.resolveInjury(episode.id, episode.version),
                        name = "InjuryState.resolve",
                        machine = Machine.INJURY_STATE,
                        entityId = episode.id,
                        expectedVersion = episode.version,
                        event = Events.Injury.RESOLVE,
                        source = ChangeSource.USER,
                        occurredAt = now,
                        localDate = today,
                    ),
                load = {
                    injury.injuryState(episode.id)?.let { VersionedState(State(it.status.code), it.version) }
                },
                update = { _, version -> injury.resolveInjuryState(episode.id, version, today, now) },
                guards = { GuardContext(userConfirmed = true, criteriaMet = true) },
            )
        return if (stored.status == CommandStatus.APPLIED) TurnOffResult.Done else TurnOffResult.NotAllowed
    }

    /** Samo kriterijumi (bez upisa), za test i prikaz. */
    suspend fun exitCheck(today: LocalDate): ElbowExitCheck? = overview(today).exit

    // endregion

    private fun InjuryStateEntity.toEpisode(): ElbowEpisode {
        val phases = toElbowPhases()
        return ElbowEpisode(id, version, status, activatedOn, phases.elbow, phases.dips, lPhaseSince, pPhaseSince)
    }

    private fun PhaseDecisionEntity.toHistoryRow(): PhaseHistoryRow =
        PhaseHistoryRow(
            date = effectiveFrom ?: LocalDate.ofInstant(decidedAt ?: proposedAt, java.time.ZoneOffset.UTC),
            kind = phaseKind,
            from = fromPhase,
            to = toPhase,
            decision = decision,
            trigger = trigger,
        )

    private suspend fun PhaseDecisionEntity.toOpen(): OpenPhaseProposal {
        val plan = planVersionId?.let { plans.planVersion(it) }?.takeIf { it.status == DecisionStatus.PROPOSED }
        return OpenPhaseProposal(
            id = id,
            version = version,
            kind = phaseKind,
            from = fromPhase,
            to = toPhase,
            decision = decision,
            proposal = runCatching { toProposal() }.getOrNull(),
            explanation = explanation,
            planVersionId = plan?.id,
        )
    }

    private fun PhaseDecisionEntity.historyEntry(from: LocalDate): PhaseHistoryEntry =
        when (phaseKind) {
            PhaseKind.L -> PhaseHistoryEntry.Elbow(ElbowEvidence.elbowPhase(toPhase), from.toString())
            PhaseKind.P -> PhaseHistoryEntry.Dips(ElbowEvidence.dipsPhase(toPhase), from.toString())
        }

    private fun List<PainLogEntity>.toEntry(
        date: LocalDate,
        moment: PainMoment,
    ): PainEntry? {
        val scores = mutableMapOf<PainCellKey, Int>()
        for (cell in PainCellKey.ALL) {
            val score = firstOrNull { it.side == cell.side && it.location == cell.location }?.score ?: return null
            scores[cell] = score
        }
        return PainEntry(
            date = date,
            moment = moment,
            scores = scores,
            rom = firstNotNullOfOrNull { it.rom },
            functionLoss = firstNotNullOfOrNull { it.functionLoss },
            exercise = firstNotNullOfOrNull { log -> log.exerciseCode?.let { fromCode<ExerciseCode>(it) } },
            note = firstNotNullOfOrNull { it.note },
        )
    }

    private companion object {
        const val MAX_SCORE = 10
        const val MAX_NOTE = 1000
        const val MAX_EXPLANATION = 600
        const val MAX_PAST_DAYS = 7L
        const val PENDING_DAYS = 2L
        const val COMPLETENESS_PAIN = "pain"
        const val COMPLETENESS_FULL = "full"
    }
}

/** DB 3.7 invarijanta: `current_*_phase` = `to_phase` poslednje potvrđene odluke, u istoj transakciji. */
internal object ElbowPhaseCache {
    suspend fun apply(
        db: TreningDatabase,
        decisionId: Long,
        now: Instant,
    ) {
        val dao = db.injuryDao()
        val decision = dao.phaseDecision(decisionId) ?: return
        if (decision.status != DecisionStatus.CONFIRMED) return
        val since = decision.effectiveFrom ?: return
        val changed =
            when (decision.phaseKind) {
                PhaseKind.L ->
                    dao.applyElbowPhase(
                        decision.injuryStateId,
                        ElbowEvidence.elbowPhase(decision.toPhase),
                        since,
                        now,
                    )
                PhaseKind.P ->
                    dao.applyDipsPhase(
                        decision.injuryStateId,
                        ElbowEvidence.dipsPhase(decision.toPhase),
                        since,
                        now,
                    )
            }
        check(changed == 1) { "Epizoda odluke ne postoji" }
    }
}
