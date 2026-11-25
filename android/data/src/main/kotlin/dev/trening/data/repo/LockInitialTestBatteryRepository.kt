package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.tx.StaleStateException
import dev.trening.data.tx.TransitionCommand
import dev.trening.data.tx.TransitionKeys
import dev.trening.data.tx.TransitionRunner
import dev.trening.data.tx.VersionedState
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.state.Event
import dev.trening.engine.state.Events
import dev.trening.engine.state.GuardContext
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import java.time.Instant
import java.time.LocalDate

sealed interface LockInitialTestsResult {
    data class Locked(
        val planVersionId: Long,
    ) : LockInitialTestsResult

    data class MissingTests(
        val codes: List<TestCode>,
    ) : LockInitialTestsResult

    data object Unavailable : LockInitialTestsResult
}

/** T082: jedan korisnički korak upisuje zaključavanje, početne TM revizije, baseline i prelaz ciklusa. */
class LockInitialTestBatteryRepository(
    private val db: TreningDatabase,
) {
    private val tests = db.testDao()
    private val cycles = db.cycleDao()
    private val plans = db.planDao()
    private val runner = TransitionRunner(db)

    suspend fun lock(
        batteryId: Long,
        expectedVersion: Int,
        now: Instant,
        today: LocalDate,
        generate: suspend (cycleId: Long) -> BaselineResult,
    ): LockInitialTestsResult =
        try {
            db.withTransaction {
                val battery = tests.battery(batteryId) ?: return@withTransaction LockInitialTestsResult.Unavailable
                val cycle = cycles.cycle(battery.cycleId) ?: return@withTransaction LockInitialTestsResult.Unavailable
                if (cycle.initialBatteryId != battery.id ||
                    battery.kind !in setOf(TestBatteryKind.INITIAL, TestBatteryKind.CALIBRATION)
                ) {
                    return@withTransaction LockInitialTestsResult.Unavailable
                }
                val baseline = plans.baseline(cycle.id)
                if (battery.status == TestBatteryStatus.LOCKED &&
                    baseline?.status == DecisionStatus.CONFIRMED &&
                    cycle.status !in BEFORE_TRAINING &&
                    cycle.currentPlanVersionId != null
                ) {
                    return@withTransaction LockInitialTestsResult.Locked(baseline.id)
                }
                if (battery.version != expectedVersion ||
                    battery.status !in OPEN_BATTERY ||
                    cycle.status !in BEFORE_TRAINING ||
                    !canStartTraining()
                ) {
                    return@withTransaction LockInitialTestsResult.Unavailable
                }
                lockBattery(battery, now, today)
                val planVersionId =
                    when (val result = generate(cycle.id)) {
                        is BaselineResult.Written -> result.planVersionId
                        is BaselineResult.NotReady ->
                            throw Rollback(
                                if (result.missing.isNotEmpty()) {
                                    LockInitialTestsResult.MissingTests(result.missing)
                                } else {
                                    LockInitialTestsResult.Unavailable
                                },
                            )
                        else -> throw Rollback()
                    }
                val updated = cycles.cycle(cycle.id) ?: throw Rollback()
                beginTraining(updated, battery.id, planVersionId, now, today)
                LockInitialTestsResult.Locked(planVersionId)
            }
        } catch (rejected: Rollback) {
            rejected.result
        } catch (_: StaleStateException) {
            LockInitialTestsResult.Unavailable
        }

    private suspend fun canStartTraining(): Boolean {
        val profile = db.profileDao().trainingProfile()
        return profile?.medicalTrainingRestriction != true &&
            profile?.thyroidStatus != ThyroidStatus.UNREGULATED &&
            db.injuryDao().unresolvedSafetyEventCount() == 0
    }

    private suspend fun lockBattery(
        battery: TestBatteryEntity,
        now: Instant,
        today: LocalDate,
    ) {
        // Baterija može imati sve potrebne prenete rezultate i još nijedan novi unos.
        val started =
            if (battery.status == TestBatteryStatus.PLANNED) {
                val key =
                    TransitionKeys.automatic(
                        Machine.TEST_BATTERY,
                        battery.id,
                        State(TestBatteryStatus.IN_PROGRESS.code),
                        today,
                        battery.version,
                    )
                changeBattery(battery, key, Events.TestBattery.START, TestBatteryStatus.IN_PROGRESS, now, today)
                tests.battery(battery.id) ?: throw Rollback()
            } else {
                battery
            }
        changeBattery(
            started,
            TransitionKeys.lockTestBattery(started.id, started.version),
            Events.TestBattery.LOCK,
            TestBatteryStatus.LOCKED,
            now,
            today,
        )
    }

    @Suppress("LongParameterList")
    private suspend fun changeBattery(
        battery: TestBatteryEntity,
        key: String,
        event: Event,
        target: TestBatteryStatus,
        now: Instant,
        today: LocalDate,
    ) {
        val result =
            runner.run(
                command =
                    TransitionCommand(
                        key,
                        "TestBattery.${event.code}",
                        Machine.TEST_BATTERY,
                        battery.id,
                        battery.version,
                        event,
                        ChangeSource.USER,
                        now,
                        today,
                    ),
                load = { tests.battery(battery.id)?.let { VersionedState(State(it.status.code), it.version) } },
                update = { _, version ->
                    val lockedAt = now.takeIf { target == TestBatteryStatus.LOCKED }
                    tests.updateBatteryState(battery.id, version, target, lockedAt)
                },
            )
        if (result.status != CommandStatus.APPLIED) throw Rollback()
    }

    private suspend fun beginTraining(
        cycle: CycleEntity,
        batteryId: Long,
        planVersionId: Long,
        now: Instant,
        today: LocalDate,
    ) {
        val training = CycleStatus.TRAINING
        val result =
            runner.run(
                command =
                    TransitionCommand(
                        "begin_training:cycle:${cycle.id}:v${cycle.version}",
                        "BeginTraining",
                        Machine.CYCLE,
                        cycle.id,
                        cycle.version,
                        Events.Cycle.BEGIN_TRAINING,
                        ChangeSource.USER,
                        now,
                        today,
                    ),
                load = { cycles.cycle(cycle.id)?.let { VersionedState(State(it.status.code), it.version) } },
                update = { _, version ->
                    cycles.updateCycleState(
                        cycle.id,
                        version,
                        training,
                        EntityMarkers.activeCycle(training),
                        EntityMarkers.planCycle(training),
                    )
                },
                guards = {
                    val baseline = plans.baseline(cycle.id)
                    GuardContext(
                        batteryLocked = tests.battery(batteryId)?.status == TestBatteryStatus.LOCKED,
                        baselineConfirmed =
                            baseline?.id == planVersionId &&
                                baseline.status == DecisionStatus.CONFIRMED &&
                                cycle.currentPlanVersionId == planVersionId,
                    )
                },
            )
        if (result.status != CommandStatus.APPLIED) throw Rollback()
    }

    // Vraćanje neuspešnog ishoda unutar Room transakcije bi potvrdilo dotadašnje upise.
    private class Rollback(
        val result: LockInitialTestsResult = LockInitialTestsResult.Unavailable,
    ) : RuntimeException()

    private companion object {
        val OPEN_BATTERY = setOf(TestBatteryStatus.PLANNED, TestBatteryStatus.IN_PROGRESS)
        val BEFORE_TRAINING = setOf(CycleStatus.TESTING, CycleStatus.CALIBRATING)
    }
}
