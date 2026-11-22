package dev.trening.data.repo

import android.database.sqlite.SQLiteConstraintException
import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class TestObservationRepositoryTest {
    private lateinit var db: TreningDatabase
    private lateinit var repo: TestObservationRepository
    private var cycleId = 0L
    private val tests get() = db.testDao()
    private val date = MacrocycleFixtures.START
    private val now: Instant = MacrocycleFixtures.NOW

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        repo = TestObservationRepository(db)
        runBlocking {
            val rule = db.profileDao().insertRuleConfig(MacrocycleFixtures.ruleConfig())
            val macro = db.macrocycleDao().insertMacrocycle(MacrocycleFixtures.macrocycle())
            val revision = db.macrocycleDao().insertMacrocycleRevision(MacrocycleFixtures.revision(macro, rule))
            cycleId = db.cycleDao().insertCycle(MacrocycleFixtures.cycle(macro, revision, status = CycleStatus.TESTING))
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun draft(
        code: TestCode = TestCode.Z,
        reps: Int? = 12,
        rir: Int? = null,
        band: String? = null,
        protocol: TestProtocol = TestProtocol.MAX,
        level: Int? = null,
        exercise: ExerciseCode = ExerciseCode.ZGIB,
        bodyMassG: Int? = null,
    ) = TestResultDraft(
        code = code,
        protocol = protocol,
        exercise = exercise,
        reps = reps,
        level = level,
        rir = rir,
        bandLabel = band,
        bodyMassG = bodyMassG,
    )

    private fun newBattery(
        kind: TestBatteryKind = TestBatteryKind.INITIAL,
        status: TestBatteryStatus = TestBatteryStatus.PLANNED,
    ): Long = runBlocking { tests.insertTestBattery(MacrocycleFixtures.battery(cycleId, kind, status)) }

    private suspend fun save(
        battery: Long,
        draft: TestResultDraft,
        at: Instant = now,
    ): TestResultOutcome = repo.save(battery, date, draft, at)

    private fun TestResultOutcome.saved() = (this as TestResultOutcome.Saved).observation

    private suspend fun lock(battery: Long) {
        val version = checkNotNull(tests.battery(battery)).version
        assertEquals(1, tests.updateBatteryState(battery, version, TestBatteryStatus.LOCKED, now))
    }

    @Test
    fun `prvi upis pokrece bateriju i cuva rezultat sa procenom i uslovima`() =
        runBlocking {
            val battery = newBattery()
            val saved = save(battery, draft(rir = 2, band = "  Crvena ", bodyMassG = 82_500)).saved()
            assertEquals(12, saved.observedReps)
            assertEquals(2, saved.reportedRir)
            assertEquals(14, saved.estimatedMax)
            assertEquals("Crvena", saved.bandLabel)
            assertEquals(82_500, saved.bodyMassG)
            assertEquals(TestResultStatus.OBSERVED, saved.resultStatus)
            assertEquals(TestComparability.NEW_REFERENCE, saved.comparability)
            assertEquals("max", saved.protocolCode)
            assertEquals("zgib", saved.exerciseCode)
            assertEquals(TestBatteryStatus.IN_PROGRESS, tests.battery(battery)?.status)
            assertEquals(1, db.auditDao().recentStateTransitions(10).size)
        }

    @Test
    fun `izmena istog testa menja isti red i ne pokrece bateriju ponovo`() =
        runBlocking {
            val battery = newBattery()
            val first = save(battery, draft(reps = 8)).saved()
            val later = now.plusSeconds(60)
            val second = save(battery, draft(reps = 9, band = "plava"), later).saved()
            assertEquals(first.id, second.id)
            assertEquals(now, second.createdAt)
            assertEquals(later, second.updatedAt)
            assertEquals(1, tests.observationsOf(battery).size)
            assertEquals(9, tests.observation(battery, TestCode.Z)?.observedReps)
            assertEquals("plava", tests.observation(battery, TestCode.Z)?.bandLabel)
            assertEquals(1, db.auditDao().recentStateTransitions(10).size)
            assertEquals(TestBatteryStatus.IN_PROGRESS, tests.battery(battery)?.status)
        }

    @Test
    fun `beep cuva nivo bez procene`() =
        runBlocking {
            val battery = newBattery()
            val saved =
                save(
                    battery,
                    draft(TestCode.BEEP_Z, reps = null, level = 7, protocol = TestProtocol.BEEP),
                ).saved()
            assertEquals(7, saved.observedLevel)
            assertNull(saved.observedReps)
            assertNull(saved.reportedRir)
            assertNull(saved.estimatedMax)
        }

    @Test
    fun `zakljucana baterija ne prima ni novi ni izmenjen rezultat`() =
        runBlocking {
            val battery = newBattery()
            save(battery, draft(reps = 8))
            lock(battery)

            assertEquals(TestResultOutcome.BatteryClosed, save(battery, draft(reps = 20)))
            val other = draft(TestCode.A, reps = 4, exercise = ExerciseCode.AUSTRALIJSKI_ZGIB)
            assertEquals(TestResultOutcome.BatteryClosed, save(battery, other))
            assertEquals(8, tests.observation(battery, TestCode.Z)?.observedReps)
            assertEquals(1, tests.observationsOf(battery).size)
        }

    @Test
    fun `trigger zakljucavanja brani izmenu i mimo repozitorijuma`() {
        runBlocking {
            val battery = newBattery()
            val saved = save(battery, draft(reps = 8)).saved()
            lock(battery)
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking { tests.updateTestObservation(saved.copy(observedReps = 99)) }
            }
        }
    }

    @Test
    fun `nepostojeca baterija nije greska`() =
        runBlocking {
            assertEquals(TestResultOutcome.NoBattery, save(999, draft()))
        }

    @Test
    fun `uporedivost i referenca prate prethodnu zakljucanu bateriju`() =
        runBlocking {
            val first = newBattery()
            val previous = save(first, draft(reps = 10, band = "crvena")).saved()
            lock(first)

            val retest = newBattery(TestBatteryKind.RETEST)
            val same = save(retest, draft(reps = 12, band = "CRVENA")).saved()
            assertEquals(TestComparability.COMPARABLE, same.comparability)
            assertEquals(previous.id, same.referenceObservationId)

            val other = save(retest, draft(reps = 12, band = "plava")).saved()
            assertEquals(TestComparability.NOT_COMPARABLE, other.comparability)
            assertEquals(previous.id, other.referenceObservationId)

            val (lockedBattery, observations) = checkNotNull(repo.previousLocked(retest))
            assertEquals(first, lockedBattery.id)
            assertEquals(listOf(previous.id), observations.map { it.id })
            assertNull(repo.previousLocked(first))
        }

    @Test
    fun `baterija po datumu uzima najnovije razdoblje koje nije otkazano`() =
        runBlocking {
            val old = newBattery()
            assertEquals(old, repo.batteryOn(date.plusDays(3))?.id)
            assertNull(repo.batteryOn(date.minusDays(1)))
            assertNull(repo.batteryOn(date.plusDays(7)))
            val newer = newBattery(TestBatteryKind.RETEST)
            assertEquals(newer, repo.batteryOn(date)?.id)
            val version = checkNotNull(tests.battery(newer)).version
            tests.updateBatteryState(newer, version, TestBatteryStatus.CANCELLED)
            assertEquals(old, repo.batteryOn(date)?.id)
            assertTrue(repo.observations(old).isEmpty())
        }

    @Test
    fun `nacrt odbija neispravan oblik`() {
        assertThrows(IllegalArgumentException::class.java) {
            draft(TestCode.BEEP_Z, reps = 5, level = null, protocol = TestProtocol.BEEP)
        }
        assertThrows(IllegalArgumentException::class.java) { draft(reps = null, level = 5) }
        assertThrows(IllegalArgumentException::class.java) { draft(reps = 501) }
        assertThrows(IllegalArgumentException::class.java) { draft(reps = 5, rir = 6) }
        assertThrows(IllegalArgumentException::class.java) {
            draft(TestCode.BEEP_Z, reps = null, level = 101, protocol = TestProtocol.BEEP)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TestResultDraft(TestCode.BEEP_Z, TestProtocol.BEEP, ExerciseCode.ZGIB, level = 4, rir = 1)
        }
    }
}
