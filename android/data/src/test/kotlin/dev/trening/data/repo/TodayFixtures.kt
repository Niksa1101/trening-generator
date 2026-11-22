package dev.trening.data.repo

import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.PlanFixtures
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.PlanAdjustmentEntity
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.WizardDraftEntity
import dev.trening.data.db.mapper.PlanJson
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.AdjustmentScope
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.Dose
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind
import kotlinx.coroutines.runBlocking
import java.time.LocalDate

/** Svet za testove "Danas": aktivan makrociklus, ciklus i potvrđen plan sa jednim važećim danom na [TODAY]. */
internal object TodayFixtures {
    val TODAY: LocalDate = LocalDate.parse("2026-11-16")
    private val NOW = MacrocycleFixtures.NOW

    data class World(
        val base: PlanFixtures.Cycle,
        val revision: Long,
        val version: Long,
        val week: Long,
        val day: Long,
    )

    fun insert(
        db: TreningDatabase,
        macrocycle: MacrocycleStatus = MacrocycleStatus.ACTIVE,
        cycle: CycleStatus = CycleStatus.TRAINING,
        dayType: DayType = DayType.UPPER,
        weekKind: WeekKind = WeekKind.TRENING,
        weekIndex: Int = 1,
    ): World =
        runBlocking {
            val rule = db.profileDao().insertRuleConfig(MacrocycleFixtures.ruleConfig())
            val macro = db.macrocycleDao().insertMacrocycle(MacrocycleFixtures.macrocycle(macrocycle))
            val revision =
                db.macrocycleDao().insertMacrocycleRevision(
                    MacrocycleFixtures.revision(macro, rule, 1, DecisionStatus.CONFIRMED),
                )
            val cycleId = db.cycleDao().insertCycle(MacrocycleFixtures.cycle(macro, revision, 1, cycle))
            val base = PlanFixtures.Cycle(rule, macro, cycleId)
            val plan = db.planDao()
            val version = plan.insertPlanVersion(PlanFixtures.newVersion(base, status = DecisionStatus.CONFIRMED))
            val week =
                plan.insertPlanWeek(
                    PlanFixtures.newWeek(version, cycleId, weekIndex).copy(weekKind = weekKind, startDate = TODAY),
                )
            val day = plan.insertPlanDay(day(version, week, cycleId, TODAY, dayType, weekIndex))
            plan.activateDaysOfVersion(version)
            World(base, revision, version, week, day)
        }

    fun day(
        version: Long,
        week: Long,
        cycle: Long,
        date: LocalDate,
        type: DayType,
        weekIndex: Int = 1,
    ): PlanDayEntity =
        PlanFixtures.newDay(version, week, cycle, date).copy(
            weekIndex = weekIndex,
            dayType = type,
            dayRole = roleOf(type),
            title = if (type == DayType.ODMOR) "Odmor" else "Gornji deo tela",
        )

    private fun roleOf(type: DayType): TrainingDayRole =
        when (type) {
            DayType.ODMOR -> TrainingDayRole.REST
            DayType.TEST -> TrainingDayRole.TEST
            else -> TrainingDayRole.PERFORMANCE
        }

    /** Dodaje dan plana (važeći) u istu nedelju i verziju. */
    fun addDay(
        db: TreningDatabase,
        world: World,
        date: LocalDate,
        type: DayType,
    ): Long =
        runBlocking {
            val id = db.planDao().insertPlanDay(day(world.version, world.week, world.base.cycle, date, type))
            db.planDao().activateDaysOfVersion(world.version)
            id
        }

    fun session(
        db: TreningDatabase,
        world: World,
        date: LocalDate = TODAY,
        status: SessionStatus = SessionStatus.PLANNED,
        rpe: Int? = null,
    ): SessionEntity =
        runBlocking {
            val entity =
                PlanFixtures
                    .newSession(world.base, world.day, date)
                    .copy(status = status, sessionRpe = rpe, endedAt = if (rpe != null) NOW else null)
            val id = db.sessionDao().insertSession(entity)
            checkNotNull(db.sessionDao().session(id))
        }

    /** Izmena sesije (`session_id`) ili izmena dana revizije plana (`plan_version_id` + `plan_day_id`). */
    fun adjustment(
        db: TreningDatabase,
        world: World,
        reason: ReasonCode = ReasonCode.READINESS_YELLOW_SINGLE,
        session: SessionEntity? = null,
        before: Dose? = null,
        after: Dose? = null,
    ) = runBlocking {
        db.sessionDao().insertPlanAdjustment(
            PlanAdjustmentEntity(
                sessionId = session?.id,
                planVersionId = world.version.takeIf { session == null },
                scope = AdjustmentScope.SESSION,
                action = AdjustmentAction.REDUCE_SETS,
                planDayId = world.day.takeIf { session == null },
                reasonCode = reason,
                source = ChangeSource.ENGINE,
                beforeJson = PlanJson.encodeDose(before),
                afterJson = PlanJson.encodeDose(after),
                createdAt = NOW,
            ),
        )
    }

    fun wizardDraft(db: TreningDatabase) =
        runBlocking {
            db.profileDao().insertWizardDraft(
                WizardDraftEntity(completionKey = "draft-1", startedAt = NOW, updatedAt = NOW),
            )
        }
}
