package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.progress.CycleVolume
import dev.trening.data.progress.CycleVolumeInput
import dev.trening.data.progress.CycleWeeks
import dev.trening.data.progress.ProgressSnapshot
import dev.trening.data.progress.buildAccessorySeries
import dev.trening.data.progress.buildCycleVolume
import dev.trening.data.progress.buildPainSeries
import dev.trening.data.progress.buildPriorityWeeks
import dev.trening.data.progress.buildTestSeries
import dev.trening.data.progress.buildToleratedSeries
import dev.trening.data.progress.buildTrainingMaxSeries
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/**
 * Statistika za tab Napredak (PRD F22): čita samo sačuvane zapise, u jednoj transakciji, i nikad ne zove engine
 * pipeline (ne generiše plan, ne računa nove baze). [today] je ulaz: nedelje koje još nisu počele se ne prikazuju.
 */
class ProgressReader(
    private val database: TreningDatabase,
) {
    private val progress = database.progressDao()
    private val plan = database.planDao()
    private val macrocycles = database.macrocycleDao()

    suspend fun read(today: LocalDate): ProgressSnapshot = database.withTransaction { readNow(today) }

    fun observe(today: LocalDate): Flow<ProgressSnapshot> =
        database.invalidationTracker
            .createFlow(*TABLES)
            .map { read(today) }
            .distinctUntilChanged()

    private suspend fun readNow(today: LocalDate): ProgressSnapshot {
        val cycles = progress.nonDiscardedCycles()
        val started = progress.startedCycles().map { it.id }.toSet()
        val volume = mutableListOf<CycleVolume>()
        val priorityInput = mutableListOf<CycleWeeks>()
        for (cycle in cycles) {
            val weeks = plan.currentPlanWeeks(cycle.id)
            val sessions = progress.sessionsOfCycle(cycle.id)
            priorityInput += CycleWeeks(cycle, weeks, sessions)
            if (cycle.id !in started || weeks.isEmpty()) continue
            val baselineId = plan.baseline(cycle.id)?.id
            volume +=
                buildCycleVolume(
                    CycleVolumeInput(
                        cycle = cycle,
                        weeks = weeks,
                        baselineDays = baselineId?.let { progress.dayTreesOfVersion(it) }.orEmpty(),
                        currentDays = progress.currentDayTrees(cycle.id),
                        snapshots = progress.snapshotTrees(cycle.id),
                        sessions = sessions,
                        setLogs = progress.setLogsOfCycle(cycle.id),
                    ),
                    today,
                )
        }
        val macrocycle = macrocycles.activeMacrocycle()
        val revision = macrocycle?.let { macrocycles.currentRevision(it.id) }
        return ProgressSnapshot(
            tests = buildTestSeries(progress.lockedObservations()),
            trainingMaxes = buildTrainingMaxSeries(progress.confirmedTrainingMaxes()),
            pain = buildPainSeries(progress.painLogs()),
            tolerated = buildToleratedSeries(progress.toleratedReferences()),
            volume = volume.reversed(),
            accessories = buildAccessorySeries(progress.accessorySets()),
            priorities = buildPriorityWeeks(priorityInput, revision),
        )
    }

    private companion object {
        val TABLES =
            arrayOf(
                "test_observation",
                "test_battery",
                "training_max_revision",
                "pain_log",
                "tolerated_reference",
                "cycle",
                "plan_week",
                "plan_day",
                "plan_block",
                "plan_item",
                "plan_version",
                "session",
                "set_log",
                "macrocycle",
                "macrocycle_revision",
            )
    }
}
