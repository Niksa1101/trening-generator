package dev.trening.data.repo

import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.PlanFixtures
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.PlanBlockEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.PlanLayer
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import kotlinx.coroutines.runBlocking
import java.time.LocalDate

/** Svet za testove Napredka: aktivan makrociklus, ciklus u treningu, baseline verzija i prva nedelja (T066). */
internal class ProgressWorld(
    private val db: TreningDatabase,
) {
    val week1Start: LocalDate = LocalDate.parse("2026-11-16")
    val base: PlanFixtures.Cycle
    val version: Long
    val week: Long
    val cycle: Long get() = base.cycle

    init {
        base =
            runBlocking {
                val rule = db.profileDao().insertRuleConfig(MacrocycleFixtures.ruleConfig())
                val macro = db.macrocycleDao().insertMacrocycle(MacrocycleFixtures.macrocycle(MacrocycleStatus.ACTIVE))
                val revision =
                    db.macrocycleDao().insertMacrocycleRevision(
                        MacrocycleFixtures.revision(macro, rule, 1, DecisionStatus.CONFIRMED),
                    )
                db.macrocycleDao().setCurrentRevision(macro, 1, revision, MacrocycleFixtures.START.plusWeeks(26))
                val cycle =
                    db.cycleDao().insertCycle(
                        MacrocycleFixtures.cycle(macro, revision, 1, CycleStatus.TRAINING),
                    )
                PlanFixtures.Cycle(rule, macro, cycle)
            }
        version =
            runBlocking {
                db.planDao().insertPlanVersion(PlanFixtures.newVersion(base, status = DecisionStatus.CONFIRMED))
            }
        week =
            runBlocking {
                db.planDao().insertPlanWeek(PlanFixtures.newWeek(version, cycle, 1).copy(startDate = week1Start))
            }
    }

    /** Dan baseline plana (sloj `plan`) sa jednim ravnim blokom po stavci: `(kod vežbe, serije, ponavljanja)`. */
    fun planDay(
        date: LocalDate,
        vararg blocks: BlockSpec,
    ): Long =
        runBlocking {
            val dayId =
                db.planDao().insertPlanDay(PlanFixtures.newDay(version, week, cycle, date).copy(weekIndex = 1))
            fill(dayId, blocks.toList())
            dayId
        }

    fun activate() = runBlocking { db.planDao().activateDaysOfVersion(version) }

    /** Sesija sa snapshot-om dana (sloj `session`) i opcionim serijama; vraća id sesije. */
    fun session(
        date: LocalDate,
        sourceDay: Long,
        status: SessionStatus,
        blocks: List<BlockSpec>,
        done: Map<Int, Int> = emptyMap(),
    ): Long =
        runBlocking {
            val sessionEntity: SessionEntity =
                PlanFixtures.newSession(base, sourceDay, date).copy(status = status)
            val sessionId = db.sessionDao().insertSession(sessionEntity)
            val snapshot =
                db.planDao().insertPlanDay(
                    PlanFixtures
                        .newDay(
                            version,
                            week,
                            cycle,
                            date,
                            layer = PlanLayer.SESSION,
                            sessionId = sessionId,
                            sourceDayId = sourceDay,
                        ).copy(weekIndex = 1),
                )
            val items = fill(snapshot, blocks)
            for ((blockIndex, count) in done) {
                val itemId = items[blockIndex]
                repeat(count) { index ->
                    db.sessionDao().insertSetLog(
                        SetLogEntity(
                            planItemId = itemId,
                            sessionId = sessionId,
                            setIndex = index,
                            targetReps = blocks[blockIndex].reps,
                            actualReps = blocks[blockIndex].reps,
                            loadG = blocks[blockIndex].loadG,
                            rir = blocks[blockIndex].rir,
                            loggedAt = MacrocycleFixtures.NOW,
                            updatedAt = MacrocycleFixtures.NOW,
                        ),
                    )
                }
            }
            sessionId
        }

    private suspend fun fill(
        dayId: Long,
        blocks: List<BlockSpec>,
    ): List<Long> =
        blocks.mapIndexed { position, spec ->
            val blockId =
                db.planDao().insertPlanBlock(
                    PlanBlockEntity(
                        planDayId = dayId,
                        position = position,
                        kind = BlockKind.RAVNE,
                        sets = spec.sets,
                        restKind = RestKind.FIKSNA,
                        restSec = spec.restSec,
                    ),
                )
            db.planDao().insertPlanItem(
                PlanItemEntity(
                    planBlockId = blockId,
                    position = 0,
                    exerciseCode = spec.exercise,
                    role = spec.role,
                    reps = spec.reps,
                    loadG = spec.loadG,
                ),
            )
        }

    /** Zaključana baterija sa jednim zapisom; zapis se upisuje pre zaključavanja (trigger `imm_*`). */
    fun lockedBattery(
        observation: (batteryId: Long) -> TestObservationEntity,
        kind: TestBatteryKind = TestBatteryKind.INITIAL,
        status: TestBatteryStatus = TestBatteryStatus.LOCKED,
        start: LocalDate = week1Start,
    ): Long =
        runBlocking {
            val tests = db.testDao()
            val battery =
                tests.insertTestBattery(
                    MacrocycleFixtures
                        .battery(cycle, kind, TestBatteryStatus.IN_PROGRESS)
                        .copy(startDate = start, endDate = start.plusDays(6)),
                )
            tests.insertTestObservation(observation(battery))
            if (status == TestBatteryStatus.LOCKED) {
                tests.updateBatteryState(battery, 1, TestBatteryStatus.LOCKED, MacrocycleFixtures.NOW)
            }
            battery
        }

    class BlockSpec(
        val exercise: String,
        val sets: Int,
        val reps: Int,
        val restSec: Int = 90,
        val role: ItemRole = ItemRole.MAIN,
        val loadG: Int? = null,
        val rir: Int? = null,
    )
}

internal fun observation(
    batteryId: Long,
    code: TestCode = TestCode.Z,
    reps: Int? = 10,
    level: Int? = null,
    rir: Int? = null,
    method: TestProtocol = TestProtocol.MAX,
    conditions: String = "cond-1",
    comparability: TestComparability = TestComparability.UNKNOWN,
    status: TestResultStatus = TestResultStatus.OBSERVED,
    protocolCode: String = "max",
): TestObservationEntity =
    MacrocycleFixtures.observation(batteryId, code, reps, rir).copy(
        protocolCode = protocolCode,
        method = method,
        observedLevel = level,
        conditionsHash = conditions,
        comparability = comparability,
        resultStatus = status,
        estimatedMax = if (reps != null && rir != null) reps + rir else null,
    )
