package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.PlanAdjustmentEntity
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.db.relation.PlanDayWithBlocks
import dev.trening.data.progress.AccessorySeries
import dev.trening.data.progress.buildAccessorySeries
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TestCode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.LocalDate

data class StoredPlanCycle(
    val cycle: CycleEntity,
    val weeks: List<PlanWeekEntity>,
    val completedSessions: Int,
)

data class StoredPlanWeek(
    val week: PlanWeekEntity,
    val days: List<StoredPlanDaySummary>,
)

data class StoredPlanDaySummary(
    val day: PlanDayEntity,
    val status: SessionStatus,
)

/** Jedan dan mesečnog kalendara: važeći dan plana i status za prikaz (kao u [StoredPlanDaySummary]). */
data class CalendarDaySummary(
    val date: LocalDate,
    val cycleId: Long,
    val day: PlanDayEntity,
    val status: SessionStatus,
)

data class StoredPlanDose(
    val tree: PlanDayWithBlocks,
    val trainingMaxBases: Set<TestCode>,
    val adjustments: List<PlanAdjustmentEntity>,
    val sourceTree: PlanDayWithBlocks? = null,
)

data class StoredPlanDay(
    val summary: StoredPlanDaySummary,
    val baseline: StoredPlanDose?,
    val adjusted: StoredPlanDose,
    val actual: List<SetLogEntity>,
    val accessories: List<AccessorySeries> = emptyList(),
)

/** Prikaz samo čita sačuvane podatke. Svi nivoi jednog prikaza dolaze iz iste transakcije. */
class PlanRepository(
    private val database: TreningDatabase,
) {
    private val cycles = database.cycleDao()
    private val plan = database.planDao()
    private val sessions = database.sessionDao()

    fun observeCycle(cycleId: Long? = null): Flow<StoredPlanCycle?> =
        observe("cycle", "plan_week", "plan_day", "plan_version", "session") {
            val cycle = if (cycleId == null) cycles.activeCycle() else cycles.cycle(cycleId)
            if (cycle == null) return@observe null
            val weeks = plan.currentPlanWeeks(cycle.id)
            val completed =
                if (weeks.isEmpty()) {
                    0
                } else {
                    sessions
                        .sessionsInRange(cycle.id, weeks.first().startDate, weeks.last().endDate)
                        .count { it.status == SessionStatus.COMPLETED }
                }
            StoredPlanCycle(cycle, weeks, completed)
        }

    fun observeWeek(
        cycleId: Long,
        index: Int,
    ): Flow<StoredPlanWeek?> =
        observe("plan_day", "plan_week", "plan_version", "session") {
            val week = plan.currentPlanWeek(cycleId, index) ?: return@observe null
            val baselineId = plan.baseline(cycleId)?.id
            val sessionsByDate =
                sessions
                    .sessionsInRange(
                        cycleId,
                        week.startDate,
                        week.endDate,
                    ).associateBy { it.localDate }
            val days =
                plan.currentWeekDays(cycleId, index).map { day ->
                    val status = sessionsByDate[day.date]?.status
                    StoredPlanDaySummary(day, displayStatus(day, baselineId, status))
                }
            StoredPlanWeek(week, days)
        }

    /**
     * Važeći dani datih ciklusa u opsegu [from]..[to] (uključivo), po datumu. Kad se dva ciklusa preklapaju na
     * isti datum, važi veći `cycleId`, isto kao `PlanDao.currentPlanDayOn`.
     */
    fun observeCalendar(
        cycleIds: List<Long>,
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<CalendarDaySummary>> =
        observe("plan_day", "plan_week", "plan_version", "session") {
            val byDate = sortedMapOf<LocalDate, CalendarDaySummary>()
            if (from <= to) {
                // Rastući redosled: kasniji (veći) ciklus prepisuje raniji na istom datumu.
                for (cycleId in cycleIds.distinct().sorted()) {
                    val baselineId = plan.baseline(cycleId)?.id
                    val sessionsByDate = sessions.sessionsInRange(cycleId, from, to).associateBy { it.localDate }
                    for (day in plan.currentPlanDays(cycleId, from, to)) {
                        val status = displayStatus(day, baselineId, sessionsByDate[day.date]?.status)
                        byDate[day.date] = CalendarDaySummary(day.date, cycleId, day, status)
                    }
                }
            }
            byDate.values.toList()
        }

    /** Ciklus čiji važeći plan sadrži [date] (kod preklapanja veći `cycleId`); `null` kad datum nema plan. */
    suspend fun cycleIdOn(date: LocalDate): Long? = plan.currentPlanDayOn(date)?.cycleId

    fun observeDay(
        date: LocalDate,
        cycleId: Long? = null,
    ): Flow<StoredPlanDay?> =
        observe(
            "cycle",
            "plan_version",
            "plan_version_training_max",
            "plan_day",
            "plan_block",
            "plan_item",
            "session",
            "set_log",
            "plan_adjustment",
        ) {
            val id = cycleId ?: cycles.activeCycle()?.id ?: return@observe null
            val current = plan.currentPlanDayTree(id, date) ?: return@observe null
            val baselineVersion = plan.baseline(id)?.id
            val baseline =
                baselineVersion?.let {
                    if (current.day.planVersionId == it) current else plan.planDayTreeOfVersion(it, date)
                }
            val session = sessions.sessionOn(date)?.takeIf { it.cycleId == id }
            val snapshot = session?.let { sessions.snapshotOfSession(it.id) }
            val source =
                snapshot
                    ?.day
                    ?.sourcePlanDayId
                    ?.takeIf { it != current.day.id }
                    ?.let { plan.planDayTree(it) } ?: current
            val adjusted = if (snapshot == null) storedDose(current) else storedDose(snapshot, source)
            StoredPlanDay(
                summary =
                    StoredPlanDaySummary(
                        adjusted.tree.day,
                        displayStatus(source.day, baselineVersion, session?.status),
                    ),
                baseline = baseline?.let { storedDose(it) },
                adjusted = adjusted,
                actual = session?.let { sessions.setLogsOfSession(it.id) }.orEmpty(),
                accessories = accessoryTrends(adjusted.tree, date),
            )
        }

    private suspend fun accessoryTrends(
        tree: PlanDayWithBlocks,
        date: LocalDate,
    ): List<AccessorySeries> {
        val exercises =
            tree.blocks
                .flatMap { it.items }
                .filter { it.role == ItemRole.ACCESSORY }
                .map { it.exerciseCode }
                .toSet()
        if (exercises.isEmpty()) return emptyList()
        val sets = database.progressDao().accessorySets(cycleId = tree.day.cycleId, through = date)
        return buildAccessorySeries(sets.filter { it.exerciseCode in exercises })
    }

    private suspend fun storedDose(
        tree: PlanDayWithBlocks,
        source: PlanDayWithBlocks? = null,
    ): StoredPlanDose =
        StoredPlanDose(
            tree,
            plan.trainingMaxesOfVersion(tree.day.planVersionId).map { it.baseCode }.toSet(),
            buildList {
                val versionAdjustments = sessions.adjustmentsOfVersion(tree.day.planVersionId)
                addAll(
                    versionAdjustments.filter {
                        it.planDayId == null && it.planBlockId == null &&
                            it.planItemId == null
                    },
                )
                if (source != null) addAll(sessions.adjustmentsOfDay(source.day.id))
                addAll(sessions.adjustmentsOfDay(tree.day.id))
            },
            source,
        )

    private fun displayStatus(
        day: PlanDayEntity,
        baselineVersion: Long?,
        status: SessionStatus?,
    ): SessionStatus =
        when (status) {
            null, SessionStatus.PLANNED, SessionStatus.READY ->
                if (baselineVersion != null && day.planVersionId != baselineVersion) {
                    SessionStatus.ADJUSTED
                } else {
                    SessionStatus.PLANNED
                }
            else -> status
        }

    private fun <T> observe(
        vararg tables: String,
        read: suspend () -> T,
    ): Flow<T> =
        database.invalidationTracker
            .createFlow(*tables)
            .map { database.withTransaction { read() } }
            .distinctUntilChanged()
}
