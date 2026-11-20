package dev.trening.app.feature.plan

import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.entity.PlanAdjustmentEntity
import dev.trening.data.db.entity.PlanBlockEntity
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.PlanVersionEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.entity.RuleConfigEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.db.entity.TrainingMaxRevisionEntity
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.AdjustmentScope
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.Goal
import dev.trening.engine.model.PlanLayer
import dev.trening.engine.model.PlanVersionKind
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TmReason
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind
import java.time.Instant
import java.time.LocalDate

internal object PlanScreenFixture {
    val date: LocalDate = LocalDate.of(2026, 11, 16)
    private val now = Instant.parse("2026-11-16T10:00:00Z")

    suspend fun insert(database: TreningDatabase): Long {
        val rule = database.profileDao().insertRuleConfig(RuleConfigEntity(configHash = "fixture", createdAt = now))
        val macrocycles = database.macrocycleDao()
        val macro =
            macrocycles.insertMacrocycle(
                MacrocycleEntity(
                    horizonWeeks = 12,
                    startDate = date,
                    targetEndDate = date.plusWeeks(12),
                    createdAt = now,
                ),
            )
        val revision =
            macrocycles.insertMacrocycleRevision(
                MacrocycleRevisionEntity(
                    macrocycleId = macro,
                    revisionNo = 1,
                    reasonCode = ReasonCode.INITIAL_PLAN,
                    source = ChangeSource.ENGINE,
                    priorityMaxPct = 100,
                    priorityIzdrzljivostPct = 0,
                    priorityIzgledPct = 0,
                    horizonWeeks = 12,
                    plannedEndDate = date.plusWeeks(12),
                    plannedCyclesJson = "[]",
                    explanation = "Fixture",
                    engineVersion = "fixture",
                    ruleConfigId = rule,
                    inputsJson = "{}",
                    inputsHash = "a".repeat(64),
                    basedOnVersion = 1,
                    proposedAt = now,
                ),
            )
        val cycle =
            database.cycleDao().insertCycle(
                CycleEntity(
                    macrocycleId = macro,
                    macrocycleRevisionId = revision,
                    sequenceNo = 1,
                    goal = Goal.MAX,
                    templateId = TemplateId.ZIMSKI,
                    templateVersion = "fixture_v1",
                    status = CycleStatus.TRAINING,
                    activeMarker = 1,
                    developmentWeeks = 7,
                    plannedStartDate = date,
                    plannedEndDate = date.plusDays(6),
                    startDate = date,
                    createdAt = now,
                ),
            )
        val plan = database.planDao()
        val version =
            plan.insertPlanVersion(
                PlanVersionEntity(
                    cycleId = cycle,
                    revisionNo = 1,
                    kind = PlanVersionKind.BASELINE,
                    effectiveFrom = date,
                    reasonCode = ReasonCode.INITIAL_PLAN,
                    source = ChangeSource.ENGINE,
                    engineVersion = "fixture",
                    templateVersion = "fixture_v1",
                    ruleConfigId = rule,
                    inputsJson = "{}",
                    inputsHash = "a".repeat(64),
                    outputHash = "b".repeat(64),
                    basedOnVersion = 1,
                    proposedAt = now,
                ),
            )
        val week =
            plan.insertPlanWeek(
                PlanWeekEntity(
                    planVersionId = version,
                    cycleId = cycle,
                    weekIndex = 1,
                    weekKind = WeekKind.TRENING,
                    startDate = date,
                    endDate = date.plusDays(6),
                ),
            )
        val day =
            PlanDayEntity(
                cycleId = cycle,
                planVersionId = version,
                planWeekId = week,
                date = date,
                weekIndex = 1,
                dayType = DayType.UPPER,
                dayRole = TrainingDayRole.PERFORMANCE,
                title = "MAXXING",
                elbowPhase = ElbowPhase.L3,
                dipsPhase = DipsPhase.P1,
            )
        val originalId = plan.insertPlanDay(day)
        plan.insertPlanDay(
            day.copy(date = date.plusDays(6), title = "Odmor", dayType = DayType.ODMOR, dayRole = TrainingDayRole.REST),
        )
        val tm =
            database.testDao().insertTrainingMaxRevision(
                TrainingMaxRevisionEntity(
                    baseCode = TestCode.S,
                    value = 20,
                    reason = TmReason.INITIAL_TEST,
                    source = ChangeSource.ENGINE,
                    effectiveFrom = date,
                    engineVersion = "fixture",
                    ruleConfigId = rule,
                    proposedAt = now,
                ),
            )
        val original = insertBlocks(database, originalId, tm)
        plan.activateDaysOfVersion(version)
        plan.confirmPlanVersion(version, 1, now, ChangeSource.ENGINE)
        val sessions = database.sessionDao()
        val session =
            SessionEntity(cycleId = cycle, localDate = date, planDayId = originalId, createdAt = now, updatedAt = now)
        val sessionId = sessions.insertSession(session)
        val snapshotId =
            plan.insertPlanDay(day.copy(layer = PlanLayer.SESSION, sessionId = sessionId, sourcePlanDayId = originalId))
        val snapshot = insertBlocks(database, snapshotId, tm, original)
        sessions.insertPlanAdjustment(
            PlanAdjustmentEntity(
                sessionId = sessionId,
                planItemId = snapshot.item,
                scope = AdjustmentScope.ITEM,
                action = AdjustmentAction.REDUCE_REPS,
                reasonCode = ReasonCode.USER_REDUCE,
                source = ChangeSource.USER,
                beforeJson = """{"reps":12}""",
                afterJson = """{"reps":10}""",
                createdAt = now,
            ),
        )
        sessions.insertSetLog(
            SetLogEntity(
                planItemId = snapshot.item,
                sessionId = sessionId,
                setIndex = 0,
                targetReps = 10,
                actualReps = 7,
                loggedAt = now,
                updatedAt = now,
            ),
        )
        sessions.updateSession(
            session.copy(id = sessionId, status = SessionStatus.PARTIAL, startedAt = now, endedAt = now),
        )
        return cycle
    }

    private suspend fun insertBlocks(
        database: TreningDatabase,
        day: Long,
        tm: Long,
        original: Original? = null,
    ): Original {
        val plan = database.planDao()
        val ordinary =
            plan.insertPlanBlock(
                PlanBlockEntity(
                    planDayId = day,
                    position = 0,
                    kind = BlockKind.RAVNE,
                    sets = 2,
                    restKind = RestKind.FIKSNA,
                    restSec = 90,
                    sourceBlockId = original?.block,
                ),
            )
        val item =
            plan.insertPlanItem(
                PlanItemEntity(
                    planBlockId = ordinary,
                    position = 0,
                    exerciseCode = "sklek",
                    baseCode = TestCode.S,
                    baseValue = 20,
                    trainingMaxRevisionId = tm,
                    pctBp = if (original == null) 6000 else 5000,
                    reps = if (original == null) 12 else 10,
                    bandLabel = "plava",
                    substitutedFrom = "propadanje",
                    note = "Umesto propadanja, zadrži položaj.",
                    sourceItemId = original?.item,
                ),
            )
        if (original == null) {
            for ((index, code) in listOf("TH", "BH").withIndex()) {
                val holds =
                    plan.insertPlanBlock(
                        PlanBlockEntity(
                            planDayId = day,
                            position = index + 1,
                            kind = BlockKind.TH_BH,
                            sets = 3,
                            restKind = RestKind.FIKSNA,
                            restSec = 120,
                            metaJson = """{"holds":{"code":"$code","sec":5,"position":"gore"}}""",
                        ),
                    )
                plan.insertPlanItem(
                    PlanItemEntity(
                        planBlockId = holds,
                        position = 0,
                        exerciseCode = "zgib",
                        repsSchemeJson = "[4,3,2]",
                    ),
                )
            }
            val penalty =
                plan.insertPlanBlock(
                    PlanBlockEntity(
                        planDayId = day,
                        position = 3,
                        kind = BlockKind.PENALTY,
                        restKind = RestKind.FIKSNA,
                        restSec = 120,
                        metaJson = """{"penalty":{"position":0,"trigger":"cut"}}""",
                    ),
                )
            plan.insertPlanItem(PlanItemEntity(planBlockId = penalty, position = 0, exerciseCode = "sklek", reps = 23))
            val emom =
                plan.insertPlanBlock(
                    PlanBlockEntity(
                        planDayId = day,
                        position = 4,
                        kind = BlockKind.EMOM,
                        sets = 5,
                        restKind = RestKind.EMOM,
                        emomIntervalSec = 60,
                        metaJson = """{"circuit":true}""",
                    ),
                )
            plan.insertPlanItem(
                PlanItemEntity(planBlockId = emom, position = 0, exerciseCode = "zgib", repsSchemeJson = "[9,8,8,7,6]"),
            )
        }
        return Original(ordinary, item)
    }

    private data class Original(
        val block: Long,
        val item: Long,
    )
}
