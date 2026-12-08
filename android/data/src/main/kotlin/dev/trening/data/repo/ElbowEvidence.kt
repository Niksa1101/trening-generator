package dev.trening.data.repo

import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.converter.InjuryCodecs
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.data.db.entity.PainLogEntity
import dev.trening.data.db.entity.PhaseDecisionEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.mapper.PhaseEvidence
import dev.trening.data.db.mapper.ruleConfigEntity
import dev.trening.data.db.mapper.symptoms
import dev.trening.data.db.mapper.toElbowPhases
import dev.trening.data.db.mapper.toEngine
import dev.trening.data.db.mapper.toHistoryEntry
import dev.trening.data.db.mapper.toProfile
import dev.trening.engine.elbow.ProjectionWeek
import dev.trening.engine.injury.InjuryInput
import dev.trening.engine.injury.PhaseCheck
import dev.trening.engine.injury.SpentTraining
import dev.trening.engine.injury.evaluateInjury
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.PhaseTrigger
import dev.trening.engine.model.RomStatus
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.rules.RuleOverrides
import java.time.Instant
import java.time.LocalDate

/** Nedelje važećeg plana (`PlanDao.currentPlanWeeks`) kao kalendar projekcije faza. */
internal fun List<PlanWeekEntity>.toProjectionCalendar(): List<ProjectionWeek> =
    map { ProjectionWeek(it.startDate.toString(), it.weekKind) }

/** Ulaz `evaluateInjury` sastavljen iz baze za aktivnu epizodu (T080). */
internal class ElbowContext(
    val injury: InjuryStateEntity,
    val input: InjuryInput,
    val config: RuleConfig,
    val overrides: RuleOverrides,
    val logs: List<PainLogEntity>,
)

/**
 * Čita sve što `evaluateInjury` traži (T038) za aktivnu epizodu lakta. Bol se grupiše po danu treninga
 * (`planDayId` = ISO datum, jedan trening po danu). Unos `posle` iz unosa posle treninga (T076) važi kao `tokom`
 * kad za taj dan nema unosa `tokom` (D214-injury), pa korisnik ne unosi isti bol dvaput.
 */
internal class ElbowEvidence(
    private val db: TreningDatabase,
) {
    private val injury get() = db.injuryDao()
    private val sessions get() = db.sessionDao()
    private val tolerances = SessionTolerances(db)

    suspend fun context(
        state: InjuryStateEntity,
        today: LocalDate,
    ): ElbowContext {
        val overrides = overrides()
        val config = runCatching { overrides.applyTo(RuleConfigs.current) }.getOrDefault(RuleConfigs.current)
        val logs = injury.painLogsBetween(BodyRegion.ELBOW, state.activatedOn, today)
        val duringDates = logs.filter { it.moment == PainMoment.TOKOM }.map { it.referenceDate }.toSet()
        val entries =
            logs.map { log ->
                val moment =
                    if (log.moment == PainMoment.POSLE &&
                        log.referenceDate !in duringDates
                    ) {
                        PainMoment.TOKOM
                    } else {
                        log.moment
                    }
                log.toEngine(log.referenceDate.toString()).copy(moment = moment)
            }
        val trainingDates =
            entries
                .filter { it.moment == PainMoment.TOKOM || it.moment == PainMoment.SUTRADAN }
                .map { LocalDate.parse(it.date) }
                .distinct()
                .sorted()
        val peaks =
            trainingDates.associateWith { date ->
                entries.filter { it.date == date.toString() && it.moment != PainMoment.PRE_TRENINGA }.maxOf { it.score }
            }
        val checks =
            trainingDates.flatMap { date ->
                val previous = trainingDates.lastOrNull { it < date }?.let { peaks[it] }
                val rising = previous != null && (peaks[date] ?: 0) - previous >= ADVERSE_RISE
                phaseChecks(date, logs.filter { it.referenceDate == date }, rising)
            }
        val latestFunction = logs.filter { it.functionLoss != null }.maxWithOrNull(LATEST)?.functionLoss
        val latestRom = logs.filter { it.rom != null }.maxWithOrNull(LATEST)?.rom
        val symptoms =
            injury
                .unresolvedSafetyEvents()
                .filter { it.localDate == today }
                .flatMap { event -> runCatching { event.symptoms() }.getOrDefault(emptyList()) }
                .distinct()
        val input =
            InjuryInput(
                region = BodyRegion.ELBOW,
                status = state.status,
                elbowPhase = state.toElbowPhases().elbow,
                dipsPhase = state.toElbowPhases().dips,
                symptoms = symptoms,
                painLogs = entries,
                phaseHistory = history(state.id),
                functionLoss = latestFunction,
                rom = latestRom,
                cycleStart = state.activatedOn,
                phaseChecks = checks,
                spentTrainings = spentTrainings(state.id, logs),
            )
        return ElbowContext(state, input, config, overrides, logs)
    }

    /** Sud o predlogu koristi najnovije dokaze, jer upis bola ne menja verziju epizode. */
    suspend fun proposalStillEligible(
        decision: PhaseDecisionEntity,
        today: LocalDate,
    ): Boolean {
        if (decision.trigger != PhaseTrigger.PAIN_RULE) return true
        val state = injury.injuryState(decision.injuryStateId) ?: return false
        if (state.status != InjuryStatus.ACTIVE || state.version != decision.basedOnVersion) return false
        if (injury.unresolvedSafetyEventCount() > 0) return false
        if (decision.decision == PhaseDecisionKind.NAPRED && recentMorningMissing(today)) return false
        val context = context(state, today)
        val outcome = evaluateInjury(context.input, context.config, today)
        return outcome.proposals.any { proposal ->
            proposal.kind == decision.phaseKind && proposal.decision == decision.decision &&
                proposal.from == decision.fromPhase && proposal.to == decision.toPhase
        }
    }

    suspend fun recentMorningMissing(today: LocalDate): Boolean =
        db.todayDao().trainingDatesMissingMorningPain(today.minusDays(2), today.minusDays(1)).isNotEmpty()

    /** Treninzi koji su već vratili fazu: dani unosa iz dokaza svih odluka `nazad` epizode (D227). */
    private suspend fun spentTrainings(
        injuryStateId: Long,
        logs: List<PainLogEntity>,
    ): List<SpentTraining> {
        val dates = logs.associate { it.id.toString() to it.referenceDate.toString() }
        return injury
            .phaseDecisionsOfInjury(injuryStateId)
            .filter { it.decision == PhaseDecisionKind.NAZAD }
            .flatMap { decision ->
                PhaseEvidence
                    .fromJson(decision.evidenceJson)
                    .painLogIds
                    .mapNotNull { id -> dates[id]?.let { SpentTraining(decision.phaseKind, it) } }
            }.distinct()
    }

    /** Potvrđena istorija faza epizode (od `effective_from`). */
    suspend fun history(injuryStateId: Long): List<PhaseHistoryEntry> =
        injury
            .phaseDecisionsOfInjury(injuryStateId)
            .filter { it.status == DecisionStatus.CONFIRMED && it.effectiveFrom != null }
            .sortedWith(compareBy({ it.decidedAt }, { it.id }))
            .mapNotNull { runCatching { it.toHistoryEntry() }.getOrNull() }

    /** `rule_config.id` za novu odluku: konfiguracija važećeg plana, inače efektivna konfiguracija profila. */
    suspend fun ruleConfigId(
        overrides: RuleOverrides,
        now: Instant,
    ): Long {
        val cycle = db.cycleDao().activeCycle()
        cycle?.currentPlanVersionId?.let { id -> db.planDao().planVersion(id)?.let { return it.ruleConfigId } }
        return db.profileDao().ensureRuleConfig(ruleConfigEntity(overrides, now))
    }

    /**
     * Činjenice jednog treninga za L i P (T038 `PhaseCheck`): planirana doza je urađena kad je sesija `completed`
     * bez serija preskočenih zbog tela; tehnika je poznata tek iz unosa posle treninga (T076); funkcija i pokret
     * su iz unosa bola tog dana; nepovoljan trend je porast bola ili loše podnet trening.
     */
    private suspend fun phaseChecks(
        date: LocalDate,
        logs: List<PainLogEntity>,
        painRising: Boolean,
    ): List<PhaseCheck> {
        val session = sessions.sessionOn(date)?.takeIf { it.status in FINISHED } ?: return emptyList()
        val facts = tolerances.evidence(session).facts
        val known = session.sessionRpe != null
        val function = worstFunction(logs.mapNotNull { it.functionLoss })
        val rom =
            if (logs.any {
                    it.rom == RomStatus.LIMITED
                }
            ) {
                RomStatus.LIMITED
            } else {
                logs.firstNotNullOfOrNull { it.rom }
            }
        return listOf(PhaseKind.L, PhaseKind.P).map { kind ->
            PhaseCheck(
                kind = kind,
                planDayId = date.toString(),
                plannedDoseCompleted = session.status == SessionStatus.COMPLETED && !facts.skippedForBody,
                goodTechnique = if (known) !facts.techniqueLost else null,
                functionLoss = function,
                rom = rom,
                adverseTrend = painRising || (known && !facts.toleratedWell),
            )
        }
    }

    private suspend fun overrides(): RuleOverrides =
        runCatching {
            db
                .profileDao()
                .trainingProfile()
                ?.toProfile()
                ?.ruleOverrides
        }.getOrNull() ?: RuleOverrides.NONE

    private fun worstFunction(values: List<FunctionLoss>): FunctionLoss? = values.maxByOrNull { it.ordinal }

    companion object {
        val FINISHED = setOf(SessionStatus.COMPLETED, SessionStatus.PARTIAL)

        /** Porast najjačeg bola od prethodnog treninga koji je nepovoljan trend (Sistem 13.4: "gore"). */
        const val ADVERSE_RISE = 2

        private val LATEST = compareBy<PainLogEntity>({ it.referenceDate }, { it.updatedAt }, { it.id })

        /** Kod faze iz `phase_decision.to_phase` kao engine tip (za keš epizode). */
        fun elbowPhase(code: String) = InjuryCodecs.elbowPhase.decode(code)

        fun dipsPhase(code: String) = InjuryCodecs.dipsPhase.decode(code)
    }
}
