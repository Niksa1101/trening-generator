package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.PlanVersionEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.entity.TrainingMaxRevisionEntity
import dev.trening.data.db.mapper.provenance
import dev.trening.data.db.mapper.toEffectiveConfig
import dev.trening.data.db.mapper.toGeneratedDay
import dev.trening.data.db.mapper.toGeneratedWeek
import dev.trening.data.db.mapper.toRestriction
import dev.trening.data.db.relation.PlanDayWithBlocks
import dev.trening.data.revision.ProposeResult
import dev.trening.data.revision.RevisionDraft
import dev.trening.data.revision.RevisionInputs
import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TmReason
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.trainingmax.TrainingMaxChange
import dev.trening.engine.trainingmax.TrainingMaxReplanInput
import dev.trening.engine.trainingmax.proposeTrainingMaxRevision
import dev.trening.engine.trainingmax.replanTrainingMax
import java.time.Instant
import java.time.LocalDate

sealed interface TrainingMaxProposal {
    data class Ready(
        val planVersionId: Long,
    ) : TrainingMaxProposal

    enum class Unavailable : TrainingMaxProposal {
        NO_PLAN,
        OPEN_PROPOSAL,
        STALE,
        LIMIT,
    }
}

/** The open TM row and its plan are created together. T059 confirms or rejects both from one decision. */
class TrainingMaxRevisionRepository(
    private val db: TreningDatabase,
) {
    private val plans = db.planDao()
    private val tests = db.testDao()
    private val revisions = PlanRevisionRepository(db)

    suspend fun proposeManual(
        base: TestCode,
        expectedValue: Int,
        value: Int,
        now: Instant,
        today: LocalDate,
    ): TrainingMaxProposal =
        writeAtomically {
            val source = load(today) ?: return@writeAtomically TrainingMaxProposal.Unavailable.NO_PLAN
            val previous = source.trainingMaxes[base] ?: return@writeAtomically TrainingMaxProposal.Unavailable.NO_PLAN
            if (previous.value != expectedValue) return@writeAtomically TrainingMaxProposal.Unavailable.STALE
            val open = plans.openProposal(source.cycle.id)
            if (open != null) {
                val proposed = tests.openTrainingMaxProposal(base)
                val sameChange =
                    proposed != null && proposed.previousRevisionId == previous.id && proposed.value == value &&
                        plans.trainingMaxesOfVersion(open.id).any { it.trainingMaxRevisionId == proposed.id }
                return@writeAtomically if (sameChange) {
                    TrainingMaxProposal.Ready(open.id)
                } else {
                    TrainingMaxProposal.Unavailable.OPEN_PROPOSAL
                }
            }
            propose(source, previous, TrainingMaxChange(value, TmReason.MANUAL), now, today)
        } ?: TrainingMaxProposal.Unavailable.STALE

    suspend fun evaluate(
        date: LocalDate,
        today: LocalDate,
        now: Instant,
    ): TrainingMaxProposal? =
        writeAtomically {
            val source = load(today) ?: return@writeAtomically null
            if (source.cycle.status != CycleStatus.TRAINING || plans.openProposal(source.cycle.id) != null) {
                return@writeAtomically null
            }
            val history = TrainingMaxHistory(db, source.cycle.id, source.weeks)
            val samples = history.samples(date)
            val choices =
                source.trainingMaxes.values.mapNotNull { previous ->
                    val evidence =
                        samples[previous.baseCode].orEmpty().filter {
                            it.session.date >=
                                previous.effectiveFrom
                        }
                    if (evidence.none { it.session.date == date }) return@mapNotNull null
                    proposeTrainingMaxRevision(previous.value, evidence, source.config)?.let { previous to it }
                }
            // A persistent drop takes priority over an increase; the plan has one open proposal.
            for ((base, change) in choices.sortedBy { (_, change) -> change.reason == TmReason.TREND_UP }) {
                val outcome = propose(source, base, change, now, today)
                if (outcome is TrainingMaxProposal.Ready) return@writeAtomically outcome
            }
            null
        }

    private suspend fun writeAtomically(work: suspend () -> TrainingMaxProposal?): TrainingMaxProposal? =
        try {
            db.withTransaction { work() }
        } catch (_: UnwrittenProposal) {
            TrainingMaxProposal.Unavailable.STALE
        }

    private suspend fun load(today: LocalDate): PlanSource? {
        val cycle = db.cycleDao().activeCycle()?.takeIf { it.status in REVISABLE } ?: return null
        val version = cycle.currentPlanVersionId?.let { plans.planVersion(it) } ?: return null
        val from = revisions.effectiveFrom(cycle.id, today) ?: return null
        val weeks = plans.currentPlanWeeks(cycle.id)
        val firstWeek = weeks.firstOrNull { from in it.startDate..it.endDate } ?: return null
        val trees = plans.currentPlanDayTreesFrom(cycle.id, firstWeek.startDate)
        val rows = plans.trainingMaxesOfVersion(version.id).associate { it.baseCode to it.trainingMaxRevisionId }
        val itemRefs =
            trees
                .filter { it.day.date >= from }
                .flatMap { it.blocks.flatMap { block -> block.items } }
                .mapNotNull { item -> item.baseCode?.let { base -> item.trainingMaxRevisionId?.let { base to it } } }
                .toMap()
        val trainingMaxes =
            (itemRefs + rows)
                .mapNotNull { (base, id) ->
                    tests.trainingMaxRevision(id)?.takeIf { it.status == DecisionStatus.CONFIRMED }?.let { base to it }
                }.toMap()
        val config = db.profileDao().ruleConfig(version.ruleConfigId)?.toEffectiveConfig() ?: return null
        return PlanSource(cycle, version, from, firstWeek, weeks, trees, config, trainingMaxes)
    }

    private suspend fun propose(
        source: PlanSource,
        previous: TrainingMaxRevisionEntity,
        change: TrainingMaxChange,
        now: Instant,
        today: LocalDate,
    ): TrainingMaxProposal {
        if (db.injuryDao().unresolvedSafetyEvents().isNotEmpty()) return TrainingMaxProposal.Unavailable.LIMIT
        val increasing = change.value > previous.value
        val injuries = db.todayDao().activeInjuries()
        val history = TrainingMaxHistory(db, source.cycle.id, source.weeks)
        if (increasing && (
                source.cycle.status != CycleStatus.TRAINING || injuries.isNotEmpty() ||
                    history.inRecovery(today)
            )
        ) {
            return TrainingMaxProposal.Unavailable.LIMIT
        }
        val constraints =
            SafetyConstraints(
                restrictions = db.profileDao().activeUserRestrictions(today).map { it.toRestriction() },
            )
        val kinds = source.weeks.associate { it.weekIndex to it.weekKind }
        val input =
            TrainingMaxReplanInput(
                base = previous.baseCode,
                previous = previous.value,
                value = change.value,
                from = source.from,
                days = source.trees.map { it.toGeneratedDay(kinds.getValue(it.day.weekIndex)) },
                constraints = constraints,
                toleratedWeek = if (increasing) history.toleratedWeekBefore(source.firstWeek.startDate) else null,
            )
        val updated = replanTrainingMax(input, source.config, today) ?: return TrainingMaxProposal.Unavailable.LIMIT
        val by = if (change.reason == TmReason.MANUAL) ChangeSource.USER else ChangeSource.ENGINE
        val tm =
            tests.insertTrainingMaxRevision(
                TrainingMaxRevisionEntity(
                    baseCode = previous.baseCode,
                    value = change.value,
                    reason = change.reason,
                    source = by,
                    sourceObservationId = previous.sourceObservationId,
                    bandLabel = previous.bandLabel,
                    previousRevisionId = previous.id,
                    cycleId = source.cycle.id,
                    effectiveFrom = source.from,
                    engineVersion = ENGINE_VERSION,
                    ruleConfigId = source.version.ruleConfigId,
                    proposedAt = now,
                ),
            )
        val activeWeeks = updated.days.map { it.weekIndex }.toSet()
        val future = source.trees.filter { it.day.date >= source.from }
        val roles = future.associate { it.day.date.toString() to it.day.dayRole }
        val newRoles =
            roles + updated.days.filter { it.dayType == DayType.ODMOR }.associate { it.date to TrainingDayRole.REST }
        val draft =
            RevisionDraft(
                cycleId = source.cycle.id,
                plan =
                    GeneratedPlan(
                        engineVersion = ENGINE_VERSION,
                        inputsHash = updated.stamp.inputsHash,
                        days = updated.days,
                        endDate = source.cycle.plannedEndDate.toString(),
                        trainingWeeks = source.cycle.developmentWeeks,
                        weeks = source.weeks.filter { it.weekIndex in activeWeeks }.map { it.toGeneratedWeek() },
                    ),
                basedOnVersion = source.cycle.version,
                reason = reasonCode(change.reason),
                source = by,
                inputs =
                    RevisionInputs(
                        inputsJson = EngineJson.encodeToString(TrainingMaxReplanInput.serializer(), input),
                        inputsHash = updated.stamp.inputsHash,
                        templateVersion = source.version.templateVersion,
                        ruleConfigId = source.version.ruleConfigId,
                    ),
                reasonArgs = mapOf("test" to previous.baseCode.code),
                explanation = "Training max: ${previous.value} → ${change.value}",
                dayRoles = newRoles,
                modifications = future.flatMap { it.provenance() },
                trainingMaxes = source.trainingMaxes.mapValues { it.value.id } + (previous.baseCode to tm),
                recoveryPhaseByWeek =
                    source.weeks.mapNotNull { week -> week.recoveryPhaseId?.let { week.weekIndex to it } }.toMap(),
            )
        val result = revisions.propose(draft, now, today)
        // The new TM must never survive without a newly written plan version pointing at it.
        if (result !is ProposeResult.Proposed || !result.created) {
            throw UnwrittenProposal()
        }
        return TrainingMaxProposal.Ready(result.planVersionId)
    }

    private fun reasonCode(reason: TmReason): ReasonCode =
        when (reason) {
            TmReason.TREND_UP -> ReasonCode.TM_TREND_UP
            TmReason.TREND_DOWN -> ReasonCode.TM_TREND_DOWN
            else -> ReasonCode.TM_MANUAL
        }

    private data class PlanSource(
        val cycle: CycleEntity,
        val version: PlanVersionEntity,
        val from: LocalDate,
        val firstWeek: PlanWeekEntity,
        val weeks: List<PlanWeekEntity>,
        val trees: List<PlanDayWithBlocks>,
        val config: RuleConfig,
        val trainingMaxes: Map<TestCode, TrainingMaxRevisionEntity>,
    )

    private class UnwrittenProposal : RuntimeException()

    private companion object {
        val REVISABLE = setOf(CycleStatus.TRAINING, CycleStatus.DELOAD, CycleStatus.TAPER)
    }
}
