package dev.trening.data.progress

import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.engine.model.Goal
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.WeekKind

// T066 (PRD F10, F22): broj nedelja po prioritetima (ciljevima). "Odrađena" je razvojna nedelja u kojoj je bar
// jedan trening završen ili delimično završen; nedelja bez treninga zbog prilagođavanja nije kazna, samo se ne broji.

/** Plan nedelja jednog ciklusa za [buildPriorityWeeks]. */
class CycleWeeks(
    val cycle: CycleEntity,
    val weeks: List<PlanWeekEntity>,
    val sessions: List<SessionEntity>,
)

fun buildPriorityWeeks(
    cycles: List<CycleWeeks>,
    revision: MacrocycleRevisionEntity?,
): List<PriorityWeeks> {
    val targets =
        revision
            ?.let {
                mapOf(
                    Goal.MAX to it.priorityMaxPct,
                    Goal.IZDRZLJIVOST to it.priorityIzdrzljivostPct,
                    Goal.IZGLED to it.priorityIzgledPct,
                )
            }.orEmpty()
    return Goal.entries
        .map { goal ->
            val ofGoal = cycles.filter { it.cycle.goal == goal }
            PriorityWeeks(
                goal = goal,
                plannedWeeks = ofGoal.sumOf { it.cycle.developmentWeeks },
                trainedWeeks = ofGoal.sumOf { trainedWeeks(it) },
                targetPct = targets[goal],
            )
        }.filter { it.plannedWeeks > 0 || it.trainedWeeks > 0 || (it.targetPct ?: 0) > 0 }
}

private fun trainedWeeks(entry: CycleWeeks): Int =
    entry.weeks.count { week ->
        week.weekKind == WeekKind.TRENING &&
            entry.sessions.any {
                it.localDate in week.startDate..week.endDate &&
                    (it.status == SessionStatus.COMPLETED || it.status == SessionStatus.PARTIAL)
            }
    }
