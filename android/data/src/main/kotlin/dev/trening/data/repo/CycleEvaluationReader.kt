package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.entity.ReadinessLogEntity
import dev.trening.data.db.mapper.decodePlannedCycles
import dev.trening.data.db.mapper.priorities
import dev.trening.data.db.mapper.toEngine
import dev.trening.data.db.mapper.toProfile
import dev.trening.data.db.mapper.toToleratedVolume
import dev.trening.data.progress.AccessorySeries
import dev.trening.data.progress.CycleWeeks
import dev.trening.data.progress.buildAccessorySeries
import dev.trening.data.progress.buildPriorityWeeks
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.periodization.GoalEvidence
import dev.trening.engine.periodization.NextCycleInput
import dev.trening.engine.periodization.recommendNextCycle
import dev.trening.engine.rules.RuleConfigs
import java.time.LocalDate

/** Prikaz završetka čita stvarne serije, uporedive testove i provere oporavka iz iste transakcije. */
class CycleEvaluationReader(
    private val db: TreningDatabase,
) {
    private val cycles = db.cycleDao()
    private val macros = db.macrocycleDao()
    private val plans = db.planDao()
    private val sessions = db.sessionDao()
    private val injury = db.injuryDao()
    private val tests = db.testDao()
    private val history = HistoryRepository(db)

    suspend fun read(
        cycleId: Long,
        on: LocalDate,
    ): CycleEvaluation? =
        db.withTransaction {
            val cycle =
                cycles.cycle(cycleId)?.takeIf { it.status in EVALUATION_STATUSES } ?: return@withTransaction null
            val macro = macros.macrocycle(cycle.macrocycleId) ?: return@withTransaction null
            val revision = macros.currentRevision(macro.id) ?: macros.macrocycleRevision(cycle.macrocycleRevisionId)
            val planned = cycles.plannedCyclesOf(macro.id)
            val next = planned.firstOrNull { it.sequenceNo > cycle.sequenceNo && it.status == CycleStatus.PROPOSED }
            val start = cycle.startDate ?: cycle.plannedStartDate
            val end = cycle.endDate ?: minOf(on, cycle.plannedEndDate)
            val logs = sessions.readinessBetween(start, end)
            val cycleSessions = sessions.sessionsOfCycle(cycle.id).filter { it.localDate in start..end }
            val summary =
                cycle.evaluationJson?.let(::decodeCycleEvaluationSummary)
                    ?: CycleEvaluationSummary(
                        results = results(cycle),
                        sets = history.cyclePerformance(cycle, end).sets,
                        recovery = recovery(logs, start, end),
                        targets = injury.activeSpecializationTargets().map { it.toEngine() },
                        accessories =
                            buildAccessorySeries(db.progressDao().accessorySets(cycle.id, end)).map { it.summary() },
                    )
            val weeks = trainedWeeks(planned, revision, on)
            val profile = db.profileDao().trainingProfile()?.toProfile()
            val input =
                if (profile == null || revision == null) {
                    null
                } else {
                    val elbow = injury.activeInjury(BodyRegion.ELBOW)?.takeIf { it.status == InjuryStatus.ACTIVE }
                    val latest = db.sessionDao().readinessOn(on) ?: logs.lastOrNull()
                    NextCycleInput(
                        priorities = revision.priorities(),
                        realizedDevelopmentWeeks = weeks,
                        prospectiveDevelopmentWeeks =
                            planned.filter { it.status == CycleStatus.PROPOSED }.sumOf { it.developmentWeeks },
                        lastGoal = cycle.goal,
                        equipment =
                            db
                                .profileDao()
                                .availableEquipment()
                                .map { it.kind }
                                .distinct()
                                .sortedBy { it.code },
                        schedule = profile.schedule,
                        elbowMode = elbow != null,
                        elbowPhase = elbow?.currentLPhase,
                        dipsPhase = elbow?.currentPPhase,
                        targetDate = macro.targetEndDate.takeIf { next != null },
                        tolerated = db.profileDao().currentToleratedReferences().map { it.toToleratedVolume() },
                        evidence = mapOf(cycle.goal to summary.evidence(cycle.goal)),
                        recoverySafe =
                            !profile.medicalTrainingRestriction && profile.thyroidStatus != ThyroidStatus.UNREGULATED &&
                                latest?.status != ReadinessStatus.RED && injury.unresolvedSafetyEventCount() == 0 &&
                                db.todayDao().activeInjuries().none { it.status == InjuryStatus.ASSESSMENT_REQUIRED },
                        transitionWeeks = revision.transitionWeeks(next),
                    )
                }
            CycleEvaluation(
                cycle = cycle,
                macrocycle = macro,
                plannedNext = next,
                summary = summary,
                completedSessionDates =
                    cycleSessions.filter { it.status == SessionStatus.COMPLETED }.map { it.localDate },
                recommendation =
                    if (input != null && profile != null) {
                        recommendNextCycle(input, profile.ruleOverrides.applyTo(RuleConfigs.current), on)
                    } else {
                        null
                    },
                recommendationInput = input,
                macrocycleSummary = macroSummary(macro, planned, weeks, cycle, summary.sets),
            )
        }

    private suspend fun results(cycle: CycleEntity): List<EvaluationTestResult> {
        val initial = lockedBattery(cycle.initialBatteryId)
        val retest = lockedBattery(cycle.retestBatteryId)
        val start = initial?.observations.orEmpty().associateBy { it.testCode }
        val end = retest?.observations.orEmpty().associateBy { it.testCode }
        val rows = HistoryMath.compareResults(start.values.toList(), end.values.toList()).associateBy { it.code }
        val codes =
            start.keys + end.keys + initial?.battery?.requiredTestCodes().orEmpty() +
                retest?.battery?.requiredTestCodes().orEmpty()
        return codes.sortedBy { it.ordinal }.map { code ->
            val before = start[code]
            val after = end[code]
            val comparison = rows[code]
            EvaluationTestResult(
                code = code,
                kind = comparison?.kind ?: HistoryResultKind.NOT_RETESTED,
                before = comparison?.before,
                after = comparison?.after,
                pct = comparison?.pct,
                beforeProtocol = before?.method,
                afterProtocol = after?.method,
                status = after?.resultStatus ?: TestResultStatus.NOT_TESTED,
                reason = after?.deferredReasonCode,
            )
        }
    }

    private suspend fun lockedBattery(id: Long?) =
        id?.let { tests.batteryWithObservations(it) }?.takeIf { it.battery.status == TestBatteryStatus.LOCKED }

    private suspend fun trainedWeeks(
        planned: List<CycleEntity>,
        revision: MacrocycleRevisionEntity?,
        on: LocalDate,
    ): Map<Goal, Int> {
        val entries =
            planned.filter { it.status != CycleStatus.PROPOSED }.map { cycle ->
                val end = minOf(on, cycle.endDate ?: on)
                CycleWeeks(
                    cycle,
                    plans.currentPlanWeeks(cycle.id).filter { it.startDate <= end },
                    sessions.sessionsOfCycle(cycle.id).filter { it.localDate <= end },
                )
            }
        return buildPriorityWeeks(entries, revision).associate { it.goal to it.trainedWeeks }
    }

    private suspend fun macroSummary(
        macro: MacrocycleEntity,
        planned: List<CycleEntity>,
        weeks: Map<Goal, Int>,
        cycle: CycleEntity,
        currentSets: HistorySets,
    ): MacrocycleEvaluationSummary? {
        if (macro.status !in setOf(MacrocycleStatus.REVIEW, MacrocycleStatus.COMPLETED) ||
            planned.any { it.status !in CLOSED_STATUSES }
        ) {
            return null
        }
        val sets =
            planned.fold(HistorySets.EMPTY) { sum, entry ->
                val saved =
                    if (entry.id ==
                        cycle.id
                    ) {
                        currentSets
                    } else {
                        entry.evaluationJson?.let(::decodeCycleEvaluationSummary)?.sets
                    }
                sum + (saved ?: history.cyclePerformance(entry).sets)
            }
        return MacrocycleEvaluationSummary(
            completedCycles = planned.count { it.status == CycleStatus.COMPLETED },
            abortedCycles = planned.count { it.status == CycleStatus.ABORTED },
            trainedWeeks = weeks,
            sets = sets,
        )
    }

    private companion object {
        val CLOSED_STATUSES = setOf(CycleStatus.COMPLETED, CycleStatus.ABORTED)
        val EVALUATION_STATUSES = CLOSED_STATUSES + CycleStatus.RETESTING

        fun MacrocycleRevisionEntity.transitionWeeks(next: CycleEntity?): Int =
            decodePlannedCycles(plannedCyclesJson).firstOrNull { it.ordinal == next?.sequenceNo }?.transitionWeeks ?: 2

        fun recovery(
            logs: List<ReadinessLogEntity>,
            start: LocalDate,
            end: LocalDate,
        ): EvaluationRecovery {
            val recentFrom = maxOf(start, end.minusDays(13))
            val early = logs.filter { it.localDate < recentFrom && it.localDate < start.plusDays(14) }
            val recent = logs.filter { it.localDate >= recentFrom }
            return EvaluationRecovery(
                early.groupingBy { it.status }.eachCount(),
                recent.groupingBy { it.status }.eachCount(),
            )
        }

        fun CycleEvaluationSummary.evidence(goal: Goal): GoalEvidence {
            val comparable =
                results.filter {
                    it.kind == HistoryResultKind.COMPARED &&
                        when (goal) {
                            Goal.MAX -> it.afterProtocol == TestProtocol.MAX
                            Goal.IZDRZLJIVOST -> it.afterProtocol == TestProtocol.BEEP
                            Goal.IZGLED -> it.afterProtocol == TestProtocol.KALIBRACIJA
                        }
                }
            val increases = comparable.count { checkNotNull(it.after) > checkNotNull(it.before) }
            val decreases = comparable.count { checkNotNull(it.after) < checkNotNull(it.before) }
            val green = recovery.recent.getOrDefault(ReadinessStatus.GREEN, 0)
            return GoalEvidence(
                improving = increases > decreases,
                stagnating = comparable.isNotEmpty() && increases == 0 && decreases == 0,
                measurementReliable = comparable.isNotEmpty(),
                recoveryGood =
                    green > 0 && green >= recovery.recent.getOrDefault(ReadinessStatus.YELLOW, 0) &&
                        ReadinessStatus.RED !in recovery.recent,
                adherenceGood = (sets.adjustedPct ?: 0.0) >= 80.0,
            )
        }

        fun AccessorySeries.summary(): EvaluationAccessory =
            EvaluationAccessory(
                exerciseCode = exerciseCode,
                variantCode = variantCode,
                bandLabel = bandLabel,
                supportHeightCm = supportHeightCm,
                performedSets = points.sumOf { it.sets },
                exposures = points.size,
                firstLoadG = points.first().loadG,
                lastLoadG = points.last().loadG,
                firstRepsPerSet = points.first().avgRepsPerSet,
                lastRepsPerSet = points.last().avgRepsPerSet,
                lastRir = points.last().avgRir,
            )
    }
}
