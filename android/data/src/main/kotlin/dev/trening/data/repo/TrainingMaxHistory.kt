package dev.trening.data.repo

import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.WeekDraft
import dev.trening.engine.model.WeekKind
import dev.trening.engine.trainingmax.TrainingMaxEvidence
import java.time.LocalDate

/** Reads representative workout doses from their original session snapshots. */
internal class TrainingMaxHistory(
    private val db: TreningDatabase,
    private val cycleId: Long,
    private val weeks: List<PlanWeekEntity>,
) {
    private val sessions = db.sessionDao()
    private val tolerances = SessionTolerances(db)

    fun inRecovery(date: LocalDate): Boolean = weeks.any { it.weekKind in RECOVERY && date in it.startDate..it.endDate }

    suspend fun samples(date: LocalDate): Map<TestCode, List<TrainingMaxEvidence>> {
        val cutoff =
            weeks.lastOrNull { it.weekKind in RECOVERY && it.startDate <= date }?.endDate
                ?: date.minusDays(42)
        val recent =
            sessions.sessionsOfCycle(cycleId).filter {
                it.localDate > cutoff && it.localDate <= date && it.status in FINISHED && it.sessionRpe != null
            }
        return recent.flatMap { samplesOf(it) }.groupBy({ it.first }, { it.second })
    }

    private suspend fun samplesOf(session: SessionEntity): List<Pair<TestCode, TrainingMaxEvidence>> {
        val snapshot = sessions.snapshotOfSession(session.id) ?: return emptyList()
        val logs = sessions.setLogsOfSession(session.id).associateBy { it.planItemId to it.setIndex }
        val evidence = tolerances.evidence(session)
        val byBase =
            snapshot.blocks
                .filter { it.block.kind in SessionTolerances.RIR_KINDS }
                .flatMap { block ->
                    block.items.filter(SessionTolerances::isMain).mapNotNull { item ->
                        val base = item.baseCode ?: return@mapNotNull null
                        val indexes = tolerances.setIndexes(block, item)
                        val sets = indexes.mapNotNull { logs[item.id to it] }
                        if (sets.size != indexes.count()) return@mapNotNull null
                        val targetRir = item.targetRir ?: 2
                        val gap = sets.lastOrNull { it.done && it.isRirReference }?.rir?.minus(targetRir)
                        base to Measurement(sets, gap)
                    }
                }.groupBy({ it.first }, { it.second })
        return byBase.mapNotNull { (base, measurements) ->
            val sets = measurements.flatMap { it.sets }.filter { (it.targetReps ?: 0) > 0 }
            val planned = sets.sumOf { it.targetReps ?: 0 }
            val gap = measurements.mapNotNull { it.rirGap }.minOrNull()
            if (planned == 0 || gap == null) return@mapNotNull null
            // Don't let extra reps from one set hide a missed prescribed set in an exposure.
            val actual = sets.sumOf { minOf(it.completedReps(), it.targetReps ?: 0) }
            val tolerance =
                evidence.toTolerance().copy(
                    performanceRatio = actual.toDouble() / planned,
                    worseRir = gap < 0,
                )
            base to TrainingMaxEvidence(tolerance, evidence.weekKind, session.readinessStatus, evidence.facts, gap)
        }
    }

    /** A finished, tolerated week whose execution establishes at least the saved snapshot dose. */
    suspend fun toleratedWeekBefore(date: LocalDate): WeekDraft? {
        val week = weeks.lastOrNull { it.weekKind == WeekKind.TRENING && it.endDate < date } ?: return null
        val planned = db.planDao().currentWeekDays(cycleId, week.weekIndex).filter { it.dayType in TRAINING_DAY_TYPES }
        val days =
            planned.map { day ->
                val session = sessions.sessionOn(day.date)?.takeIf { it.cycleId == cycleId } ?: return null
                if (session.status != SessionStatus.COMPLETED) return null
                val evidence = tolerances.evidence(session)
                if (evidence.modified || !evidence.facts.confirmedTolerated) return null
                val snapshot = sessions.snapshotOfSession(session.id) ?: return null
                val logs = sessions.setLogsOfSession(session.id).associateBy { it.planItemId to it.setIndex }
                val fullyEarned =
                    snapshot.blocks.all { block ->
                        block.items.all { item ->
                            tolerances.setIndexes(block, item).all { index ->
                                logs[item.id to index]?.let { it.done && it.completedReps() >= (it.targetReps ?: 0) } ==
                                    true
                            }
                        }
                    }
                if (!fullyEarned) return null
                snapshot.toDraftDay(WeekKind.TRENING)
            }
        if (days.isEmpty()) return null
        return WeekDraft(week.weekIndex, WeekKind.TRENING, week.templateWeek, days)
    }

    private data class Measurement(
        val sets: List<SetLogEntity>,
        val rirGap: Int?,
    )

    private companion object {
        val FINISHED = setOf(SessionStatus.COMPLETED, SessionStatus.PARTIAL)
        val RECOVERY =
            setOf(
                WeekKind.DELOAD,
                WeekKind.LAKAT_DELOAD,
                WeekKind.REAKTIVNI_DELOAD,
                WeekKind.TAPER,
                WeekKind.BRIDGE,
            )
    }
}

private fun SetLogEntity.completedReps(): Int = if (done) actualReps ?: targetReps ?: 0 else 0
