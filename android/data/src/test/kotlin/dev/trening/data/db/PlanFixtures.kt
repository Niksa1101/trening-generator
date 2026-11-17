package dev.trening.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import dev.trening.data.db.entity.PlanBlockEntity
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.PlanVersionEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.entity.RuleConfigEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.PlanLayer
import dev.trening.engine.model.PlanVersionKind
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind
import kotlinx.coroutines.runBlocking
import java.time.LocalDate

/** Gradivni blokovi za testove oblasti T032: lanac `rule_config -> ciklus -> verzija -> nedelja -> dan -> blok -> stavka`. */
object PlanFixtures {
    val NOW = TestDatabases.FIXED_INSTANT
    val DAY1: LocalDate = LocalDate.parse("2026-11-16")
    val DAY2: LocalDate = LocalDate.parse("2026-11-17")

    data class Cycle(
        val ruleConfig: Long,
        val macrocycle: Long,
        val cycle: Long,
    )

    /** `rule_config` + makrociklus + revizija + ciklus (roditelji svega u planu). */
    fun insertCycle(db: TreningDatabase): Cycle =
        runBlocking {
            val ruleConfig = db.profileDao().insertRuleConfig(RuleConfigEntity(configHash = "hash-1", createdAt = NOW))
            val macrocycle = db.macrocycleDao().insertMacrocycle(MacrocycleFixtures.macrocycle())
            val revision =
                db.macrocycleDao().insertMacrocycleRevision(MacrocycleFixtures.revision(macrocycle, ruleConfig))
            val cycle = db.cycleDao().insertCycle(MacrocycleFixtures.cycle(macrocycle, revision))
            Cycle(ruleConfig, macrocycle, cycle)
        }

    fun newVersion(
        base: Cycle,
        revisionNo: Int = 1,
        status: DecisionStatus = DecisionStatus.PROPOSED,
        effectiveFrom: LocalDate = DAY1,
    ): PlanVersionEntity =
        PlanVersionEntity(
            cycleId = base.cycle,
            revisionNo = revisionNo,
            kind = if (revisionNo == 1) PlanVersionKind.BASELINE else PlanVersionKind.REVISION,
            status = status,
            effectiveFrom = effectiveFrom,
            reasonCode = if (revisionNo == 1) ReasonCode.INITIAL_PLAN else ReasonCode.USER_REDUCE,
            source = ChangeSource.ENGINE,
            engineVersion = "1.1.0",
            templateVersion = "beast_v1",
            ruleConfigId = base.ruleConfig,
            inputsJson = """{"startDate":"2026-11-16"}""",
            inputsHash = "a".repeat(64),
            outputHash = "b".repeat(64),
            basedOnVersion = 1,
            proposedAt = NOW,
        )

    fun newWeek(
        versionId: Long,
        cycleId: Long,
        weekIndex: Int = 0,
    ): PlanWeekEntity =
        PlanWeekEntity(
            planVersionId = versionId,
            cycleId = cycleId,
            weekIndex = weekIndex,
            weekKind = WeekKind.TRENING,
            startDate = DAY1,
            endDate = DAY1.plusDays(6),
        )

    fun newDay(
        versionId: Long,
        weekId: Long,
        cycleId: Long,
        date: LocalDate = DAY1,
        layer: PlanLayer = PlanLayer.PLAN,
        sessionId: Long? = null,
        marker: Int? = null,
        sourceDayId: Long? = null,
    ): PlanDayEntity =
        PlanDayEntity(
            cycleId = cycleId,
            planVersionId = versionId,
            planWeekId = weekId,
            layer = layer,
            sessionId = sessionId,
            sourcePlanDayId = sourceDayId,
            date = date,
            weekIndex = 0,
            dayType = DayType.UPPER,
            dayRole = TrainingDayRole.STRENGTH_CONTROL,
            title = "Teški dan",
            currentMarker = marker,
        )

    fun newBlock(
        dayId: Long,
        position: Int = 0,
    ): PlanBlockEntity =
        PlanBlockEntity(
            planDayId = dayId,
            position = position,
            kind = BlockKind.RAVNE,
            sets = 3,
            restKind = RestKind.FIKSNA,
            restSec = 90,
        )

    fun newItem(
        blockId: Long,
        position: Int = 0,
    ): PlanItemEntity = PlanItemEntity(planBlockId = blockId, position = position, exerciseCode = "zgib", reps = 5)

    fun newSession(
        base: Cycle,
        planDayId: Long,
        date: LocalDate = DAY1,
    ): SessionEntity =
        SessionEntity(cycleId = base.cycle, localDate = date, planDayId = planDayId, createdAt = NOW, updatedAt = NOW)

    /** Svi id-jevi jednog potpunog sveta: plan sloj za dva dana (verzija 1, `proposed`) i snapshot prvog dana. */
    data class World(
        val base: Cycle,
        val version: Long,
        val week: Long,
        val day: Long,
        val block: Long,
        val item: Long,
        val day2: Long,
        val session: Long,
        val snapshotDay: Long,
        val snapshotBlock: Long,
        val snapshotItem: Long,
    )

    /**
     * Verzija 1 (baseline, `proposed`, dani bez `current_marker`) sa dva dana (DAY1, DAY2), sesija za DAY1 u
     * `planned` i njen snapshot (kopija dana 1 sa jednim blokom i jednom stavkom).
     */
    fun insertWorld(db: TreningDatabase): World =
        runBlocking {
            val base = insertCycle(db)
            val plan = db.planDao()
            val version = plan.insertPlanVersion(newVersion(base))
            val week = plan.insertPlanWeek(newWeek(version, base.cycle))
            val day = plan.insertPlanDay(newDay(version, week, base.cycle))
            val block = plan.insertPlanBlock(newBlock(day))
            val item = plan.insertPlanItem(newItem(block))
            val day2 = plan.insertPlanDay(newDay(version, week, base.cycle, date = DAY2))
            val session = db.sessionDao().insertSession(newSession(base, day))
            val snapshotDay =
                plan.insertPlanDay(
                    newDay(
                        version,
                        week,
                        base.cycle,
                        layer = PlanLayer.SESSION,
                        sessionId = session,
                        sourceDayId = day,
                    ),
                )
            val snapshotBlock = plan.insertPlanBlock(newBlock(snapshotDay))
            val snapshotItem = plan.insertPlanItem(newItem(snapshotBlock))
            World(base, version, week, day, block, item, day2, session, snapshotDay, snapshotBlock, snapshotItem)
        }

    /** Menja status sesije (komanda životnog ciklusa je T034; test samo postavlja stanje). */
    fun setSessionStatus(
        sql: SupportSQLiteDatabase,
        sessionId: Long,
        status: String,
    ) {
        sql.execSQL(
            "UPDATE session SET status = ?, skip_reason = CASE WHEN ? = 'skipped' THEN 'time' ELSE skip_reason END " +
                "WHERE id = ?",
            arrayOf<Any>(status, status, sessionId),
        )
    }
}
