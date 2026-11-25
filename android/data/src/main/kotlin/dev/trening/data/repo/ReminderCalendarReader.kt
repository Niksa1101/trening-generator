package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.SessionStatus
import java.time.LocalDate

data class ReminderCalendar(
    val trainingDates: List<LocalDate>,
    val elbowUpperDates: List<LocalDate>,
)

/** Sirovi datumi dobijeni iz iste slike baze. U DataStore ide samo raspored alarma. */
class ReminderCalendarReader(
    private val db: TreningDatabase,
) {
    suspend fun read(
        today: LocalDate,
        through: LocalDate,
    ): ReminderCalendar =
        db.withTransaction {
            val plan = db.planDao()
            val sessions = db.sessionDao()
            val active = db.cycleDao().activeCycle()?.takeIf { it.status !in SUSPENDED_STATUSES }
            val days = active?.let { plan.currentPlanDays(it.id, today, through) }.orEmpty()
            val todaySession = sessions.sessionOn(today)?.status
            val needsCheckIn = todaySession in CHECK_IN_STATUSES && sessions.readinessOn(today) == null
            val training =
                days
                    .filter { it.dayType in TRAINING_TYPES && (it.date != today || needsCheckIn) }
                    .map { it.date }
            val elbowActive = db.injuryDao().activeInjury(BodyRegion.ELBOW)?.status == InjuryStatus.ACTIVE
            val elbowUpper =
                if (elbowActive) {
                    buildList {
                        val yesterday = today.minusDays(1)
                        if (db.todayDao().trainingDatesMissingMorningPain(yesterday, yesterday).isNotEmpty()) {
                            val previousSession = sessions.sessionOn(yesterday)
                            val previousDay = previousSession?.let { plan.planDay(it.planDayId) }
                            if (previousDay?.dayType == DayType.UPPER) add(yesterday)
                        }
                        days
                            .filter {
                                it.dayType == DayType.UPPER &&
                                    (it.date != today || todaySession != SessionStatus.SKIPPED)
                            }.forEach { add(it.date) }
                    }
                } else {
                    emptyList()
                }
            ReminderCalendar(training, elbowUpper)
        }

    private companion object {
        val TRAINING_TYPES = setOf(DayType.UPPER, DayType.NOGE)
        val SUSPENDED_STATUSES = setOf(CycleStatus.PAUSED, CycleStatus.ASSESSMENT_REQUIRED)
        val CHECK_IN_STATUSES = setOf(null, SessionStatus.PLANNED, SessionStatus.READY, SessionStatus.ADJUSTED)
    }
}
