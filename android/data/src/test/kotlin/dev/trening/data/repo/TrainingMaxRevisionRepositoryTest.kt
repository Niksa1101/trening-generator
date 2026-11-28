package dev.trening.data.repo

import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.entity.PlanVersionTrainingMaxEntity
import dev.trening.data.db.mapper.ruleConfigEntity
import dev.trening.data.revision.RevisionDecision
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SpecPriority
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.rules.RuleOverrides
import dev.trening.engine.today.NextActionKind
import dev.trening.engine.today.resolveNextAction
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TrainingMaxRevisionRepositoryTest {
    private lateinit var db: TreningDatabase
    private lateinit var world: RevisionWorld
    private lateinit var repository: TrainingMaxRevisionRepository
    private val tests get() = db.testDao()
    private val plans get() = db.planDao()
    private val sessions get() = db.sessionDao()

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        world = RevisionWorld(db, ruleConfigEntity(RuleOverrides.NONE, MacrocycleFixtures.NOW))
        repository = TrainingMaxRevisionRepository(db)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `AT21 confirmation updates only future doses and records the new max`() =
        runBlocking {
            val original = seedTrainingMax()
            val sessionId = world.session(world.today.toString(), SessionStatus.COMPLETED, setLog = true)
            val entry = sessions.setLogsOfSession(sessionId).single()
            sessions.upsertSetLog(entry.copy(done = true, skipReason = null, actualReps = 1, targetReps = 1))
            val executed = sessions.setLogsOfSession(sessionId)
            val snapshot = sessions.snapshotOfSession(sessionId)
            val baseline = plans.dayTreesOfVersion(world.baselineId)
            val start = world.today.plusDays(1)
            val oldFuture =
                plans.currentPlanDayTreesFrom(world.cycle, start).first { day ->
                    day.blocks.any { block -> block.items.any { it.baseCode == TestCode.Z && it.reps == 2 } }
                }

            val proposal =
                repository.proposeManual(
                    TestCode.Z,
                    2,
                    1,
                    world.now,
                    world.today,
                ) as TrainingMaxProposal.Ready
            assertEquals(proposal, repository.proposeManual(TestCode.Z, 2, 1, world.now, world.today))
            val linked = plans.trainingMaxesOfVersion(proposal.planVersionId).single()
            val pending = checkNotNull(tests.trainingMaxRevision(linked.trainingMaxRevisionId))
            assertEquals(DecisionStatus.PROPOSED, pending.status)
            assertEquals(original.id, pending.previousRevisionId)
            assertEquals(start, pending.effectiveFrom)
            val danas = TodayReader(db).read(world.today)
            assertEquals(NextActionKind.CONFIRM_PROPOSAL, resolveNextAction(danas.snapshot, world.today).kind)
            assertEquals(proposal.planVersionId, danas.view.openPlanVersionId)
            assertEquals(ReasonCode.TM_MANUAL, world.repo.preview(proposal.planVersionId, world.today)?.reason)
            assertEquals(original, tests.currentTrainingMax(TestCode.Z, start))
            assertEquals(oldFuture, plans.currentPlanDayTree(world.cycle, oldFuture.day.date))

            val decision = world.repo.confirm(proposal.planVersionId, 1, world.now, world.today)
            assertEquals(RevisionDecision.Applied(proposal.planVersionId, DecisionStatus.CONFIRMED), decision)
            assertEquals(decision, world.repo.confirm(proposal.planVersionId, 1, world.now, world.today))
            assertEquals(original, tests.trainingMaxRevision(original.id))
            val active = checkNotNull(tests.currentTrainingMax(TestCode.Z, start))
            assertEquals(DecisionStatus.CONFIRMED, active.status)
            assertEquals(1, active.value)
            val future = checkNotNull(plans.currentPlanDayTree(world.cycle, oldFuture.day.date))
            val changed = future.blocks.flatMap { it.items }.filter { it.baseCode == TestCode.Z }
            assertTrue(changed.isNotEmpty())
            assertTrue(changed.all { it.reps != 2 && it.baseValue == 1 && it.trainingMaxRevisionId == active.id })

            assertEquals(executed, sessions.setLogsOfSession(sessionId))
            assertEquals(snapshot, sessions.snapshotOfSession(sessionId))
            assertEquals(
                baseline.map { it.blocks },
                plans.dayTreesOfVersion(world.baselineId).map { it.blocks },
            )
            assertEquals(2, tests.observation(checkNotNull(original.sourceObservationId))?.observedReps)
        }

    @Test
    fun `accessory revision keeps the new max even if this week started with the old max`() =
        checkMaxThroughAccessoryRevision(removeVersionLinks = false)

    @Test
    fun `legacy plan without max links reads items starting at the revision date`() =
        checkMaxThroughAccessoryRevision(removeVersionLinks = true)

    private fun checkMaxThroughAccessoryRevision(removeVersionLinks: Boolean) =
        runBlocking {
            val original = seedTrainingMax()
            db.openHelper.writableDatabase.execSQL(
                "UPDATE plan_item SET training_max_revision_id = ? WHERE base_code = 'Z'",
                arrayOf(original.id),
            )
            world.session(world.today.toString(), SessionStatus.COMPLETED)
            val proposal =
                repository.proposeManual(TestCode.Z, 2, 1, world.now, world.today) as TrainingMaxProposal.Ready
            val maxVersion = checkNotNull(plans.planVersion(proposal.planVersionId))
            assertEquals(
                RevisionDecision.Applied(maxVersion.id, DecisionStatus.CONFIRMED),
                world.repo.confirm(maxVersion.id, maxVersion.version, world.now, world.today),
            )
            val updated = checkNotNull(tests.currentTrainingMax(TestCode.Z, maxVersion.effectiveFrom))
            assertEquals(1, updated.value)
            if (removeVersionLinks) {
                db.openHelper.writableDatabase.execSQL(
                    "DELETE FROM plan_version_training_max WHERE plan_version_id = ?",
                    arrayOf(maxVersion.id),
                )
            }
            db.profileDao().insertEquipmentItem(
                EquipmentItemEntity(kind = EquipmentKind.DUMBBELL, loadG = 1500, quantity = 2, addedAt = world.now),
            )

            val accessory = AccessoryRepository(db)
            assertEquals(
                SpecializationSave.PROPOSED,
                accessory.setTarget(MuscleGroup.DELT_SIDE, SpecPriority.HIGH, world.today, world.now),
            )
            val accessoryVersion = checkNotNull(plans.openProposal(world.cycle))
            assertEquals(maxVersion.effectiveFrom, accessoryVersion.effectiveFrom)
            assertEquals(
                RevisionDecision.Applied(accessoryVersion.id, DecisionStatus.CONFIRMED),
                world.repo.confirm(accessoryVersion.id, accessoryVersion.version, world.now, world.today),
            )
            val items =
                plans
                    .currentPlanDayTreesFrom(world.cycle, accessoryVersion.effectiveFrom)
                    .flatMap { tree -> tree.blocks.flatMap { it.items } }
            assertTrue(items.any { it.exerciseCode == ExerciseCode.ODRUCENJE_BUCICAMA.code })
            val pulls = items.filter { it.baseCode == TestCode.Z }
            assertTrue(pulls.isNotEmpty())
            assertTrue(pulls.all { it.baseValue == updated.value && it.trainingMaxRevisionId == updated.id })
            assertEquals(updated.id, plans.trainingMaxesOfVersion(accessoryVersion.id).single().trainingMaxRevisionId)
            val displayed = ProgressReader(db).read(world.today).trainingMaxes.single { it.baseCode == TestCode.Z }
            assertEquals(updated.value, displayed.current.value)
            val next = repository.proposeManual(displayed.baseCode, displayed.current.value, 0, world.now, world.today)
            assertTrue(next is TrainingMaxProposal.Ready)
        }

    @Test
    fun `an existing plan proposal and a failed write leave no orphan TM`() =
        runBlocking {
            seedTrainingMax()
            val existing = world.repo.propose(world.draft(), world.now, world.today)
            assertEquals(
                TrainingMaxProposal.Unavailable.OPEN_PROPOSAL,
                repository.proposeManual(TestCode.Z, 2, 1, world.now, world.today),
            )
            assertNull(tests.openTrainingMaxProposal(TestCode.Z))
            val plan = existing as dev.trening.data.revision.ProposeResult.Proposed
            world.repo.reject(plan.planVersionId, 1, world.now, world.today)
            db.openHelper.writableDatabase.execSQL(
                """
                CREATE TRIGGER fail_tm_plan BEFORE INSERT ON plan_version
                WHEN NEW.reason_code = 'tm_manual'
                BEGIN SELECT RAISE(ABORT, 'injected'); END
                """.trimIndent(),
            )

            assertTrue(runCatching { repository.proposeManual(TestCode.Z, 2, 1, world.now, world.today) }.isFailure)
            assertNull(tests.openTrainingMaxProposal(TestCode.Z))
            assertEquals(1, tests.trainingMaxHistory(TestCode.Z).size)
            assertEquals(world.baselineId, db.cycleDao().cycle(world.cycle)?.currentPlanVersionId)
        }

    private suspend fun seedTrainingMax(): dev.trening.data.db.entity.TrainingMaxRevisionEntity {
        val battery = tests.insertTestBattery(MacrocycleFixtures.battery(world.cycle))
        val observation = tests.insertTestObservation(MacrocycleFixtures.observation(battery, TestCode.Z, reps = 2))
        check(tests.updateBatteryState(battery, 1, TestBatteryStatus.LOCKED, world.now) == 1)
        val id =
            tests.insertTrainingMaxRevision(
                MacrocycleFixtures
                    .trainingMax(world.ruleConfig, value = 2, status = DecisionStatus.CONFIRMED)
                    .copy(cycleId = world.cycle, sourceObservationId = observation, decidedAt = world.now),
            )
        plans.insertPlanVersionTrainingMax(PlanVersionTrainingMaxEntity(world.baselineId, TestCode.Z, id))
        return checkNotNull(tests.trainingMaxRevision(id))
    }
}
