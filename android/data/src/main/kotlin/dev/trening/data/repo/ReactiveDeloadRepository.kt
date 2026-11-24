package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.entity.RecoveryPhaseEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.mapper.toGeneratedDay
import dev.trening.data.db.mapper.toGeneratedWeek
import dev.trening.data.db.mapper.toProfile
import dev.trening.data.db.relation.PlanDayWithBlocks
import dev.trening.data.revision.ProposeResult
import dev.trening.data.revision.RevisionCause
import dev.trening.data.revision.RevisionDraft
import dev.trening.data.revision.RevisionInputs
import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.model.AdjustmentScope
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EngineStorageJson
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekDraft
import dev.trening.engine.model.WeekKind
import dev.trening.engine.readiness.ReadinessInput
import dev.trening.engine.readiness.SessionTolerance
import dev.trening.engine.readiness.evaluateReadiness
import dev.trening.engine.recovery.ExecutedWeek
import dev.trening.engine.recovery.ReactiveRecoveryInput
import dev.trening.engine.recovery.ReactiveRecoveryOutcome
import dev.trening.engine.recovery.ReactiveRecoveryPlan
import dev.trening.engine.recovery.RecoveryLimits
import dev.trening.engine.recovery.buildReactiveRecovery
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.rules.RuleOverrides
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

/** Ishod procene trenda posle unosa treninga (T076). */
sealed interface ReactiveResult {
    /** Trend ne traži rasterećenje (ili nema dovoljno uporedivih treninga). */
    data object NoTrigger : ReactiveResult

    /** Trend traži rasterećenje, ali ga plan već ima, nema gde da stane, ili čeka drugi predlog. */
    data class NotProposed(
        val reason: NotProposedReason,
    ) : ReactiveResult

    /** Predlog čeka potvrdu na "Danas" (`Potvrdi promenu`). [pause] kad nema tolerisane nedelje kao oslonca. */
    data class Proposed(
        val planVersionId: Long,
        val pause: Boolean,
    ) : ReactiveResult

    /** Procena nije uspela; unos posle treninga je ipak sačuvan. */
    data object Failed : ReactiveResult
}

enum class NotProposedReason {
    /** Već čeka drugi predlog (revizija ili faza); ne gazi se. */
    OPEN_PROPOSAL,

    /** Sledeća nedelja je već deload, taper ili test, ili nema nedelje koja bi mogla da se zameni. */
    ALREADY_RECOVERING,

    /** Nema ciklusa u toku ili nema sačuvanog plana. */
    NO_PLAN,

    /** Aktivan sigurnosni signal: to vodi sigurnosni tok, ne trend. */
    NOT_SAFE,

    /** Revizija se ne može napraviti (plan se u međuvremenu promenio ili nema dana za zamenu). */
    NOT_REVISABLE,
}

/** Tekst objašnjenja uz predlog (`plan_version.explanation`); piše ga `:app` (srpski). */
fun interface ReactiveExplainer {
    fun explain(plan: ReactiveRecoveryPlan): String
}

/**
 * Reaktivni deload ili pauza iz trenda (T076, PRD F16.3, F18.1): `evaluateReadiness` (T047) nad poslednjim
 * relevantnim sesijama kaže da li trend traži rasterećenje; ako traži, [buildReactiveRecovery] (T040) pravi
 * revidiran plan od sačuvanog važećeg plana, a [PlanRevisionRepository] (T059) ga upisuje kao predlog sa
 * razlogom. Potvrda i odbijanje su generički tok revizije; ovde se ništa ne potvrđuje.
 *
 * Dokaz koji je jednom iskorišćen (predlog odbijen ili rasterećenje već počelo) se više ne računa, pa ponovna
 * procena posle sledećeg treninga ne pravi isti predlog ponovo.
 */
class ReactiveDeloadRepository(
    private val db: TreningDatabase,
    private val revisions: PlanRevisionRepository,
    private val checkIns: CheckInRepository,
    private val explainer: ReactiveExplainer,
) {
    private val plans get() = db.planDao()
    private val sessions get() = db.sessionDao()
    private val injury get() = db.injuryDao()
    private val tolerances = SessionTolerances(db)

    /**
     * Procena posle unosa treninga sa datuma [date]; [today] je današnji datum (predlog važi od prvog dana koji
     * se još sme zameniti, DB 5.4).
     */
    suspend fun evaluate(
        date: LocalDate,
        today: LocalDate,
        now: Instant,
    ): ReactiveResult {
        val recent = checkIns.recentCheckIns(date)
        return try {
            db.withTransaction { evaluateInTransaction(date, today, now, recent) }
        } catch (rollback: Rollback) {
            ReactiveResult.NotProposed(rollback.reason)
        }
    }

    private suspend fun evaluateInTransaction(
        date: LocalDate,
        today: LocalDate,
        now: Instant,
        recent: List<dev.trening.engine.readiness.CheckIn>,
    ): ReactiveResult {
        val cycle = db.cycleDao().activeCycle()
        val baseline = cycle?.currentPlanVersionId?.let { plans.planVersion(it) }
        if (cycle == null || cycle.status != CycleStatus.TRAINING || baseline == null) {
            return ReactiveResult.NotProposed(NotProposedReason.NO_PLAN)
        }
        if (plans.openProposal(cycle.id) != null || injury.openRecoveryPhase(cycle.id) != null) {
            return ReactiveResult.NotProposed(NotProposedReason.OPEN_PROPOSAL)
        }
        val config = effectiveConfig()
        val phases = injury.recoveryPhasesForCycle(cycle.id)
        val cutoff = evidenceCutoff(phases, date)
        val finished =
            sessions
                .sessionsOfCycle(cycle.id)
                .filter {
                    it.status in FINISHED && it.localDate <= date && it.localDate >=
                        date.minusDays(
                            LOOKBACK_DAYS,
                        )
                }
        val evidence = finished.map { tolerances.evidence(it) }
        val window =
            evidence
                .filter { it.weekKind == WeekKind.TRENING && (cutoff == null || it.session.localDate > cutoff) }
                .map { it.toTolerance() }
        val outcome =
            evaluateReadiness(
                ReadinessInput(recentSessions = window, recentCheckIns = recent),
                config,
                date.plusDays(1),
            )
        if (!outcome.proposeReactiveDeload) return ReactiveResult.NoTrigger

        val from =
            revisions.effectiveFrom(cycle.id, today)
                ?: return ReactiveResult.NotProposed(NotProposedReason.NOT_REVISABLE)
        val weeks = plans.currentPlanWeeks(cycle.id)
        val trees = plans.currentPlanDayTreesFrom(cycle.id, PLAN_START)
        val weekKinds = weeks.associate { it.weekIndex to it.weekKind }
        val phaseId = "reactive:${cycle.id}:v${cycle.version}:$from"
        val input =
            ReactiveRecoveryInput(
                from = from,
                weeks = weeks.map(PlanWeekEntity::toGeneratedWeek),
                days = trees.map { it.toGeneratedDay(weekKinds[it.day.weekIndex] ?: WeekKind.TRENING) },
                executed = executedWeeks(cycle.id, weeks, trees, from),
                planEndDate = cycle.plannedEndDate.toString(),
                phaseId = phaseId,
            )
        val plan =
            when (val result = buildReactiveRecovery(input, config, today)) {
                is ReactiveRecoveryOutcome.Proposal -> result.plan
                is ReactiveRecoveryOutcome.NotApplicable -> {
                    val reason =
                        when (result.reason) {
                            dev.trening.engine.recovery.ReactiveSkip.NOT_SAFE -> NotProposedReason.NOT_SAFE
                            else -> NotProposedReason.ALREADY_RECOVERING
                        }
                    return ReactiveResult.NotProposed(reason)
                }
            }
        return propose(
            Proposal(cycle.id, cycle.version, cycle.developmentWeeks, baseline.ruleConfigId, baseline.templateVersion),
            plan,
            input,
            ProposalContext(trees, window, finished, now, today),
        )
    }

    private suspend fun propose(
        cycle: Proposal,
        plan: ReactiveRecoveryPlan,
        input: ReactiveRecoveryInput,
        context: ProposalContext,
    ): ReactiveResult {
        val phaseId =
            injury.insertRecoveryPhase(
                RecoveryPhaseEntity(
                    cycleId = cycle.cycleId,
                    type = plan.type,
                    status = RecoveryStatus.PROPOSED,
                    plannedStartDate = plan.phase.start,
                    plannedEndDate = plan.phase.end,
                    pausedTemplateWeek = plan.pausedTemplateWeek,
                    resumeTemplateWeek = plan.resumeTemplateWeek,
                    constraintsJson = EngineStorageJson.encodeToString(RecoveryLimits.serializer(), plan.phase.limits),
                    reasonsJson = reasonsJson(plan, context),
                    engineVersion = ENGINE_VERSION,
                    ruleConfigId = cycle.ruleConfigId,
                    basedOnVersion = cycle.version,
                    proposedAt = context.now,
                ),
            )
        val roles = rolesOf(context.trees)
        val draft =
            RevisionDraft(
                cycleId = cycle.cycleId,
                plan =
                    GeneratedPlan(
                        engineVersion = ENGINE_VERSION,
                        inputsHash = plan.stamp.inputsHash,
                        days = plan.days,
                        endDate = plan.endDate,
                        trainingWeeks = cycle.trainingWeeks,
                        weeks = plan.weeks,
                    ),
                basedOnVersion = cycle.version,
                reason =
                    if (plan.type ==
                        RecoveryPhaseType.PAUSE
                    ) {
                        ReasonCode.PAUSE_ENTRY
                    } else {
                        ReasonCode.REACTIVE_DELOAD
                    },
                source = ChangeSource.ENGINE,
                inputs =
                    RevisionInputs(
                        inputsJson = EngineJson.encodeToString(ReactiveRecoveryInput.serializer(), input),
                        inputsHash = plan.stamp.inputsHash,
                        templateVersion = cycle.templateVersion,
                        ruleConfigId = cycle.ruleConfigId,
                    ),
                scope = AdjustmentScope.CYCLE,
                explanation = explainer.explain(plan),
                dayRoles = dayRoles(plan, roles),
                modifications = plan.modifications,
                recoveryPhaseByWeek = mapOf(plan.recoveryWeekIndex to phaseId),
                causes = listOf(RevisionCause.Recovery(phaseId)),
            )
        return when (val result = revisions.propose(draft, context.now, context.today)) {
            is ProposeResult.Proposed ->
                ReactiveResult.Proposed(result.planVersionId, pause = plan.type == RecoveryPhaseType.PAUSE)
            ProposeResult.Stale, ProposeResult.NothingToRevise, is ProposeResult.NotRevisable ->
                throw Rollback(NotProposedReason.NOT_REVISABLE)
        }
    }

    /** Baza koju predlog koristi: verzija ciklusa, pravila i šablon osnovnog plana. */
    private class Proposal(
        val cycleId: Long,
        val version: Int,
        val trainingWeeks: Int,
        val ruleConfigId: Long,
        val templateVersion: String,
    )

    private class ProposalContext(
        val trees: List<PlanDayWithBlocks>,
        val window: List<SessionTolerance>,
        val finished: List<SessionEntity>,
        val now: Instant,
        val today: LocalDate,
    )

    /** Predlog se ne može upisati: ceo upis (i nova faza) se poništava. */
    private class Rollback(
        val reason: NotProposedReason,
    ) : RuntimeException()

    /**
     * `recovery_phase.reasons_json`: razlog i dokaz (datumi sesija iz prozora, od kojih su loše podnete označene).
     * Bez zdravstvenih vrednosti; samo datumi i šta je uticalo na odluku.
     */
    private fun reasonsJson(
        plan: ReactiveRecoveryPlan,
        context: ProposalContext,
    ): String {
        val reason = if (plan.type == RecoveryPhaseType.PAUSE) ReasonCode.PAUSE_ENTRY else ReasonCode.REACTIVE_DELOAD
        val latest = context.window.sortedByDescending { it.date }.take(WINDOW)
        val trend =
            TrendEvidence(
                reason = reason.code,
                sessions = latest.map { it.date.toString() },
                poor = latest.filter { !it.toleratedWell }.map { it.date.toString() },
            )
        return EngineStorageJson.encodeToString(
            kotlinx.serialization.builtins.ListSerializer(TrendEvidence.serializer()),
            listOf(trend),
        )
    }

    @Serializable
    private data class TrendEvidence(
        val reason: String,
        val sessions: List<String>,
        val poor: List<String>,
    )

    private fun rolesOf(trees: List<PlanDayWithBlocks>): Map<String, TrainingDayRole> =
        trees.associate { it.day.date.toString() to it.day.dayRole }

    private fun dayRoles(
        plan: ReactiveRecoveryPlan,
        roles: Map<String, TrainingDayRole>,
    ): Map<String, TrainingDayRole> {
        val inherited = plan.originByDate.mapNotNull { (date, origin) -> origin?.let { roles[it] }?.let { date to it } }
        return inherited.toMap() + plan.roleOverrides
    }

    /**
     * Dokaz koji je već iskorišćen: sesije do ovog datuma se ne računaju. To je kraj faze koja je počela
     * (planirana, aktivna, završena) ili najkasniji datum dokaza odbijenog predloga. Faze koje tek dolaze ne
     * zadržavaju ništa.
     */
    private fun evidenceCutoff(
        phases: List<RecoveryPhaseEntity>,
        date: LocalDate,
    ): LocalDate? =
        phases
            .mapNotNull { phase ->
                when (phase.status) {
                    RecoveryStatus.SCHEDULED, RecoveryStatus.ACTIVE, RecoveryStatus.COMPLETED ->
                        phase.plannedEndDate.takeIf { phase.plannedStartDate <= date }
                    RecoveryStatus.REJECTED, RecoveryStatus.CANCELLED -> evidenceDates(phase).maxOrNull()
                    RecoveryStatus.PROPOSED, RecoveryStatus.MERGED -> null
                }
            }.maxOrNull()

    private fun evidenceDates(phase: RecoveryPhaseEntity): List<LocalDate> =
        runCatching {
            EngineStorageJson
                .decodeFromString(
                    kotlinx.serialization.builtins.ListSerializer(TrendEvidence.serializer()),
                    phase.reasonsJson,
                ).flatMap { it.sessions }
                .map(LocalDate::parse)
        }.getOrDefault(emptyList())

    /**
     * Stvarno izvedene razvojne nedelje pre [from] (T040). Nedelja je završena kad su sve njene trening sesije
     * `completed`; tolerisana kad je svaka potvrđeno tolerisana (ima unos i nijedan loš signal); reprezentativna kad
     * nijedna sesija nije namerno smanjena. Sadržaj je snapshot sesije (ono što je stvarno radilo).
     */
    private suspend fun executedWeeks(
        cycleId: Long,
        weeks: List<PlanWeekEntity>,
        trees: List<PlanDayWithBlocks>,
        from: LocalDate,
    ): List<ExecutedWeek> {
        val byDate = sessions.sessionsOfCycle(cycleId).associateBy { it.localDate }
        return weeks
            .filter { it.weekKind == WeekKind.TRENING && it.endDate < from }
            .mapNotNull { week ->
                val training =
                    trees.filter {
                        it.day.weekIndex == week.weekIndex && it.day.dayType in TRAINING_DAY_TYPES
                    }
                val inWeek = training.mapNotNull { byDate[it.day.date] }
                if (training.isEmpty() || inWeek.isEmpty()) return@mapNotNull null
                val completed = inWeek.size == training.size && inWeek.all { it.status == SessionStatus.COMPLETED }
                val facts = inWeek.map { tolerances.evidence(it) }
                val actual =
                    inWeek.mapNotNull { session ->
                        sessions.snapshotOfSession(session.id)?.let { snapshot ->
                            snapshot
                                .toDraftDay(
                                    WeekKind.TRENING,
                                ).copy(title = snapshot.day.title, notes = snapshot.day.notes)
                        }
                    }
                ExecutedWeek(
                    actual = WeekDraft(week.weekIndex, WeekKind.TRENING, week.templateWeek, actual),
                    completed = completed,
                    tolerated = completed && facts.all { it.facts.confirmedTolerated },
                    representative = completed && facts.none { it.modified },
                )
            }
    }

    private suspend fun effectiveConfig(): RuleConfig {
        val overrides =
            runCatching {
                db
                    .profileDao()
                    .trainingProfile()
                    ?.toProfile()
                    ?.ruleOverrides
            }.getOrNull()
                ?: RuleOverrides.NONE
        return runCatching { overrides.applyTo(RuleConfigs.current) }.getOrDefault(RuleConfigs.current)
    }

    private companion object {
        val FINISHED = setOf(SessionStatus.COMPLETED, SessionStatus.PARTIAL)
        val PLAN_START: LocalDate = LocalDate.of(2000, 1, 1)
        const val LOOKBACK_DAYS = 42L
        const val WINDOW = 3
    }
}
