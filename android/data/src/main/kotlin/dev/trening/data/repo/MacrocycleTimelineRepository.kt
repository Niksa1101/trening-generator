package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.mapper.decodePlannedCycles
import dev.trening.engine.periodization.PlannedCycle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException

/** Jedan neodbačen ciklus makrociklusa: red, okvirni oblik iz važeće revizije i sačuvane nedelje plana. */
data class StoredTimelineCycle(
    val cycle: CycleEntity,
    /** Isti redni broj u `planned_cycles_json` važeće revizije; `null` kad revizija nema taj ciklus. */
    val planned: PlannedCycle?,
    /** Važeće nedelje plana (prazno dok ciklus nema plan, npr. okvirni ciklus). */
    val weeks: List<PlanWeekEntity>,
    val hasSessionInProgress: Boolean = false,
)

data class StoredTimeline(
    val macrocycle: MacrocycleEntity,
    val revision: MacrocycleRevisionEntity?,
    val cycles: List<StoredTimelineCycle>,
)

/**
 * Čitanje makrociklusa za vremensku liniju Plana (T067, PRD F4.3). Samo čita sačuvano stanje; datume okvirnih
 * ciklusa računa prikaz (`:app`), jer zavise od današnjeg datuma i od pomeranja aktivnog ciklusa.
 */
class MacrocycleTimelineRepository(
    private val database: TreningDatabase,
) {
    private val macrocycles = database.macrocycleDao()
    private val cycles = database.cycleDao()
    private val plan = database.planDao()
    private val sessions = database.sessionDao()

    /** Aktivan makrociklus, a kad ga nema, poslednji (završen ili arhiviran); `null` bez ijednog. */
    fun observe(): Flow<StoredTimeline?> =
        database.invalidationTracker
            .createFlow(
                "macrocycle",
                "macrocycle_revision",
                "cycle",
                "plan_week",
                "plan_day",
                "plan_version",
                "session",
            ).map { database.withTransaction { read() } }
            .distinctUntilChanged()

    private suspend fun read(): StoredTimeline? {
        val macrocycle = macrocycles.activeMacrocycle() ?: macrocycles.allMacrocycles().firstOrNull() ?: return null
        val revision = macrocycles.currentRevision(macrocycle.id)
        val planned = revision?.let(::plannedCycles).orEmpty().associateBy { it.ordinal }
        val stored =
            cycles.plannedCyclesOf(macrocycle.id).map { cycle ->
                StoredTimelineCycle(
                    cycle,
                    planned[cycle.sequenceNo],
                    plan.currentPlanWeeks(cycle.id),
                    sessions.hasSessionInProgress(cycle.id),
                )
            }
        return StoredTimeline(macrocycle, revision, stored)
    }

    private fun plannedCycles(revision: MacrocycleRevisionEntity): List<PlannedCycle> =
        try {
            decodePlannedCycles(revision.plannedCyclesJson)
        } catch (_: SerializationException) {
            // Zapis druge verzije engine-a: prikaz ostaje bez okvirnih faza, ništa se ne loguje (zdravstveni podaci).
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        }
}
