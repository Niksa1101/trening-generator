package dev.trening.data.repo

import dev.trening.data.db.InjuryTestFixtures
import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.ParityPlans
import dev.trening.data.db.PlanFixtures
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.PlanBlockEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.ReadinessLogEntity
import dev.trening.data.db.entity.RuleConfigEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.db.mapper.DayPlacement
import dev.trening.data.db.mapper.toGeneratedDay
import dev.trening.data.revision.RevisionCause
import dev.trening.data.revision.RevisionDraft
import dev.trening.data.revision.RevisionInputs
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.PlanLayer
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.WeekKind
import kotlinx.coroutines.runBlocking
import java.time.Instant
import java.time.LocalDate

/**
 * Svet za testove revizije plana (T059): aktivan ciklus sa potvrđenim baseline-om iz parity plana
 * (`cycle-letnji-normal-default-small`: 63 dana, 2026-11-23 .. 2027-01-24, svaki dan ima red, i odmor).
 * `cycle.version` je 2 posle upisa baseline-a (`setCurrentPlanVersion`).
 */
internal class RevisionWorld(
    val db: TreningDatabase,
    configuration: RuleConfigEntity = MacrocycleFixtures.ruleConfig(),
) {
    val baseline: GeneratedPlan = ParityPlans.load("cycle-letnji-normal-default-small")
    val now: Instant = Instant.parse("2026-12-01T08:00:00Z")
    val today: LocalDate = LocalDate.parse("2026-12-01")
    val ruleConfig: Long
    val macrocycle: Long
    val cycle: Long
    val baselineId: Long
    val repo = PlanRevisionRepository(db)

    private val plans get() = db.planDao()
    private val sessions get() = db.sessionDao()

    init {
        val ids =
            runBlocking {
                val rule = db.profileDao().insertRuleConfig(configuration)
                val end = LocalDate.parse(baseline.endDate)
                val macro =
                    db.macrocycleDao().insertMacrocycle(
                        MacrocycleFixtures.macrocycle(MacrocycleStatus.ACTIVE).copy(plannedEndDate = end),
                    )
                val revision = db.macrocycleDao().insertMacrocycleRevision(MacrocycleFixtures.revision(macro, rule))
                val cycleId =
                    db.cycleDao().insertCycle(
                        MacrocycleFixtures
                            .cycle(
                                macro,
                                revision,
                                status = CycleStatus.TRAINING,
                            ).copy(plannedEndDate = end),
                    )
                val base = PlanFixtures.Cycle(rule, macro, cycleId)
                val version =
                    plans.insertPlanVersion(
                        PlanFixtures.newVersion(
                            base,
                            status = DecisionStatus.CONFIRMED,
                            effectiveFrom = LocalDate.parse("2026-11-23"),
                        ),
                    )
                plans.insertGeneratedPlan(baseline, version, cycleId)
                plans.activateDaysOfVersion(version)
                check(db.cycleDao().setCurrentPlanVersion(cycleId, 1, version) == 1)
                listOf(rule, macro, cycleId, version)
            }
        ruleConfig = ids[0]
        macrocycle = ids[1]
        cycle = ids[2]
        baselineId = ids[3]
    }

    /** Isti plan sa po jednom serijom manje u svakom bloku koji ima više od jedne (menja dane i seriju). */
    fun revised(
        plan: GeneratedPlan = baseline,
        endDate: String = plan.endDate,
    ): GeneratedPlan =
        plan.copy(
            endDate = endDate,
            days =
                plan.days.map { day ->
                    day.copy(
                        blocks =
                            day.blocks.map { block ->
                                block.copy(sets = block.sets?.let { maxOf(1, it - 1) })
                            },
                    )
                },
        )

    fun draft(
        plan: GeneratedPlan = revised(),
        source: ChangeSource = ChangeSource.ENGINE,
        basedOn: Int = 2,
        inputsHash: String = "a".repeat(64),
        causes: List<RevisionCause> = emptyList(),
        trainingMaxes: Map<TestCode, Long> = emptyMap(),
        modifications: List<dev.trening.engine.model.Modification> = emptyList(),
    ) = RevisionDraft(
        cycleId = cycle,
        plan = plan,
        basedOnVersion = basedOn,
        reason = ReasonCode.USER_REDUCE,
        source = source,
        inputs = RevisionInputs("""{"x":1}""", inputsHash, "letnji_v1", ruleConfig),
        explanation = "Probni predlog",
        reasonArgs = mapOf("sets" to "1"),
        trainingMaxes = trainingMaxes,
        modifications = modifications,
        causes = causes,
    )

    /** Dan baseline-a za datum (važeći u trenutku poziva). */
    suspend fun currentDay(date: String) = checkNotNull(plans.currentPlanDay(cycle, LocalDate.parse(date)))

    /** Sesija za [date] sa snapshot-om važećeg dana i (za `ready`) check-inom; vraća id sesije. */
    fun session(
        date: String,
        status: SessionStatus,
        checkIn: Boolean = false,
        setLog: Boolean = false,
    ): Long =
        runBlocking {
            val local = LocalDate.parse(date)
            val tree = checkNotNull(plans.currentPlanDayTree(cycle, local))
            val readiness =
                if (checkIn) {
                    sessions.insertReadinessLog(
                        ReadinessLogEntity(
                            localDate = local,
                            status = ReadinessStatus.GREEN,
                            inputCompletenessPct = 100,
                            engineVersion = "test",
                            ruleConfigId = ruleConfig,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                } else {
                    null
                }
            val id =
                sessions.insertSession(
                    SessionEntity(
                        cycleId = cycle,
                        localDate = local,
                        planDayId = tree.day.id,
                        status = status,
                        readinessLogId = readiness,
                        readinessStatus = ReadinessStatus.GREEN.takeIf { checkIn },
                        engineVersion = "test",
                        ruleConfigId = ruleConfig,
                        skipReason =
                            dev.trening.engine.model.SkipReason.TIME
                                .takeIf { status == SessionStatus.SKIPPED },
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
            if (status != SessionStatus.SKIPPED && (status != SessionStatus.PLANNED || setLog)) {
                plans.insertDayTree(
                    tree.toGeneratedDay(WeekKind.TRENING),
                    DayPlacement(
                        cycle,
                        tree.day.planVersionId,
                        tree.day.planWeekId,
                        PlanLayer.SESSION,
                        id,
                        tree.day.id,
                    ),
                    source = tree,
                )
            }
            if (setLog) {
                val item = sessions.snapshotItems(id).first()
                sessions.insertSetLog(
                    SetLogEntity(
                        planItemId = item.id,
                        sessionId = id,
                        setIndex = 0,
                        done = false,
                        skipReason = dev.trening.engine.model.SkipReason.TIME,
                        loggedAt = now,
                        updatedAt = now,
                    ),
                )
            }
            id
        }

    /** Otvoren predlog L faze (uzrok revizije) i njegovo stanje epizode; vraća id predloga. */
    fun phaseDecision(): Long =
        runBlocking {
            val injury = db.injuryDao()
            val state = injury.insertInjuryState(InjuryTestFixtures.injuryState())
            injury.insertPhaseDecision(InjuryTestFixtures.phaseDecision(state, ruleConfig))
        }

    /** Dodaje serije sklekova na 100% u tekući snapshot i čekira prvu. */
    suspend fun pushupsAtFullDose(
        session: Long,
        baseValue: Int? = 20,
    ): Long {
        val snapshot = checkNotNull(sessions.snapshotOfSession(session))
        val block =
            plans.insertPlanBlock(
                PlanBlockEntity(
                    planDayId = snapshot.day.id,
                    position = (snapshot.blocks.maxOfOrNull { it.block.position } ?: -1) + 1,
                    kind = BlockKind.RAVNE,
                    sets = 4,
                    restKind = RestKind.FIKSNA,
                    restSec = 90,
                ),
            )
        val item =
            plans.insertPlanItem(
                PlanItemEntity(
                    planBlockId = block,
                    position = 0,
                    exerciseCode = ExerciseCode.SKLEK.code,
                    baseCode = TestCode.S,
                    baseValue = baseValue,
                    reps = 20,
                    pctBp = 10_000,
                ),
            )
        sessions.insertSetLog(
            SetLogEntity(
                planItemId = item,
                sessionId = session,
                setIndex = 0,
                targetReps = 20,
                loggedAt = now,
                updatedAt = now,
            ),
        )
        return item
    }

    fun trainingMax(): Long =
        runBlocking { db.testDao().insertTrainingMaxRevision(MacrocycleFixtures.trainingMax(ruleConfig)) }

    fun recoveryPhase(): Long =
        runBlocking {
            db.injuryDao().insertRecoveryPhase(
                InjuryTestFixtures
                    .recoveryPhase(
                        cycle,
                        ruleConfig,
                        "2026-12-14",
                        "2026-12-20",
                        status = dev.trening.engine.model.RecoveryStatus.PROPOSED,
                    ).copy(basedOnVersion = 2),
            )
        }
}
