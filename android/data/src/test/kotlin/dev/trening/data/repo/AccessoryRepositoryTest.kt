package dev.trening.data.repo

import dev.trening.data.db.InjuryTestFixtures
import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.RecordSet
import dev.trening.data.db.SetPerformance
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.entity.UserRestrictionEntity
import dev.trening.data.db.mapper.provenance
import dev.trening.data.revision.ProposeResult
import dev.trening.data.revision.RevisionDecision
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SpecPriority
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class AccessoryRepositoryTest {
    private lateinit var db: TreningDatabase
    private lateinit var world: RevisionWorld
    private lateinit var repository: AccessoryRepository
    private val plans get() = db.planDao()
    private val injury get() = db.injuryDao()

    @Before
    fun prepare() {
        db = TestDatabases.inMemory()
        world = RevisionWorld(db)
        repository = AccessoryRepository(db)
    }

    @After
    fun close() = db.close()

    @Test
    fun `kalibracija i dva tolerantna treninga predlazu najmanju dostupnu tezinu`() =
        runBlocking {
            listOf(1500, 2000, 2500).forEach { grams ->
                db.profileDao().insertEquipmentItem(
                    EquipmentItemEntity(
                        kind = EquipmentKind.DUMBBELL,
                        loadG = grams,
                        quantity = 2,
                        addedAt = world.now,
                    ),
                )
            }
            assertEquals(listOf(1500, 2000, 2500), repository.equipment().loadsG)
            assertEquals(SpecializationSave.PROPOSED, updateTarget(SpecPriority.HIGH))
            confirm(planProposal(), world.today)

            val candidateDays = accessoryDays(world.today)
            assertTrue(candidateDays.size >= 4)
            val probe = candidateDays[0]
            saveExposure(probe, 12)
            assertNull(repository.proposeProgress(probe, world.now))
            val calibrationDay = probe.plusDays(1)
            val calibration = requireNotNull(repository.proposeProgress(calibrationDay, world.now))
            assertEquals(ReasonCode.ACCESSORY_ADDED, injury.openAccessoryProposals().single().reasonCode)
            confirm(calibration, calibrationDay)
            assertEquals(1500, injury.currentAccessory(EXERCISE, "std", calibrationDay)?.loadG)
            val first = candidateDays[1]
            val second = candidateDays[2]
            val future = candidateDays[3]
            val firstSession = saveExposure(first, 20)
            assertNull(repository.proposeProgress(first.plusDays(1), world.now))
            val secondSession = saveExposure(second, 20)
            val date = second.plusDays(1)
            val proposal = requireNotNull(repository.proposeProgress(date, world.now))
            val progression = injury.openAccessoryProposals().single()
            assertEquals(2000, progression.loadG)
            assertEquals(1, progression.sets)
            assertEquals(ReasonCode.ACCESSORY_LOAD_UP, progression.reasonCode)
            assertEquals(1500, storedLoad(future))
            val snapshot = db.sessionDao().snapshotOfSession(secondSession)
            val originalLogs = db.sessionDao().setLogsOfSession(firstSession)
            confirm(proposal, date)
            assertEquals(2000, storedLoad(future))
            assertEquals(DecisionStatus.CONFIRMED, injury.accessoryProgress(progression.id)?.status)
            assertEquals(snapshot, db.sessionDao().snapshotOfSession(secondSession))
            assertEquals(originalLogs, db.sessionDao().setLogsOfSession(firstSession))
            assertNull(repository.proposeProgress(date, world.now))
            assertNotEquals(world.baselineId, db.cycleDao().cycle(world.cycle)?.currentPlanVersionId)
        }

    @Test
    fun `novi ciklus u lakat rezimu zadrzava odrucenje samo sa dokumentovanom tolerancijom i bez zabrane`() =
        runBlocking {
            db.profileDao().insertEquipmentItem(
                EquipmentItemEntity(kind = EquipmentKind.DUMBBELL, loadG = 1500, quantity = 2, addedAt = world.now),
            )
            assertEquals(SpecializationSave.PROPOSED, updateTarget(SpecPriority.HIGH))
            confirm(planProposal(), world.today)
            val (probe, exposure) = accessoryDays(world.today)
            saveExposure(probe, 12)
            val calibrationDay = probe.plusDays(1)
            confirm(requireNotNull(repository.proposeProgress(calibrationDay, world.now)), calibrationDay)
            val prescription = checkNotNull(injury.currentAccessory(EXERCISE, "std", exposure))
            val session = saveExposure(exposure, 12)
            val next = nextElbowCycle(exposure.plusDays(7))
            val on = exposure.plusDays(13)
            val baseline = CyclePlanRepository(db)

            suspend fun newLateralRaises(): List<Int?> {
                val source = checkNotNull(baseline.load(next, ZoneOffset.UTC, on))
                val ready = prepareBaseline(source) as BaselinePreparation.Ready
                return ready.draft.plan.plan.days
                    .flatMap { day -> day.blocks.flatMap { it.items } }
                    .filter { it.exerciseCode.code == EXERCISE }
                    .map { it.loadG }
            }

            assertTrue(newLateralRaises().isEmpty())
            injury.insertPainLog(
                InjuryTestFixtures
                    .painLog(date = exposure, moment = PainMoment.SUTRADAN, score = 0)
                    .copy(sessionId = session),
            )
            assertEquals(setOf(prescription.loadG), newLateralRaises().toSet())

            db.profileDao().insertUserRestriction(
                UserRestrictionEntity(
                    kind = RestrictionKind.FORBID_EXERCISE,
                    targetCode = EXERCISE,
                    activeFrom = on,
                    createdAt = world.now,
                ),
            )
            assertTrue(newLateralRaises().isEmpty())
        }

    @Test
    fun `promena prioriteta cuva istoriju i prikazuje razlog izostavljanja na danu`() =
        runBlocking {
            assertEquals(SpecializationSave.PROPOSED, updateTarget(SpecPriority.HIGH))
            val proposal = planProposal()
            val trees = plans.dayTreesOfVersion(proposal.planVersionId)
            assertTrue(
                trees.any { tree ->
                    tree.provenance().any {
                        it.reason == ReasonCode.SPEC_NO_EQUIPMENT && it.target.date == tree.day.date
                    }
                },
            )
            assertEquals(SpecializationSave.BUSY, updateTarget(SpecPriority.MAINTAIN))
            confirm(proposal, world.today)
            assertEquals(SpecializationSave.PROPOSED, updateTarget(null))
            val history = injury.specializationHistory(MuscleGroup.DELT_SIDE)
            assertEquals(1, history.size)
            assertEquals(SpecPriority.HIGH, history.single().priority)
            assertEquals(world.now, history.single().deactivatedAt)
            assertTrue(injury.activeSpecializationTargets().isEmpty())
        }

    private suspend fun updateTarget(priority: SpecPriority?) =
        repository.setTarget(MuscleGroup.DELT_SIDE, priority, world.today, world.now)

    private suspend fun nextElbowCycle(start: LocalDate): Long {
        val cycles = db.cycleDao()
        val previous = checkNotNull(cycles.cycle(world.cycle))
        val status = CycleStatus.COMPLETED
        check(
            cycles.updateCycleState(
                previous.id,
                previous.version,
                status,
                EntityMarkers.activeCycle(status),
                EntityMarkers.planCycle(status),
                endDate = start.minusDays(1),
                completedAt = world.now,
            ) == 1,
        )
        injury.insertInjuryState(InjuryTestFixtures.injuryState())
        val next =
            cycles.insertCycle(
                MacrocycleFixtures
                    .cycle(previous.macrocycleId, previous.macrocycleRevisionId, 2, CycleStatus.TESTING)
                    .copy(
                        plannedStartDate = start,
                        plannedEndDate = start.plusWeeks(9),
                        scheduleSnapshotJson =
                            """
                            {"pon":"upper","uto":"noge","sre":"odmor",
                             "cet":"upper","pet":"noge","sub":"odmor","ned":"odmor"}
                            """.trimIndent(),
                    ),
            )
        val tests = db.testDao()
        val end = start.plusDays(6)
        val locked = end.atTime(18, 0).toInstant(ZoneOffset.UTC)
        val battery = tests.insertTestBattery(MacrocycleFixtures.battery(next).copy(startDate = start, endDate = end))
        check(cycles.setInitialBattery(next, 1, battery) == 1)
        for ((code, reps) in mapOf(TestCode.Z to 20, TestCode.A to 25, TestCode.S to 30, TestCode.B to 20)) {
            val pull = code == TestCode.Z || code == TestCode.A
            val protocol = if (pull) TestProtocol.SUBMAKS_RIR else TestProtocol.MAX
            tests.insertTestObservation(
                MacrocycleFixtures
                    .observation(battery, code, reps, rir = 2.takeIf { pull })
                    .copy(protocolCode = protocol.code, method = protocol, observedAt = locked),
            )
        }
        check(tests.updateBatteryState(battery, 1, TestBatteryStatus.LOCKED, locked) == 1)
        return next
    }

    private suspend fun planProposal(): ProposeResult.Proposed {
        val plan = checkNotNull(plans.openProposal(world.cycle))
        return ProposeResult.Proposed(plan.id, plan.status, plan.effectiveFrom, true)
    }

    private suspend fun confirm(
        proposal: ProposeResult.Proposed,
        date: LocalDate,
    ) {
        val version = checkNotNull(plans.planVersion(proposal.planVersionId))
        assertEquals(
            RevisionDecision.Applied(version.id, DecisionStatus.CONFIRMED),
            world.repo.confirm(version.id, version.version, world.now, date),
        )
    }

    private suspend fun accessoryDays(from: LocalDate) =
        plans
            .currentPlanDayTreesFrom(world.cycle, from)
            .filter { tree -> tree.blocks.any { block -> block.items.any { it.exerciseCode == EXERCISE } } }
            .map { it.day.date }

    private suspend fun storedLoad(date: LocalDate): Int? =
        plans
            .currentPlanDayTree(world.cycle, date)
            ?.blocks
            ?.flatMap { it.items }
            ?.single { it.exerciseCode == EXERCISE }
            ?.loadG

    private suspend fun saveExposure(
        date: LocalDate,
        reps: Int,
    ): Long {
        val id = world.session(date.toString(), SessionStatus.IN_PROGRESS)
        val sessions = db.sessionDao()
        val item = sessions.snapshotItems(id).single { it.exerciseCode == EXERCISE }
        val session = checkNotNull(sessions.session(id))
        val recorder = RecordSet(db)
        val performance = SetPerformance(actualReps = reps, rir = 4, techniqueOk = true, loadG = 1500)
        val invalid = runCatching { recorder.record(id, item.id, 0, performance.copy(loadG = 1750), world.now) }
        assertTrue(invalid.exceptionOrNull() is IllegalArgumentException)
        assertTrue(sessions.setLogsOfSession(id).isEmpty())
        assertEquals(1500, recorder.record(id, item.id, 0, performance, world.now).loadG)
        check(sessions.updateSession(session.copy(status = SessionStatus.COMPLETED, endedAt = world.now)) == 1)
        check(sessions.savePostWorkout(id, session.version, 5, 35, world.now) == 1)
        return id
    }

    private companion object {
        val EXERCISE = ExerciseCode.ODRUCENJE_BUCICAMA.code
    }
}
