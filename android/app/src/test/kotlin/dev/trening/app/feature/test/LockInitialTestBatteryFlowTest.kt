package dev.trening.app.feature.test

import android.database.sqlite.SQLiteConstraintException
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.SessionContainer
import dev.trening.app.domain.plan.GenerateCyclePlanUseCase
import dev.trening.app.feature.danas.DanasDestination
import dev.trening.app.feature.danas.actionDestination
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.UserRestrictionEntity
import dev.trening.data.db.mapper.toGeneratedDay
import dev.trening.data.repo.BaselineResult
import dev.trening.data.repo.LockInitialTestsResult
import dev.trening.data.tx.TransitionKeys
import dev.trening.engine.catalog.isDipsFamily
import dev.trening.engine.legacy.generateCycle
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.CycleInput
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DEFAULT_FIXED_ITEMS
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.Goal
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestInput
import dev.trening.engine.model.WeekKind
import dev.trening.engine.today.NextActionKind
import dev.trening.engine.today.resolveNextAction
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class LockInitialTestBatteryFlowTest {
    private lateinit var db: TreningDatabase
    private lateinit var session: SessionContainer
    private lateinit var repository: TestDayRepository
    private val start = TestDanFixture.monday
    private val clock = FakeAppClock(Instant.parse("2026-11-23T08:00:00Z"))
    private val tests get() = db.testDao()

    @Before
    fun setUp() {
        db = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
        session = SessionContainer(db)
        repository = TestDayRepository(session, clock)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `zakljucavanje cuva Letnji plan iz Sistem maxeva, isti odgovor pri ponavljanju i jedan prelaz`() =
        runBlocking {
            val batteryId = enterLetnjiMaxes()
            val review = session.todayReader.read(clock.today())
            val reviewAction = resolveNextAction(review.snapshot, clock.today())
            val reviewRoute = TestDan(start.plusDays(6).toString(), review = true)
            assertEquals(DanasDestination.Route(reviewRoute), actionDestination(reviewAction, review.view))
            val model = (repository.load(reviewRoute.localDate, review = true) as TestDayLoad.Ready).model
            assertEquals(batteryId, model.batteryId)
            assertTrue(model.cards.any { it.code == TestCode.AZ })
            assertTrue(model.cards.any { it.code == TestCode.Z })
            assertTrue(model.missingTests.isEmpty())

            val first = async { repository.lockInitialResults(model) }
            val second = async { repository.lockInitialResults(model) }
            val locked = first.await() as LockInitialTestsResult.Locked
            assertEquals(locked, second.await())
            val cycle = checkNotNull(db.cycleDao().activeCycle())
            assertEquals(CycleStatus.TRAINING, cycle.status)
            assertEquals(locked.planVersionId, cycle.currentPlanVersionId)
            assertEquals(1, db.planDao().planVersionsOfCycle(cycle.id).size)
            val lockKey = TransitionKeys.lockTestBattery(batteryId, model.batteryVersion)
            assertNotNull(db.auditDao().stateTransitionByKey(lockKey))
            assertEquals(1, db.auditDao().stateTransitionsFor(AuditEntity.CYCLE, cycle.id).size)
            assertEquals(
                TestBatteryStatus.LOCKED,
                tests.battery(batteryId)?.status,
            )

            assertStoredLetnjiDays(locked.planVersionId)
            assertNotNull(db.planDao().currentPlanDay(cycle.id, clock.today()))
            assertEquals(
                NextActionKind.READINESS_CHECK,
                resolveNextAction(session.todayReader.read(clock.today()).snapshot, clock.today()).kind,
            )
            val observation = checkNotNull(tests.observation(batteryId, TestCode.Z))
            val changed = runCatching { tests.updateTestObservation(observation.copy(observedReps = 46)) }
            assertTrue(changed.exceptionOrNull() is SQLiteConstraintException)
            assertEquals(observation, tests.observation(batteryId, TestCode.Z))
        }

    @Test
    fun `zabrana propadanja dozvoljava zakljucavanje sa preostalim rezultatima`() =
        runBlocking {
            val batteryId = TestDanFixture.insert(db, trainingSchedule = GOLDEN_SCHEDULE, fixedItems = false)
            db.profileDao().insertUserRestriction(
                UserRestrictionEntity(
                    kind = RestrictionKind.FORBID_FAMILY,
                    targetCode = ExerciseFamily.PROPADANJE.code,
                    activeFrom = clock.today(),
                    createdAt = clock.now(),
                ),
            )
            val banned = setOf(TestCode.P, TestCode.Ps, TestCode.BEEP_P)
            for ((code, reps) in LETNJI_MAXES.filterKeys { it !in banned }) {
                TestDanFixture.enter(db, batteryId, code, reps)
            }
            val model = (repository.load(start.plusDays(6), review = true) as TestDayLoad.Ready).model
            assertTrue(model.cards.none { it.code in banned })
            assertTrue(model.missingTests.isEmpty())

            val locked = repository.lockInitialResults(model) as LockInitialTestsResult.Locked

            val cycle = checkNotNull(db.cycleDao().activeCycle())
            assertEquals(TestBatteryStatus.LOCKED, tests.battery(batteryId)?.status)
            assertEquals(CycleStatus.TRAINING, cycle.status)
            assertEquals(locked.planVersionId, cycle.currentPlanVersionId)
            val items =
                db
                    .planDao()
                    .dayTreesOfVersion(locked.planVersionId)
                    .flatMap { day -> day.toGeneratedDay(WeekKind.TRENING).blocks.flatMap { it.items } }
            assertTrue(items.none { isDipsFamily(it.exerciseCode) })
            assertTrue(items.any { it.baseCode == TestCode.S && it.substitutedFrom?.let(::isDipsFamily) == true })
            assertNull(tests.currentTrainingMax(TestCode.P, clock.today()))
        }

    @Test
    fun `greska nakon upisa baseline-a vraca bateriju ciklus i audit`() =
        runBlocking {
            val batteryId = enterLetnjiMaxes()
            val battery = checkNotNull(tests.battery(batteryId))
            val cycle = checkNotNull(db.cycleDao().cycle(battery.cycleId))
            val generator = GenerateCyclePlanUseCase(session, clock)
            val observations = tests.observationsOf(batteryId)
            val lockKey = TransitionKeys.lockTestBattery(batteryId, battery.version)
            val attempt =
                runCatching {
                    session.lockInitialTestBatteryRepository.lock(
                        batteryId,
                        battery.version,
                        clock.now(),
                        clock.today(),
                    ) {
                        check(generator(it) is BaselineResult.Written)
                        throw EngineException("fixture_error", "Greška posle upisa plana")
                    }
                }
            assertEquals("fixture_error", (attempt.exceptionOrNull() as EngineException).code)
            assertEquals(battery, tests.battery(batteryId))
            assertEquals(cycle, db.cycleDao().cycle(cycle.id))
            assertEquals(observations, tests.observationsOf(batteryId))
            assertNull(db.auditDao().stateTransitionByKey(lockKey))
            assertTrue(db.planDao().planVersionsOfCycle(cycle.id).isEmpty())
            assertTrue(db.injuryDao().recoveryPhasesForCycle(cycle.id).isEmpty())
            assertNull(tests.currentTrainingMax(TestCode.Z, clock.today()))

            val retry =
                session.lockInitialTestBatteryRepository.lock(
                    batteryId,
                    battery.version,
                    clock.now(),
                    clock.today(),
                    generator::invoke,
                )
            assertTrue(retry is LockInitialTestsResult.Locked)
        }

    @Test
    fun `nedostajuci rezultati odbijaju zakljucavanje i ostavljaju komandu ponovljivom`() =
        runBlocking {
            val batteryId = TestDanFixture.insert(db)
            val battery = checkNotNull(tests.battery(batteryId))
            val generator = GenerateCyclePlanUseCase(session, clock)
            val result =
                session.lockInitialTestBatteryRepository.lock(
                    batteryId,
                    battery.version,
                    clock.now(),
                    clock.today(),
                    generator::invoke,
                )
            assertTrue(result is LockInitialTestsResult.MissingTests && TestCode.Z in result.codes)
            assertEquals(battery, tests.battery(batteryId))
            assertEquals(CycleStatus.TESTING, db.cycleDao().cycle(battery.cycleId)?.status)
            assertTrue(db.auditDao().stateTransitionsFor(AuditEntity.TEST_BATTERY, battery.id).isEmpty())
        }

    private suspend fun enterLetnjiMaxes(): Long {
        val battery = TestDanFixture.insert(db, trainingSchedule = GOLDEN_SCHEDULE, fixedItems = false)
        for ((code, reps) in LETNJI_MAXES) TestDanFixture.enter(db, battery, code, reps)
        return battery
    }

    private suspend fun assertStoredLetnjiDays(versionId: Long) {
        val plan = db.planDao()
        val storedDevelopment =
            plan
                .planWeeks(versionId)
                .filter { it.weekKind == WeekKind.TRENING }
                .map { it.weekIndex }
                .toSet()
        val stored =
            plan
                .dayTreesOfVersion(versionId)
                .filter { it.day.weekIndex in storedDevelopment }
                .map { it.toGeneratedDay(WeekKind.TRENING) }
        val reference =
            generateCycle(
                CycleInput(
                    goal = Goal.MAX,
                    template = TemplateId.LETNJI,
                    elbowMode = false,
                    startDate = start.toString(),
                    schedule = GOLDEN_SCHEDULE,
                    tests = LETNJI_MAXES.map { (code, reps) -> TestInput(code, reps) },
                    settings = DEFAULT_FIXED_ITEMS.copy(rehabEnabled = false, prehabEnabled = false),
                    cycleOrdinal = 1,
                ),
            ).days.filter { it.weekIndex in storedDevelopment }
        assertEquals(42, stored.size)
        assertEquals(reference.map { it.date }, stored.map { it.date })
        for ((expected, actual) in reference.zip(stored)) {
            assertEquals(expected.date, expected, actual)
        }
    }

    private companion object {
        val GOLDEN_SCHEDULE =
            TestDanFixture.schedule +
                mapOf(
                    ScheduleDay.CET to ScheduleSlot.UPPER,
                    ScheduleDay.PET to ScheduleSlot.NOGE,
                    ScheduleDay.SUB to ScheduleSlot.UPPER,
                )

        // Sistem 7.1 / engine/src/test/resources/golden/letnji.json.
        val LETNJI_MAXES =
            mapOf(
                TestCode.AZ to 11,
                TestCode.Z to 45,
                TestCode.Zs to 51,
                TestCode.N to 35,
                TestCode.A to 50,
                TestCode.P to 60,
                TestCode.Ps to 70,
                TestCode.S to 86,
                TestCode.B to 20,
            )
    }
}
