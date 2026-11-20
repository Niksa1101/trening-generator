package dev.trening.data.tx

import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.data.db.mapper.AuditDetails
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.fromCode
import dev.trening.engine.state.Effect
import dev.trening.engine.state.Event
import dev.trening.engine.state.Events
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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

@RunWith(RobolectricTestRunner::class)
class TransitionRunnerTest {
    private lateinit var db: TreningDatabase
    private lateinit var runner: TransitionRunner
    private var cycleId: Long = 0
    private val cycles get() = db.cycleDao()
    private val audit get() = db.auditDao()

    @Before
    fun setup() {
        db = TestDatabases.inMemory()
        runner = TransitionRunner(db)
        runBlocking {
            val rule = db.profileDao().insertRuleConfig(MacrocycleFixtures.ruleConfig())
            val macrocycle = db.macrocycleDao().insertMacrocycle(MacrocycleFixtures.macrocycle())
            val revision = db.macrocycleDao().insertMacrocycleRevision(MacrocycleFixtures.revision(macrocycle, rule))
            cycleId = cycles.insertCycle(MacrocycleFixtures.cycle(macrocycle, revision, status = CycleStatus.TRAINING))
        }
    }

    @After
    fun cleanup() {
        db.close()
    }

    @Test
    fun concurrentDuplicatesApplyOnceAndReturnSameStoredResult() =
        runBlocking {
            val command = command()
            val rows = List(2) { async { run(command) } }.awaitAll()
            assertEquals(rows[0], rows[1])
            assertEquals(CommandStatus.APPLIED, rows[0].status)
            assertEquals(CycleStatus.DELOAD, cycles.cycle(cycleId)?.status)
            assertEquals(2, cycles.cycle(cycleId)?.version)
            assertEquals(1, audit.recentStateTransitions(10).size)
            assertEquals(1, audit.auditLogForTransition(rows[0].id).size)
        }

    @Test
    fun exceptionDuringEffectsRollsBackWritesAndAllowsRetry() =
        runBlocking {
            val command = command()
            val exception =
                assertThrows(IllegalStateException::class.java) {
                    runBlocking {
                        run(command) {
                            db.testDao().insertTestBattery(MacrocycleFixtures.battery(cycleId))
                            error("Test interruption")
                        }
                    }
                }
            assertEquals("Test interruption", exception.message)
            assertEquals(1, cycles.cycle(cycleId)?.version)
            assertEquals(CycleStatus.TRAINING, cycles.cycle(cycleId)?.status)
            assertNull(audit.stateTransitionByKey(command.idempotencyKey))
            assertTrue(db.testDao().batteriesOfCycle(cycleId).isEmpty())
            assertEquals(0L, audit.auditLogCount())
            assertEquals(CommandStatus.APPLIED, run(command).status)
        }

    @Test
    fun staleVersionsAndConditionalUpdateFailuresPersistRejections() =
        runBlocking {
            val commands = listOf(command(key = "stale-version", version = 6), command(key = "zero-rows"))
            commands.forEach { command ->
                val first =
                    assertThrows(StaleStateException::class.java) {
                        runBlocking { run(command, updater = { _, _ -> 0 }) }
                    }
                val retry =
                    assertThrows(StaleStateException::class.java) {
                        runBlocking { run(command, updater = { _, _ -> error("Replay attempted a write") }) }
                    }
                assertEquals(CommandStatus.REJECTED_STALE, first.storedResult.status)
                assertEquals(first.storedResult, retry.storedResult)
                assertEquals(first.storedResult, audit.stateTransitionByKey(command.idempotencyKey))
            }
            assertEquals(2, audit.recentStateTransitions(10).size)
            assertEquals(0L, audit.auditLogCount())
            assertEquals(1, cycles.cycle(cycleId)?.version)
        }

    @Test
    fun guardRejectionIsIdempotent() =
        runBlocking {
            val rejected = command(key = "guard", event = Events.Cycle.START_RETEST)
            val first = run(rejected, updater = { _, _ -> error("A rejection cannot update") })
            val again = run(rejected)
            assertEquals(CommandStatus.REJECTED_GUARD, first.status)
            assertEquals(ReasonCode.RETEST_DEFERRED, first.reasonCode)
            assertEquals(first, again)
            assertEquals(0L, audit.auditLogCount())
        }

    @Test
    fun eachChangedEntityGetsOneAuditEntry() =
        runBlocking {
            val result =
                run(command()) {
                    val id = db.testDao().insertTestBattery(MacrocycleFixtures.battery(cycleId))
                    listOf(
                        AuditedChange(
                            AuditEntity.TEST_BATTERY,
                            id,
                            "test_battery_created",
                            details = AuditDetails.of { id("cycle_id", cycleId) },
                        ),
                    )
                }
            val rows = audit.auditLogForTransition(result.id)
            assertEquals(listOf(AuditEntity.CYCLE, AuditEntity.TEST_BATTERY), rows.map { it.entityType })
            assertEquals("""{"cycle_id":$cycleId}""", rows[1].detailsJson)
        }

    @Test
    fun commandKeysUseDocumentedFormat() {
        val date = MacrocycleFixtures.START
        assertEquals("confirm:plan_version:7:v3", TransitionKeys.confirm(Machine.PLAN_VERSION, 7, 3))
        assertEquals("lock:test_battery:9:v1", TransitionKeys.lockTestBattery(9, 1))
        assertEquals("auto:cycle:7:to_deload:$date", TransitionKeys.automatic(Machine.CYCLE, 7, State("deload"), date))
    }

    private fun command(
        key: String = "start-deload",
        version: Int = 1,
        event: Event = Events.Cycle.START_DELOAD,
    ) = TransitionCommand(
        key,
        "ActivateDeload",
        Machine.CYCLE,
        cycleId,
        version,
        event,
        ChangeSource.USER,
        MacrocycleFixtures.NOW,
        MacrocycleFixtures.START,
    )

    private suspend fun run(
        command: TransitionCommand,
        updater: suspend (State, Int) -> Int = ::update,
        effects: suspend (List<Effect>) -> List<AuditedChange> = { emptyList() },
    ) = runner.run(
        command,
        load = { cycles.cycle(cycleId)?.let { VersionedState(State(it.status.code), it.version) } },
        update = updater,
        effects = effects,
    )

    private suspend fun update(
        to: State,
        version: Int,
    ): Int {
        val status = requireNotNull(fromCode<CycleStatus>(to.code))
        return cycles.updateCycleState(
            cycleId,
            version,
            status,
            EntityMarkers.activeCycle(status),
            EntityMarkers.planCycle(status),
        )
    }
}
