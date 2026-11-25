package dev.trening.app.domain.plan

import androidx.test.core.app.ApplicationProvider
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.entity.RuleConfigEntity
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.data.db.mapper.ScheduleJson
import dev.trening.data.repo.BaselineResult
import dev.trening.data.repo.CyclePlanRepository
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate
import kotlin.coroutines.CoroutineContext

@RunWith(RobolectricTestRunner::class)
class GenerateCyclePlanUseCaseTest {
    private lateinit var database: TreningDatabase
    private val start = LocalDate.parse("2026-11-16")
    private val clock = FakeAppClock(Instant.parse("2026-11-22T10:00:00Z"))
    private val compute = CountingDispatcher()
    private var cycle = 0L
    private var battery = 0L

    @Before
    fun setUp() {
        database = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
        runBlocking { insertWorld() }
    }

    @After
    fun tearDown() = database.close()

    private fun useCase() = GenerateCyclePlanUseCase(CyclePlanRepository(database), clock, compute)

    @Test
    fun `unlocked battery gives no baseline`() =
        runBlocking {
            val result = useCase()(cycle)
            assertEquals(BaselineResult.NotReady(ReasonCode.GUARD_BASELINE_MISSING), result)
            assertEquals(0, compute.dispatched)
        }

    @Test
    fun `locked battery gives one baseline computed off the main thread, repeated call is idempotent`() =
        runBlocking {
            check(database.testDao().updateBatteryState(battery, 1, TestBatteryStatus.LOCKED, clock.now()) == 1)
            val first = useCase()(cycle) as BaselineResult.Written
            assertTrue(first.created)
            assertTrue(compute.dispatched > 0)
            val stored = checkNotNull(database.cycleDao().cycle(cycle))
            assertEquals(first.planVersionId, stored.currentPlanVersionId)
            assertTrue(database.planDao().currentPlanDay(cycle, start.plusWeeks(1)) != null)

            clock.advance(java.time.Duration.ofDays(2))
            val second = useCase()(cycle) as BaselineResult.Written
            assertEquals(first.planVersionId, second.planVersionId)
            assertFalse(second.created)
        }

    private suspend fun insertWorld() {
        val now = clock.now()
        val rule = database.profileDao().insertRuleConfig(RuleConfigEntity(configHash = "fixture", createdAt = now))
        val macro =
            database.macrocycleDao().insertMacrocycle(
                MacrocycleEntity(
                    horizonWeeks = 26,
                    startDate = start,
                    targetEndDate = start.plusWeeks(26),
                    createdAt = now,
                ),
            )
        val revision =
            database.macrocycleDao().insertMacrocycleRevision(
                MacrocycleRevisionEntity(
                    macrocycleId = macro,
                    revisionNo = 1,
                    reasonCode = ReasonCode.INITIAL_PLAN,
                    source = ChangeSource.ENGINE,
                    priorityMaxPct = 100,
                    priorityIzdrzljivostPct = 0,
                    priorityIzgledPct = 0,
                    horizonWeeks = 26,
                    plannedEndDate = start.plusWeeks(26),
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
        cycle =
            database.cycleDao().insertCycle(
                CycleEntity(
                    macrocycleId = macro,
                    macrocycleRevisionId = revision,
                    sequenceNo = 1,
                    goal = Goal.MAX,
                    templateId = TemplateId.LETNJI,
                    templateVersion = "letnji_v1",
                    status = CycleStatus.TESTING,
                    activeMarker = 1,
                    developmentWeeks = 6,
                    plannedStartDate = start,
                    plannedEndDate = start.plusWeeks(9).minusDays(1),
                    scheduleSnapshotJson =
                        """{"pon":"upper","uto":"noge","sre":"odmor","cet":"upper","pet":"noge","sub":"upper","ned":"odmor"}"""
                            .let { ScheduleJson.encode(ScheduleJson.decode(it)) },
                    createdAt = now,
                ),
            )
        battery =
            database.testDao().insertTestBattery(
                TestBatteryEntity(
                    cycleId = cycle,
                    kind = TestBatteryKind.INITIAL,
                    startDate = start,
                    endDate = start.plusDays(6),
                    createdAt = now,
                ),
            )
        check(database.cycleDao().setInitialBattery(cycle, 1, battery) == 1)
        for ((code, reps) in MAXES) {
            database.testDao().insertTestObservation(
                TestObservationEntity(
                    batteryId = battery,
                    testCode = code,
                    protocolCode = TestProtocol.MAX.code,
                    protocolVersion = 1,
                    exerciseCode = "zgib",
                    method = TestProtocol.MAX,
                    resultStatus = TestResultStatus.OBSERVED,
                    observedReps = reps,
                    conditionsHash = "cond-$code",
                    observedAt = now,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
    }

    /** Broji poslove poslate na "računsku" nit (umesto `Dispatchers.Default`). */
    private class CountingDispatcher : CoroutineDispatcher() {
        var dispatched = 0

        override fun dispatch(
            context: CoroutineContext,
            block: Runnable,
        ) {
            dispatched++
            Dispatchers.Default.dispatch(context, block)
        }
    }

    private companion object {
        val MAXES =
            listOf(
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
