package dev.trening.app.feature.danas

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.entity.PainLogEntity
import dev.trening.data.db.entity.PlanBlockEntity
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.PlanVersionEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.entity.ReadinessLogEntity
import dev.trening.data.db.entity.RuleConfigEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.InjuryActivationSource
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PlanVersionKind
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.Side
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind
import kotlinx.coroutines.runBlocking
import java.time.Instant
import java.time.LocalDate

/**
 * Baza sa podacima za oko 52 nedelje (T060, PRD 7): makrociklus sa 4 ciklusa (3 završena po 13 nedelja i tekući od
 * 26 nedelja oko današnjeg dana), potvrđen plan za svaki, blokovi i stavke, odrađene sesije, check-in-ovi i bol lakta.
 * "Danas" je [TODAY]; sve ostalo je istorija i budući plan.
 */
internal object Danas52Weeks {
    val TODAY: LocalDate = LocalDate.of(2026, 11, 16)
    const val WEEKS_PAST_CYCLE = 13
    private const val CURRENT_CYCLE_WEEKS = 26
    private const val HASH_LENGTH = 64
    private val NOW = Instant.parse("2026-11-16T07:00:00Z")

    /** Dani u nedelji: gornji, odmor, noge, gornji, odmor, noge, odmor. */
    private val WEEK_PATTERN =
        listOf(DayType.UPPER, DayType.ODMOR, DayType.NOGE, DayType.UPPER, DayType.ODMOR, DayType.NOGE, DayType.ODMOR)

    fun insert(db: TreningDatabase) {
        runBlocking { db.withTransaction { insertAll(db) } }
    }

    private suspend fun insertAll(db: TreningDatabase) {
        val rule = db.profileDao().insertRuleConfig(RuleConfigEntity(configHash = "perf", createdAt = NOW))
        val start = TODAY.minusWeeks((3 * WEEKS_PAST_CYCLE + WEEKS_PAST_CYCLE).toLong())
        val macrocycle =
            db.macrocycleDao().insertMacrocycle(
                MacrocycleEntity(
                    status = MacrocycleStatus.ACTIVE,
                    horizonWeeks = 52,
                    startDate = start,
                    targetEndDate = start.plusWeeks(52),
                    createdAt = NOW,
                ),
            )
        val revision = db.macrocycleDao().insertMacrocycleRevision(revision(macrocycle, rule))
        var cycleStart = start
        for (sequence in 1..4) {
            val current = sequence == 4
            val weeks = if (current) CURRENT_CYCLE_WEEKS else WEEKS_PAST_CYCLE
            val status = if (current) CycleStatus.TRAINING else CycleStatus.COMPLETED
            insertCycle(db, macrocycle, revision, rule, sequence, status, cycleStart, weeks)
            cycleStart = cycleStart.plusWeeks(weeks.toLong())
            if (!current) continue
            logPain(db, db.injuryDao().insertInjuryState(injury()))
        }
    }

    @Suppress("LongParameterList")
    private suspend fun insertCycle(
        db: TreningDatabase,
        macrocycle: Long,
        revision: Long,
        rule: Long,
        sequence: Int,
        status: CycleStatus,
        start: LocalDate,
        weeks: Int,
    ): Long {
        val end = start.plusWeeks(weeks.toLong()).minusDays(1)
        val cycle =
            db.cycleDao().insertCycle(
                CycleEntity(
                    macrocycleId = macrocycle,
                    macrocycleRevisionId = revision,
                    sequenceNo = sequence,
                    goal = Goal.MAX,
                    templateId = TemplateId.ZIMSKI,
                    templateVersion = "perf_v1",
                    status = status,
                    developmentWeeks = minOf(weeks, MAX_DEVELOPMENT_WEEKS),
                    plannedStartDate = start,
                    plannedEndDate = end,
                    startDate = start,
                    planMarker = EntityMarkers.planCycle(status),
                    activeMarker = EntityMarkers.activeCycle(status),
                    createdAt = NOW,
                ),
            )
        val version = db.planDao().insertPlanVersion(planVersion(cycle, rule))
        for (week in 0 until weeks) {
            val weekStart = start.plusWeeks(week.toLong())
            val weekId =
                db.planDao().insertPlanWeek(
                    PlanWeekEntity(
                        planVersionId = version,
                        cycleId = cycle,
                        weekIndex = week + 1,
                        weekKind = if (week % DELOAD_EVERY == DELOAD_EVERY - 1) WeekKind.DELOAD else WeekKind.TRENING,
                        startDate = weekStart,
                        endDate = weekStart.plusDays(6),
                    ),
                )
            insertWeek(db, cycle, version, weekId, week + 1, weekStart)
        }
        db.planDao().activateDaysOfVersion(version)
        return cycle
    }

    private suspend fun insertWeek(
        db: TreningDatabase,
        cycle: Long,
        version: Long,
        week: Long,
        weekIndex: Int,
        weekStart: LocalDate,
    ) {
        WEEK_PATTERN.forEachIndexed { offset, type ->
            val date = weekStart.plusDays(offset.toLong())
            val day =
                db.planDao().insertPlanDay(
                    PlanDayEntity(
                        cycleId = cycle,
                        planVersionId = version,
                        planWeekId = week,
                        date = date,
                        weekIndex = weekIndex,
                        dayType = type,
                        dayRole = if (type == DayType.ODMOR) TrainingDayRole.REST else TrainingDayRole.PERFORMANCE,
                        title = if (type == DayType.ODMOR) "Odmor" else "Dan treninga",
                    ),
                )
            if (type == DayType.ODMOR) return@forEachIndexed
            insertBlocks(db, day)
            if (date.isBefore(TODAY)) completeSession(db, cycle, day, date)
        }
    }

    private suspend fun insertBlocks(
        db: TreningDatabase,
        day: Long,
    ) {
        for (position in 0 until BLOCKS_PER_DAY) {
            val block =
                db.planDao().insertPlanBlock(
                    PlanBlockEntity(
                        planDayId = day,
                        position = position,
                        kind = BlockKind.RAVNE,
                        sets = 3,
                        restKind = RestKind.FIKSNA,
                        restSec = 90,
                    ),
                )
            for (item in 0 until ITEMS_PER_BLOCK) {
                db.planDao().insertPlanItem(
                    PlanItemEntity(planBlockId = block, position = item, exerciseCode = "zgib", reps = 5),
                )
            }
        }
    }

    private suspend fun completeSession(
        db: TreningDatabase,
        cycle: Long,
        day: Long,
        date: LocalDate,
    ) {
        db.sessionDao().insertSession(
            SessionEntity(
                cycleId = cycle,
                localDate = date,
                planDayId = day,
                status = SessionStatus.COMPLETED,
                sessionRpe = 7,
                createdAt = NOW,
                updatedAt = NOW,
            ),
        )
        db.sessionDao().insertReadinessLog(
            ReadinessLogEntity(
                localDate = date,
                status = ReadinessStatus.GREEN,
                inputCompletenessPct = 100,
                engineVersion = "perf",
                ruleConfigId = 1,
                createdAt = NOW,
                updatedAt = NOW,
            ),
        )
    }

    private suspend fun logPain(
        db: TreningDatabase,
        injury: Long,
    ) {
        for (back in 1..PAIN_DAYS) {
            db.injuryDao().insertPainLog(
                PainLogEntity(
                    referenceDate = TODAY.minusDays(back.toLong()),
                    moment = PainMoment.TOKOM,
                    region = BodyRegion.ELBOW,
                    side = Side.DESNI,
                    location = PainLocation.SPOLJA,
                    score = 2,
                    injuryStateId = injury,
                    loggedAt = NOW,
                    updatedAt = NOW,
                ),
            )
        }
    }

    private fun injury() =
        InjuryStateEntity(
            region = BodyRegion.ELBOW,
            activationSource = InjuryActivationSource.REPORT_PROBLEM,
            activatedOn = TODAY.minusWeeks(4),
            activatedAt = NOW,
            createdAt = NOW,
            updatedAt = NOW,
        )

    private fun revision(
        macrocycle: Long,
        rule: Long,
    ) = MacrocycleRevisionEntity(
        macrocycleId = macrocycle,
        revisionNo = 1,
        status = DecisionStatus.CONFIRMED,
        reasonCode = ReasonCode.INITIAL_PLAN,
        source = ChangeSource.ENGINE,
        priorityMaxPct = 100,
        priorityIzdrzljivostPct = 0,
        priorityIzgledPct = 0,
        horizonWeeks = 52,
        plannedEndDate = TODAY.plusWeeks(52),
        plannedCyclesJson = "[]",
        explanation = "Perf",
        engineVersion = "perf",
        ruleConfigId = rule,
        inputsJson = "{}",
        inputsHash = "a".repeat(HASH_LENGTH),
        basedOnVersion = 1,
        openMarker = null,
        proposedAt = NOW,
    )

    private fun planVersion(
        cycle: Long,
        rule: Long,
    ) = PlanVersionEntity(
        cycleId = cycle,
        revisionNo = 1,
        kind = PlanVersionKind.BASELINE,
        status = DecisionStatus.CONFIRMED,
        effectiveFrom = TODAY,
        reasonCode = ReasonCode.INITIAL_PLAN,
        source = ChangeSource.ENGINE,
        engineVersion = "perf",
        templateVersion = "perf_v1",
        ruleConfigId = rule,
        inputsJson = "{}",
        inputsHash = "a".repeat(HASH_LENGTH),
        outputHash = "b".repeat(HASH_LENGTH),
        basedOnVersion = 1,
        proposedAt = NOW,
    )

    private const val BLOCKS_PER_DAY = 5
    private const val ITEMS_PER_BLOCK = 2
    private const val DELOAD_EVERY = 4
    private const val PAIN_DAYS = 28
    private const val MAX_DEVELOPMENT_WEEKS = 12
}
