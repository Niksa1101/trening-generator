package dev.trening.data.repo

import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.PlanFixtures
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.data.db.entity.PhaseDecisionEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.mapper.toGeneratedDay
import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.InjuryActivationSource
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.PhaseTrigger
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.WeekKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Provera stanja na planu sa fazama lakta: fazni faktori se ne primenjuju ponovo (PRD F16.2, D232). */
@RunWith(RobolectricTestRunner::class)
class CheckInPhaseTest {
    private lateinit var db: TreningDatabase
    private lateinit var repo: CheckInRepository
    private var cycle = 0L

    private val date: LocalDate = PlanFixtures.DAY1
    private val now = MacrocycleFixtures.NOW

    private val green =
        CheckInAnswers(
            sleepMin = 480,
            sleepQuality = 5,
            energy = 5,
            fatigue = 1,
            stress = 1,
            pain = listOf(PainLocation.SPOLJA, PainLocation.UNUTRA).map { PainAnswer(BodyRegion.ELBOW, it, 0) },
        )

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        repo = CheckInRepository(db)
    }

    @After
    fun tearDown() = db.close()

    /** Jedan blok dana: vežba, serije, ponavljanja i pauza; [pctBp] je udeo od maksimuma 20. */
    private data class Work(
        val exercise: ExerciseCode,
        val sets: Int,
        val reps: Int,
        val restSec: Int,
        val pctBp: Int? = null,
    )

    /**
     * Aktivna povreda lakta i plan sa po jednom nedeljom za svaki [weeks]; poslednja počinje na [date] i njen dan
     * nosi [work]. Faze su potvrđene od početka prve nedelje.
     */
    private fun insertPlan(
        elbow: ElbowPhase,
        weeks: List<WeekKind>,
        vararg work: Work,
    ) = runBlocking {
        val rule = db.profileDao().insertRuleConfig(MacrocycleFixtures.ruleConfig())
        val macro = db.macrocycleDao().insertMacrocycle(MacrocycleFixtures.macrocycle(MacrocycleStatus.ACTIVE))
        val revision =
            db.macrocycleDao().insertMacrocycleRevision(
                MacrocycleFixtures.revision(macro, rule, 1, DecisionStatus.CONFIRMED),
            )
        cycle = db.cycleDao().insertCycle(MacrocycleFixtures.cycle(macro, revision, 1, CycleStatus.TRAINING))
        val plans = db.planDao()
        val base = PlanFixtures.Cycle(rule, macro, cycle)
        val version = plans.insertPlanVersion(PlanFixtures.newVersion(base, status = DecisionStatus.CONFIRMED))
        val start = date.minusWeeks(weeks.lastIndex.toLong())
        weeks.forEachIndexed { index, kind ->
            val monday = start.plusWeeks(index.toLong())
            val week =
                plans.insertPlanWeek(
                    PlanFixtures
                        .newWeek(version, cycle, index)
                        .copy(weekKind = kind, startDate = monday, endDate = monday.plusDays(6)),
                )
            val day =
                plans.insertPlanDay(
                    PlanFixtures
                        .newDay(version, week, cycle, monday)
                        .copy(weekIndex = index, elbowPhase = elbow, dipsPhase = DipsPhase.P0),
                )
            if (monday == date) work.forEachIndexed { position, it -> insertWork(day, position, it) }
        }
        plans.activateDaysOfVersion(version)
        insertElbowInjury(elbow, start, rule)
    }

    private suspend fun insertWork(
        day: Long,
        position: Int,
        work: Work,
    ) {
        val block =
            db.planDao().insertPlanBlock(
                PlanFixtures.newBlock(day, position).copy(sets = work.sets, restSec = work.restSec),
            )
        db.planDao().insertPlanItem(
            PlanItemEntity(
                planBlockId = block,
                position = 0,
                exerciseCode = work.exercise.code,
                reps = work.reps,
                baseCode = TestCode.Z.takeIf { work.pctBp != null },
                baseValue = 20.takeIf { work.pctBp != null },
                pctBp = work.pctBp,
            ),
        )
    }

    private suspend fun insertElbowInjury(
        elbow: ElbowPhase,
        since: LocalDate,
        rule: Long,
    ) {
        val injury = db.injuryDao()
        val id =
            injury.insertInjuryState(
                InjuryStateEntity(
                    activationSource = InjuryActivationSource.REPORT_PROBLEM,
                    activatedOn = since,
                    activatedAt = now,
                    currentLPhase = elbow,
                    currentPPhase = DipsPhase.P0,
                    lPhaseSince = since,
                    pPhaseSince = since,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        for ((kind, phase) in listOf(PhaseKind.L to elbow.code, PhaseKind.P to DipsPhase.P0.code)) {
            injury.insertPhaseDecision(
                PhaseDecisionEntity(
                    injuryStateId = id,
                    phaseKind = kind,
                    toPhase = phase,
                    decision = PhaseDecisionKind.POCETNA,
                    trigger = PhaseTrigger.ACTIVATION,
                    status = DecisionStatus.CONFIRMED,
                    effectiveFrom = since,
                    engineVersion = ENGINE_VERSION,
                    ruleConfigId = rule,
                    basedOnVersion = 1,
                    proposedAt = now,
                    decidedAt = now,
                    decidedBy = ChangeSource.SAFETY,
                ),
            )
        }
    }

    private fun submit(): CheckInResult =
        runBlocking { (repo.submit(date, green, "provera", now) as CheckInOutcome.Saved).result }

    private fun planned(): List<GeneratedBlock> =
        runBlocking {
            checkNotNull(db.planDao().currentPlanDayTree(cycle, date)).toGeneratedDay(WeekKind.TRENING).blocks
        }

    private fun snapshot(): List<GeneratedBlock> =
        runBlocking {
            val session = checkNotNull(db.sessionDao().sessionOn(date))
            checkNotNull(db.sessionDao().snapshotOfSession(session.id)).toGeneratedDay(WeekKind.TRENING).blocks
        }

    private fun assertUnchanged(result: CheckInResult) {
        assertEquals(ReadinessStatus.GREEN, result.status)
        assertEquals(SessionStatus.READY, result.sessionStatus)
        assertTrue(result.changes.toString(), result.changes.isEmpty())
        assertEquals(planned(), snapshot())
    }

    @Test
    fun greenCheckInOnL0PlanKeepsSnapshot() {
        insertPlan(
            ElbowPhase.L0,
            listOf(WeekKind.TRENING),
            Work(ExerciseCode.ZGIB, sets = 4, reps = 3, restSec = 180),
            Work(ExerciseCode.CUCANJ, sets = 4, reps = 8, restSec = 60),
        )
        assertUnchanged(submit())
    }

    /** Deload u sredini se ne broji: treća nedelja kalendara je druga nedelja faze L2, sa plafonom 70%. */
    private fun insertSecondPhaseWeek() =
        insertPlan(
            ElbowPhase.L2,
            listOf(WeekKind.TRENING, WeekKind.DELOAD, WeekKind.TRENING),
            Work(ExerciseCode.ZGIB, sets = 5, reps = 14, restSec = 90, pctBp = 7_000),
        )

    @Test
    fun checkInUsesWeekInPhaseFromHistoryAndCalendar() {
        insertSecondPhaseWeek()
        val result = submit()
        assertUnchanged(result)
        assertTrue(result.canReduceFurther)
    }

    @Test
    fun userReductionKeepsPercentOfTheSecondPhaseWeek() {
        insertSecondPhaseWeek()
        submit()
        val outcome = runBlocking { repo.reduceFurther(date, "manje", now) }
        val result = (outcome as CheckInOutcome.Saved).result
        assertEquals(listOf(ReasonCode.USER_REDUCE), result.changes.map { it.reason })
        val block = snapshot().single()
        assertTrue(checkNotNull(block.sets) < 5)
        assertEquals(planned().single().items, block.items)
    }
}
