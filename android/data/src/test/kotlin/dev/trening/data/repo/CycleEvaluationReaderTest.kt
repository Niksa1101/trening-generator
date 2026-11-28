package dev.trening.data.repo

import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.entity.ReadinessLogEntity
import dev.trening.data.db.entity.SpecializationTargetEntity
import dev.trening.data.db.entity.TrainingProfileEntity
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SpecPriority
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class CycleEvaluationReaderTest {
    @Test
    fun istiProtokolIRezultatiDajuJednuPreporukuAOdlozeniTestJeVidljiv() {
        val db = TestDatabases.inMemory()
        try {
            val world = RevisionWorld(db)
            runBlocking {
                val on = LocalDate.parse(world.baseline.endDate)
                val cycle = checkNotNull(db.cycleDao().cycle(world.cycle))
                val revision = cycle.macrocycleRevisionId
                val macrocycles = db.macrocycleDao()
                macrocycles.decideRevision(revision, 1, DecisionStatus.CONFIRMED, null, world.now)
                macrocycles.setCurrentRevision(world.macrocycle, 1, revision, on.plusWeeks(12))
                val next =
                    db.cycleDao().insertCycle(
                        MacrocycleFixtures.cycle(world.macrocycle, revision, 2).copy(goal = Goal.IZGLED),
                    )
                val tests = db.testDao()
                val initial =
                    tests.insertTestBattery(
                        MacrocycleFixtures.battery(cycle.id, TestBatteryKind.RETEST).copy(
                            requiredCodesJson = encodeRetestProtocols(mapOf(TestCode.A to TestProtocol.MAX)),
                        ),
                    )
                val retest =
                    tests.insertTestBattery(
                        MacrocycleFixtures.battery(cycle.id, TestBatteryKind.PARTIAL_RETEST).copy(
                            startDate = on.minusDays(6),
                            endDate = on,
                            requiredCodesJson = encodeRetestProtocols(mapOf(TestCode.B to TestProtocol.BEEP)),
                        ),
                    )
                val reference = tests.insertTestObservation(MacrocycleFixtures.observation(initial, reps = 20))
                tests.insertTestObservation(
                    MacrocycleFixtures.observation(retest, reps = 25).copy(referenceObservationId = reference),
                )
                tests.insertTestObservation(MacrocycleFixtures.observation(initial, TestCode.S, reps = 30))
                tests.insertTestObservation(
                    MacrocycleFixtures
                        .observation(retest, TestCode.S, reps = 26)
                        .copy(method = TestProtocol.SUBMAKS_RIR),
                )
                tests.insertTestObservation(
                    MacrocycleFixtures.observation(retest, TestCode.P, reps = null, rir = null).copy(
                        resultStatus = TestResultStatus.DEFERRED,
                        deferredReasonCode = ReasonCode.RETEST_DEFERRED,
                        observedAt = null,
                    ),
                )
                tests.updateBatteryState(initial, 1, TestBatteryStatus.LOCKED, world.now)
                tests.updateBatteryState(retest, 1, TestBatteryStatus.LOCKED, world.now)
                db.cycleDao().setInitialBattery(cycle.id, cycle.version, initial)
                db.cycleDao().setRetestBattery(cycle.id, cycle.version + 1, retest)
                db.cycleDao().updateCycleState(
                    cycle.id,
                    cycle.version + 2,
                    CycleStatus.RETESTING,
                    EntityMarkers.activeCycle(CycleStatus.RETESTING),
                    EntityMarkers.planCycle(CycleStatus.RETESTING),
                )
                val profiles = db.profileDao()
                profiles.insertTrainingProfile(TrainingProfileEntity(createdAt = world.now, updatedAt = world.now))
                profiles.insertEquipmentItem(EquipmentItemEntity(kind = EquipmentKind.PULLUP_BAR, addedAt = world.now))
                db.injuryDao().insertSpecializationTarget(
                    SpecializationTargetEntity(
                        muscleGroup = MuscleGroup.CHEST_UPPER,
                        priority = SpecPriority.HIGH,
                        source = ChangeSource.USER,
                        activatedAt = world.now,
                    ),
                )
                val readiness =
                    ReadinessLogEntity(
                        localDate = cycle.plannedStartDate,
                        status = ReadinessStatus.YELLOW,
                        inputCompletenessPct = 100,
                        engineVersion = "test",
                        ruleConfigId = world.ruleConfig,
                        createdAt = world.now,
                        updatedAt = world.now,
                    )
                db.sessionDao().insertReadinessLog(readiness)
                db.sessionDao().insertReadinessLog(readiness.copy(localDate = on, status = ReadinessStatus.GREEN))

                val evaluation = checkNotNull(CycleEvaluationReader(db).read(cycle.id, on))
                val results = evaluation.summary.results.associateBy { it.code }
                assertEquals(TestResultStatus.NOT_TESTED, results.getValue(TestCode.A).status)
                assertEquals(TestResultStatus.NOT_TESTED, results.getValue(TestCode.B).status)
                assertEquals(25.0, results.getValue(TestCode.Z).pct)
                assertEquals(HistoryResultKind.NEW_REFERENCE, results.getValue(TestCode.S).kind)
                assertNull(results.getValue(TestCode.S).pct)
                assertEquals(HistoryResultKind.NOT_RETESTED, results.getValue(TestCode.P).kind)
                assertEquals(TestResultStatus.DEFERRED, results.getValue(TestCode.P).status)
                assertEquals(mapOf(ReadinessStatus.YELLOW to 1), evaluation.summary.recovery.early)
                assertEquals(mapOf(ReadinessStatus.GREEN to 1), evaluation.summary.recovery.recent)
                assertEquals(
                    MuscleGroup.CHEST_UPPER,
                    evaluation.summary.targets
                        .single()
                        .muscle,
                )
                assertEquals(0.0, evaluation.summary.sets.baselinePct)
                assertEquals(0.0, evaluation.summary.sets.adjustedPct)
                assertEquals(next, evaluation.plannedNext?.id)
                assertEquals(Goal.MAX, evaluation.recommendation?.recommended?.goal)
                assertTrue(
                    evaluation.recommendationInput
                        ?.evidence
                        ?.get(Goal.MAX)
                        ?.improving == true,
                )
                assertNull(evaluation.macrocycleSummary)
                val saved = evaluation.evaluationJson()
                assertEquals(evaluation.summary, decodeCycleEvaluationSummary(saved))
                assertFalse(saved.contains("symptoms_note"))
            }
        } finally {
            db.close()
        }
    }
}
