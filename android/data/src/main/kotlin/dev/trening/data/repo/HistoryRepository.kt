package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.db.mapper.PlanJson
import dev.trening.data.db.relation.PlanDayWithBlocks
import dev.trening.engine.model.Goal
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.session.SessionBlock
import dev.trening.engine.session.SessionDay
import dev.trening.engine.session.SessionItem
import dev.trening.engine.session.SetMark
import dev.trening.engine.session.dayProgress
import dev.trening.engine.session.daySetCount
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/** Prioriteti ciljeva iz revizije makrociklusa (zbir 100). */
data class HistoryPriorities(
    val maxPct: Int,
    val izdrzljivostPct: Int,
    val izgledPct: Int,
)

/** Završen ciklus (`completed` ili `aborted`) sa brojevima za listu; otvara se samo za čitanje (F10). */
data class HistoryCycle(
    val cycle: CycleEntity,
    /** Prioriteti revizije makrociklusa na kojoj je ciklus planiran. */
    val priorities: HistoryPriorities?,
    /** Lakat režim: bar jedan dan plana ima lakat fazu (engine je upisuje samo u lakat režimu). */
    val elbowMode: Boolean,
    val results: List<HistoryResult>,
    val sets: HistorySets,
)

/** Makrociklus sa bar jednim završenim ciklusom. */
data class HistoryMacrocycle(
    val macrocycle: MacrocycleEntity,
    val priorities: HistoryPriorities?,
    /** Razvojne nedelje završenih ciklusa po cilju (samo ciljevi sa nedeljama). */
    val developmentWeeks: Map<Goal, Int>,
    val sets: HistorySets,
    /** Najviši redni broj prvi. */
    val cycles: List<HistoryCycle>,
)

data class HistoryOverview(
    /** Najnoviji makrociklus prvi. */
    val macrocycles: List<HistoryMacrocycle>,
)

/**
 * Istorija (PRD F10): samo čitanje sačuvanih podataka u jednoj transakciji, bez engine-a i bez ponovnog
 * generisanja plana. Serije se broje istim funkcijama kao status dana (`engine.session`).
 */
class HistoryRepository(
    private val database: TreningDatabase,
) {
    private val cycles = database.cycleDao()
    private val macrocycles = database.macrocycleDao()
    private val plan = database.planDao()
    private val sessions = database.sessionDao()
    private val tests = database.testDao()

    fun observeOverview(): Flow<HistoryOverview> =
        database.invalidationTracker
            .createFlow(
                "macrocycle",
                "macrocycle_revision",
                "cycle",
                "test_battery",
                "test_observation",
                "plan_version",
                "plan_day",
                "plan_block",
                "plan_item",
                "session",
                "set_log",
            ).map { overview() }
            .distinctUntilChanged()

    suspend fun overview(): HistoryOverview =
        database.withTransaction {
            val closed = cycles.closedCycles()
            val groups = closed.groupBy { it.macrocycleId }
            val result =
                groups.mapNotNull { (macroId, list) ->
                    val macro = macrocycles.macrocycle(macroId) ?: return@mapNotNull null
                    val items = list.map { historyCycle(it) }
                    HistoryMacrocycle(
                        macrocycle = macro,
                        priorities = macrocycles.currentRevision(macroId)?.priorities(),
                        developmentWeeks = developmentWeeks(list),
                        sets = items.fold(HistorySets.EMPTY) { sum, item -> sum + item.sets },
                        cycles = items,
                    )
                }
            HistoryOverview(result.sortedByDescending { it.macrocycle.id })
        }

    private suspend fun historyCycle(cycle: CycleEntity): HistoryCycle {
        val performance = cyclePerformance(cycle)
        return HistoryCycle(
            cycle = cycle,
            priorities = macrocycles.macrocycleRevision(cycle.macrocycleRevisionId)?.priorities(),
            elbowMode = performance.elbowMode,
            results = results(cycle),
            sets = performance.sets,
        )
    }

    internal suspend fun cyclePerformance(
        cycle: CycleEntity,
        end: LocalDate = cycle.endDate ?: cycle.plannedEndDate,
    ): CyclePerformance {
        val baseline =
            plan
                .baseline(cycle.id)
                ?.let { plan.dayTreesOfVersion(it.id) }
                .orEmpty()
                .filter { it.day.date <= end }
        val current = plan.currentPlanDayTreesFrom(cycle.id, MIN_DATE).filter { it.day.date <= end }
        val performed = cycleSessions(cycle.id)
        return CyclePerformance(
            elbowMode =
                (baseline + current).any { it.day.elbowPhase != null } ||
                    performed.any { it.tree.day.elbowPhase != null },
            sets = sets(baseline, current, performed, end),
        )
    }

    private suspend fun results(cycle: CycleEntity): List<HistoryResult> {
        val start = cycle.initialBatteryId?.let { tests.observationsOf(it) }.orEmpty()
        val retest = cycle.retestBatteryId?.let { tests.observationsOf(it) }.orEmpty()
        return HistoryMath.compareResults(start, retest)
    }

    private suspend fun cycleSessions(cycleId: Long): List<PerformedDay> =
        sessions.sessionsOfCycle(cycleId).mapNotNull { session ->
            val tree = sessions.snapshotOfSession(session.id) ?: return@mapNotNull null
            PerformedDay(session.status, tree, sessions.setLogsOfSession(session.id))
        }

    private fun sets(
        baseline: List<PlanDayWithBlocks>,
        current: List<PlanDayWithBlocks>,
        performed: List<PerformedDay>,
        end: LocalDate,
    ): HistorySets {
        val snapshots = performed.filter { it.tree.day.date <= end }
        val snapshotDates = snapshots.map { it.tree.day.date }.toSet()
        val progress = snapshots.map { it to it.progress() }
        val adjustedPlanned =
            current.filter { it.day.date !in snapshotDates }.sumOf { daySetCount(it.toSessionDay().first) }
        val started = progress.filter { (day, _) -> day.status in STARTED }
        return HistorySets(
            baselineTotal = baseline.sumOf { daySetCount(it.toSessionDay().first) },
            adjustedTotal = adjustedPlanned + progress.sumOf { (_, p) -> p.required },
            performedTotal = started.sumOf { (_, p) -> p.required },
            done = progress.sumOf { (_, p) -> p.done },
        )
    }

    private fun developmentWeeks(list: List<CycleEntity>): Map<Goal, Int> =
        Goal.entries
            .associateWith { goal -> list.filter { it.goal == goal }.sumOf { it.developmentWeeks } }
            .filterValues { it > 0 }

    private fun MacrocycleRevisionEntity.priorities() =
        HistoryPriorities(priorityMaxPct, priorityIzdrzljivostPct, priorityIzgledPct)

    private class PerformedDay(
        val status: SessionStatus,
        val tree: PlanDayWithBlocks,
        val logs: List<SetLogEntity>,
    ) {
        fun progress() =
            tree.toSessionDay().let { (day, positions) ->
                val marks =
                    logs.filter { it.done }.mapNotNull { log ->
                        positions[log.planItemId]?.let { (block, item) -> SetMark(block, item, log.setIndex, true) }
                    }
                dayProgress(day, marks)
            }
    }

    private companion object {
        val MIN_DATE: LocalDate = LocalDate.of(2000, 1, 1)
        val STARTED = setOf(SessionStatus.IN_PROGRESS, SessionStatus.COMPLETED, SessionStatus.PARTIAL)
    }
}

internal data class CyclePerformance(
    val elbowMode: Boolean,
    val sets: HistorySets,
)

/** Dan kao snapshot sesije za brojanje serija plus mapa `plan_item.id` -> (pozicija bloka, pozicija stavke). */
internal fun PlanDayWithBlocks.toSessionDay(): Pair<SessionDay, Map<Long, Pair<Int, Int>>> {
    val positions = mutableMapOf<Long, Pair<Int, Int>>()
    val blocks =
        this.blocks.sortedBy { it.block.position }.map { entry ->
            val rows = entry.items.sortedBy(PlanItemEntity::position)
            rows.forEach { positions[it.id] = entry.block.position to it.position }
            SessionBlock(
                entry.block.position,
                entry.block.kind,
                entry.block.sets,
                PlanJson.decodeMeta(entry.block.metaJson),
                rows.map {
                    SessionItem(
                        it.position,
                        it.reps,
                        it.repsSchemeJson?.let(PlanJson::decodeInts),
                        it.durationSec,
                        it.cancelledFromSet,
                    )
                },
            )
        }
    return SessionDay(blocks) to positions
}
