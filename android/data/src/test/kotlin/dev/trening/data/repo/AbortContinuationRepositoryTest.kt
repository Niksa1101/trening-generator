package dev.trening.data.repo

import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.TrainingProfileEntity
import dev.trening.data.db.mapper.decodePlannedCycles
import dev.trening.data.db.mapper.toCycleEntity
import dev.trening.data.db.mapper.toPlannedCyclesJson
import dev.trening.data.tx.StateReconciler
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.periodization.PlannedCycle
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.templates.TEST_DEFS
import dev.trening.engine.templates.TemplateMetas
import dev.trening.engine.today.NextActionKind
import dev.trening.engine.today.resolveNextAction
import dev.trening.engine.trainingmax.RequiredTest
import dev.trening.engine.trainingmax.TestResolutionInput
import dev.trening.engine.trainingmax.resolveTests
import dev.trening.engine.trainingmax.testConditionsKey
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class AbortContinuationRepositoryTest {
    private lateinit var db: TreningDatabase
    private lateinit var repository: AbortContinuationRepository
    private val start = MacrocycleFixtures.START
    private val today = start.plusWeeks(10)
    private val now = today.atStartOfDay().toInstant(ZoneOffset.UTC)

    @Before
    fun open() {
        db = TestDatabases.inMemory()
        repository = AbortContinuationRepository(db)
    }

    @After
    fun close() = db.close()

    @Test
    fun `prekinut srednji ciklus pomera okvirni plan i zapocinje jednu test nedelju`() =
        runBlocking {
            val world = world(4)
            val ended = TodayReader(db).read(today)
            assertEquals(world.aborted, ended.view.evaluationCycleId)
            assertEquals(NextActionKind.RETEST_OR_EVALUATION, resolveNextAction(ended.snapshot, today).kind)
            val shown = evaluation(world)
            val oldNext = checkNotNull(shown.plannedNext)
            val startAt = today.plusDays(4)
            val preview = checkNotNull(repository.preview(shown, startAt, today, ZoneOffset.UTC))
            assertNull(preview.reusedBatteryId)

            val first = async { startNext(shown, preview) }
            val second = async { startNext(shown, preview) }
            assertTrue(first.await())
            assertTrue(second.await())

            assertEquals(2, db.macrocycleDao().revisionsOf(world.macro).size)
            val active = checkNotNull(db.cycleDao().activeCycle())
            assertEquals(oldNext.id, active.id)
            assertEquals(CycleStatus.TESTING, active.status)
            assertEquals(world.aborted, active.previousCycleId)
            assertEquals(startAt, active.startDate)
            val battery = db.testDao().batteriesOfCycle(active.id).single()
            assertEquals(battery.id, active.initialBatteryId)
            assertEquals(TestBatteryKind.INITIAL, battery.kind)
            assertEquals(TestBatteryStatus.PLANNED, battery.status)
            assertEquals(startAt, battery.startDate)
            assertEquals(startAt.plusDays(6), battery.endDate)
            assertTrue(db.testDao().observationsOf(battery.id).isEmpty())
            val nextAction = resolveNextAction(TodayReader(db).read(startAt).snapshot, startAt)
            assertEquals(NextActionKind.TEST, nextAction.kind)

            val revision = checkNotNull(db.macrocycleDao().currentRevision(world.macro))
            val revised = decodePlannedCycles(revision.plannedCyclesJson)
            assertEquals(startAt, revised[2].startDate)
            assertFalse(revised[2].provisional)
            assertEquals(startAt.plusWeeks(8), revised.last().startDate)
        }

    @Test
    fun `test nedelja ne moze da prekrije vec zakazanu bateriju prekinutog ciklusa`() =
        runBlocking {
            val world = world(3)
            val occupied =
                MacrocycleFixtures.battery(world.aborted).copy(startDate = today, endDate = today.plusDays(6))
            db.testDao().insertTestBattery(occupied)
            val shown = evaluation(world)
            val preview = checkNotNull(repository.preview(shown, today.plusDays(1), today, ZoneOffset.UTC))
            assertEquals(today.plusWeeks(1), preview.earliestStart)
            assertFalse(startNext(shown, preview))
            assertEquals(1, db.macrocycleDao().revisionsOf(world.macro).size)
            assertNull(db.cycleDao().activeCycle())
        }

    @Test
    fun `zavrsetak posle srednjeg prekida odbacuje okvirni rep i otvara novi wizard`() =
        runBlocking {
            val world = world(4)
            val shown = evaluation(world)
            assertTrue(repository.finishMacrocycle(shown, now, today))
            assertTrue(repository.finishMacrocycle(shown, now, today))

            assertEquals(MacrocycleStatus.COMPLETED, db.macrocycleDao().macrocycle(world.macro)?.status)
            assertNull(db.macrocycleDao().activeMacrocycle())
            val byOrdinal = db.cycleDao().cyclesOf(world.macro).associateBy { it.sequenceNo }
            assertEquals(CycleStatus.COMPLETED, byOrdinal[1]?.status)
            assertEquals(CycleStatus.ABORTED, byOrdinal[2]?.status)
            assertEquals(CycleStatus.DISCARDED, byOrdinal[3]?.status)
            assertEquals(CycleStatus.DISCARDED, byOrdinal[4]?.status)
            assertEquals(2, db.macrocycleDao().revisionsOf(world.macro).size)
            val wizard = resolveNextAction(TodayReader(db).read(today).snapshot, today)
            assertEquals(NextActionKind.CONTINUE_SETUP, wizard.kind)
        }

    @Test
    fun `reconciler salje poslednji prekinuti ciklus u review pa korisnik zavrsava makrociklus`() =
        runBlocking {
            val world = world(2)
            assertEquals(1, StateReconciler(db).reconcile(today, now))
            val shown = evaluation(world)
            assertEquals(MacrocycleStatus.REVIEW, shown.macrocycle.status)
            assertNull(shown.plannedNext)
            assertNull(repository.preview(shown, null, today, ZoneOffset.UTC))
            assertTrue(repository.finishMacrocycle(shown, now, today))
            assertEquals(MacrocycleStatus.COMPLETED, db.macrocycleDao().macrocycle(world.macro)?.status)
            assertEquals(1, db.macrocycleDao().revisionsOf(world.macro).size)
        }

    @Test
    fun `baterija se prenosi samo uz skorije i protokolarno istovetne rezultate`() =
        runBlocking {
            val world = world(3)
            val cycle = checkNotNull(db.cycleDao().cycle(world.aborted))
            val test = RequiredTest(TestCode.Z, TestProtocol.MAX)
            val batteryId = lockRetest(cycle, listOf(test))
            val finished = checkNotNull(db.cycleDao().cycle(cycle.id))

            val nextStart = today.plusDays(1)
            assertEquals(batteryId, reusableBattery(db, finished, listOf(test), nextStart, ZoneOffset.UTC)?.id)
            val differentProtocol = test.copy(protocol = TestProtocol.SUBMAKS_RIR)
            assertNull(reusableBattery(db, finished, listOf(differentProtocol), nextStart, ZoneOffset.UTC))
            val missingTest = test.copy(testCode = TestCode.S)
            assertNull(reusableBattery(db, finished, listOf(test, missingTest), nextStart, ZoneOffset.UTC))
            assertNull(reusableBattery(db, finished, listOf(test), today.plusDays(15), ZoneOffset.UTC))
            assertNull(reusableBattery(db, finished, listOf(test), today, ZoneOffset.UTC))
        }

    @Test
    fun `skora zakljucana baterija vodi direktno na plan od izabranog datuma`() =
        runBlocking {
            val world = world(3)
            val cycle = checkNotNull(db.cycleDao().cycle(world.aborted))
            val input = TestResolutionInput(Goal.MAX, elbowMode = false)
            val required = resolveTests(input, RuleConfigs.current, today).tests.filter { it.status == null }
            val retest = lockRetest(cycle, required)
            val shown = evaluation(world)
            val chosenStart = today.plusDays(2)
            val preview = checkNotNull(repository.preview(shown, chosenStart, today, ZoneOffset.UTC))
            assertEquals(retest, preview.reusedBatteryId)

            val plans = CyclePlanRepository(db)
            val applied =
                repository.startNext(shown, preview, now, today, ZoneOffset.UTC) { nextId ->
                    val source = checkNotNull(plans.load(nextId, ZoneOffset.UTC, today))
                    val prepared = prepareBaseline(source) as BaselinePreparation.Ready
                    plans.write(prepared.draft, now, today)
                }

            assertTrue(applied)
            val next = checkNotNull(db.cycleDao().activeCycle())
            assertEquals(CycleStatus.TRAINING, next.status)
            assertEquals(retest, next.initialBatteryId)
            assertTrue(db.testDao().batteriesOfCycle(next.id).isEmpty())
            val dates = db.planDao().dayTreesOfVersion(checkNotNull(next.currentPlanVersionId)).map { it.day.date }
            assertEquals(chosenStart, dates.minOrNull())
            assertEquals(dates.size, dates.toSet().size)
        }

    private suspend fun lockRetest(
        cycle: CycleEntity,
        tests: List<RequiredTest>,
    ): Long {
        val dao = db.testDao()
        val id =
            dao.insertTestBattery(
                MacrocycleFixtures.battery(cycle.id, TestBatteryKind.RETEST).copy(
                    startDate = today.minusDays(6),
                    endDate = today,
                ),
            )
        for (test in tests) {
            val def = TEST_DEFS.getValue(test.testCode)
            dao.insertTestObservation(
                MacrocycleFixtures.observation(id, test.testCode, rir = null).copy(
                    method = test.protocol,
                    protocolCode = test.protocol.code,
                    exerciseCode = def.exercise.code,
                    conditionsHash = testConditionsKey(test.testCode, test.protocol, def.exercise, def.paused),
                    observedAt = now,
                ),
            )
        }
        assertEquals(1, dao.updateBatteryState(id, 1, TestBatteryStatus.LOCKED, now))
        assertEquals(1, db.cycleDao().setRetestBattery(cycle.id, cycle.version, id))
        return id
    }

    private suspend fun startNext(
        shown: CycleEvaluation,
        preview: AbortContinuationPreview,
    ): Boolean = repository.startNext(shown, preview, now, today, ZoneOffset.UTC) { error("Početna baterija je nova") }

    private suspend fun evaluation(world: World): CycleEvaluation =
        checkNotNull(CycleEvaluationReader(db).read(world.aborted, today))

    private suspend fun world(cycleCount: Int): World {
        val profiles = db.profileDao()
        profiles.insertTrainingProfile(TrainingProfileEntity(createdAt = now, updatedAt = now))
        val rule = profiles.insertRuleConfig(MacrocycleFixtures.ruleConfig())
        val macro = db.macrocycleDao().insertMacrocycle(MacrocycleFixtures.macrocycle(MacrocycleStatus.ACTIVE))
        val shapes = (1..cycleCount).map(::shape)
        val revision =
            db.macrocycleDao().insertMacrocycleRevision(
                MacrocycleFixtures
                    .revision(macro, rule, status = DecisionStatus.CONFIRMED)
                    .copy(plannedCyclesJson = shapes.toPlannedCyclesJson()),
            )
        assertEquals(1, db.macrocycleDao().setCurrentRevision(macro, 1, revision, shapes.last().endDate))
        var previous: Long? = null
        var aborted = 0L
        for (shape in shapes) {
            val row = shape.toCycleEntity(macro, revision, now, previous, status(shape.ordinal))
            val inserted = db.cycleDao().insertCycle(row.withActualDates(shape.ordinal))
            if (shape.ordinal == 2) aborted = inserted
            previous = inserted
        }
        return World(macro, aborted)
    }

    private fun shape(ordinal: Int): PlannedCycle {
        val from = start.plusWeeks(8L * (ordinal - 1))
        val meta = TemplateMetas.forGoal(Goal.MAX)
        return PlannedCycle(
            ordinal,
            Goal.MAX,
            meta.templateVersion,
            from,
            from.plusWeeks(9).minusDays(1),
            6,
            1,
            0,
            ordinal > 2,
        )
    }

    private fun status(ordinal: Int): CycleStatus =
        when (ordinal) {
            1 -> CycleStatus.COMPLETED
            2 -> CycleStatus.ABORTED
            else -> CycleStatus.PROPOSED
        }

    private fun CycleEntity.withActualDates(ordinal: Int): CycleEntity =
        when (ordinal) {
            1 -> copy(startDate = plannedStartDate, endDate = plannedEndDate, completedAt = now)
            2 -> copy(startDate = plannedStartDate, endDate = today)
            else -> this
        }

    private data class World(
        val macro: Long,
        val aborted: Long,
    )
}
