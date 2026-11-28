package dev.trening.data.repo

import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.entity.TrainingProfileEntity
import dev.trening.data.db.entity.UserRestrictionEntity
import dev.trening.data.db.mapper.decodePlannedCycles
import dev.trening.data.db.mapper.toPlannedCyclesJson
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.RetestReadiness
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.model.WeekKind
import dev.trening.engine.periodization.PlannedCycle
import dev.trening.engine.templates.TEST_DEFS
import dev.trening.engine.today.NextActionArgs
import dev.trening.engine.today.NextActionKind
import dev.trening.engine.today.resolveNextAction
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class RetestRepositoryTest {
    private lateinit var db: TreningDatabase
    private lateinit var world: RevisionWorld
    private val repo get() = RetestRepository(db)
    private val now get() = world.now
    private val end get() = LocalDate.parse(world.baseline.endDate)
    private val start get() = end.minusDays(6)

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        world = RevisionWorld(db)
    }

    @After
    fun close() = db.close()

    @Test
    fun `AT13 bolest pomera retest iza oporavka i pomera ostatak makrociklusa`() =
        runBlocking {
            val following = timeline(Goal.MAX)
            val later = end.plusDays(3)
            assertEquals(RetestPreparation.CheckInRequired, repo.prepare(world.cycle, later))
            checkIn(later, illness = true)
            val proposal = repo.prepare(world.cycle, later) as RetestPreparation.Proposal
            assertEquals(RetestReadiness.DEFER, proposal.outcome.decision)
            assertTrue(proposal.protocols.isEmpty())
            val review = TodayReader(db).read(later)
            assertEquals(NextActionKind.RETEST_OR_EVALUATION, resolveNextAction(review.snapshot, later).kind)

            val confirm = async { repo.confirm(proposal, later, now) }
            val repeat = async { repo.confirm(proposal, later, now) }
            val outcomes = listOf(confirm.await(), repeat.await())
            assertEquals(1, outcomes.count { it == RetestConfirmation.Rescheduled(later.plusWeeks(1)) })
            assertEquals(1, outcomes.count { it == RetestConfirmation.Stale })

            val revised = checkNotNull(db.macrocycleDao().currentRevision(world.macrocycle))
            val calendar = decodePlannedCycles(revised.plannedCyclesJson)
            assertEquals(later.plusWeeks(1), calendar.last().startDate)
            assertEquals(revised.plannedEndDate, db.cycleDao().cycle(following)?.plannedEndDate)
            assertEquals(DecisionStatus.CONFIRMED, revised.status)
            assertEquals(3, db.macrocycleDao().revisionsOf(world.macrocycle).size)
            assertEquals(
                later.plusWeeks(1),
                db
                    .planDao()
                    .currentPlanWeeks(world.cycle)
                    .last()
                    .startDate,
            )
            assertEquals(
                WeekKind.DELOAD,
                db
                    .planDao()
                    .currentPlanWeeks(world.cycle)
                    .dropLast(1)
                    .last()
                    .weekKind,
            )
            assertNotNull(db.planDao().currentPlanDay(world.cycle, start))
            assertTrue(db.testDao().batteriesOfCycle(world.cycle).isEmpty())
            assertEquals(CycleStatus.TRAINING, db.cycleDao().cycle(world.cycle)?.status)
            assertFalse(TodayReader(db).read(later.plusDays(1)).snapshot.retestReady)
            assertEquals(RetestPreparation.Waiting(later.plusWeeks(1)), repo.prepare(world.cycle, later.plusDays(1)))
        }

    @Test
    fun `parcijalni retest čuva odlaganja i poredi se sa početkom istog ciklusa`() =
        runBlocking {
            timeline(Goal.IZDRZLJIVOST)
            val initial = initialObservation()
            db.profileDao().insertUserRestriction(
                UserRestrictionEntity(
                    kind = RestrictionKind.FORBID_EXERCISE,
                    targetCode = ExerciseCode.PROPADANJE.code,
                    activeFrom = start,
                    createdAt = now,
                ),
            )
            tolerantSession()
            checkIn(start)
            val proposal = repo.prepare(world.cycle, start) as RetestPreparation.Proposal
            assertEquals(RetestReadiness.PARTIAL, proposal.outcome.decision)
            assertFalse(TestCode.P in proposal.protocols)
            assertEquals(TestProtocol.MAX_60S, proposal.protocols[TestCode.BUR])
            val battery = (repo.confirm(proposal, start, now) as RetestConfirmation.Started).battery
            assertEquals(TestBatteryKind.PARTIAL_RETEST, battery.kind)
            assertEquals(battery.id, (repo.confirm(proposal, start, now) as RetestConfirmation.Started).battery.id)
            assertEquals(TestResultStatus.DEFERRED, db.testDao().observation(battery.id, TestCode.P)?.resultStatus)

            val observationRepo = TestObservationRepository(db)
            val forbidden = TestResultDraft(TestCode.P, TestProtocol.MAX, ExerciseCode.PROPADANJE, reps = 10)
            assertEquals(
                TestResultOutcome.NotAllowed,
                observationRepo.save(
                    battery.id,
                    start,
                    forbidden,
                    start.atTime(8, 0).toInstant(ZoneOffset.UTC),
                    ZoneOffset.UTC,
                ),
            )
            val differentProtocol =
                TestResultDraft(TestCode.Z, TestProtocol.SUBMAKS_RIR, ExerciseCode.ZGIB, reps = 13, rir = 2)
            assertEquals(
                TestResultOutcome.NotAllowed,
                observationRepo.save(
                    battery.id,
                    start,
                    differentProtocol,
                    start.atTime(8, 0).toInstant(ZoneOffset.UTC),
                    ZoneOffset.UTC,
                ),
            )
            val z = TestResultDraft(TestCode.Z, TestProtocol.MAX, ExerciseCode.ZGIB, reps = 20)
            assertTrue(
                observationRepo.save(
                    battery.id,
                    start,
                    z,
                    start.atTime(8, 0).toInstant(ZoneOffset.UTC),
                    ZoneOffset.UTC,
                ) is TestResultOutcome.Saved,
            )

            val version = checkNotNull(db.testDao().battery(battery.id)).version
            assertFalse(repo.lock(battery.id, version, start, now))
            assertTrue(repo.lock(battery.id, version, end, now))
            assertTrue(repo.lock(battery.id, version, end, now))
            val observed = checkNotNull(db.testDao().observation(battery.id, TestCode.Z))
            assertEquals(initial, observed.referenceObservationId)
            assertEquals(TestComparability.COMPARABLE, observed.comparability)
            assertEquals(TestResultStatus.DEFERRED, db.testDao().observation(battery.id, TestCode.BUR)?.resultStatus)
            assertEquals(TestBatteryStatus.LOCKED, db.testDao().battery(battery.id)?.status)
            assertEquals(
                TestResultOutcome.BatteryClosed,
                observationRepo.save(battery.id, end, z, end.atTime(8, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC),
            )
            val today = TodayReader(db).read(end)
            assertEquals(world.cycle, today.view.evaluationCycleId)
            assertEquals(
                NextActionArgs.MODE_EVALUATION,
                resolveNextAction(today.snapshot, end).args[NextActionArgs.MODE],
            )
        }

    @Test
    fun `burpi se ne planira uz sledeći Max i potvrda zastareva kada se promeni check-in`() =
        runBlocking {
            timeline(Goal.MAX)
            tolerantSession()
            checkIn(start)
            val proposal = repo.prepare(world.cycle, start) as RetestPreparation.Proposal
            assertEquals(RetestReadiness.STANDARD, proposal.outcome.decision)
            assertFalse(TestCode.BUR in proposal.protocols)
            checkIn(start, illness = true)
            assertEquals(RetestConfirmation.Stale, repo.confirm(proposal, start, now))
            assertNull(db.cycleDao().cycle(world.cycle)?.retestBatteryId)
        }

    @Test
    fun dailyRetestReadinessPreservesEarlierResults() =
        runBlocking {
            timeline(Goal.IZDRZLJIVOST)
            val reference = initialObservation()
            tolerantSession()
            checkIn(start)
            val battery = openRetest()
            val observations = TestObservationRepository(db)
            val draft = TestResultDraft(TestCode.Z, TestProtocol.MAX, ExerciseCode.ZGIB, reps = 22)
            val first =
                (
                    observations.save(
                        battery.id,
                        start,
                        draft,
                        start.atTime(8, 0).toInstant(ZoneOffset.UTC),
                        ZoneOffset.UTC,
                    ) as TestResultOutcome.Saved
                ).observation
            assertEquals(reference, first.referenceObservationId)
            assertEquals(TestComparability.COMPARABLE, first.comparability)
            val changed =
                observations.save(
                    battery.id,
                    start,
                    draft.copy(bandLabel = "plava"),
                    start.atTime(8, 0).toInstant(ZoneOffset.UTC),
                    ZoneOffset.UTC,
                )
            assertEquals(
                TestComparability.NOT_COMPARABLE,
                (changed as TestResultOutcome.Saved).observation.comparability,
            )

            val nextDay = start.plusDays(1)
            assertTrue(TestCode.BEEP_P in repo.blockedTests(nextDay))
            checkIn(nextDay, illness = true)
            assertEquals(battery.retestProtocols().keys, repo.blockedTests(nextDay))
            assertEquals(
                TestResultOutcome.NotAllowed,
                observations.save(
                    battery.id,
                    nextDay,
                    draft,
                    nextDay.atTime(8, 0).toInstant(ZoneOffset.UTC),
                    ZoneOffset.UTC,
                ),
            )
            assertEquals(
                TestResultOutcome.NotAllowed,
                observations.save(
                    battery.id,
                    start,
                    draft,
                    nextDay.atTime(8, 0).toInstant(ZoneOffset.UTC),
                    ZoneOffset.UTC,
                ),
            )
            assertEquals(first.id, db.testDao().observation(battery.id, TestCode.Z)?.id)
            assertEquals(listOf(reference), observations.previousLocked(battery.id)?.second?.map { it.id })

            val version = checkNotNull(db.testDao().battery(battery.id)).version
            assertTrue(repo.lock(battery.id, version, nextDay, now, deferRemaining = true))
            assertEquals(first.id, db.testDao().observation(battery.id, TestCode.Z)?.id)
            assertEquals(TestResultStatus.DEFERRED, db.testDao().observation(battery.id, TestCode.BEEP_P)?.resultStatus)
        }

    @Test
    fun continuationAppliesRestrictionOnlyOnItsDatesAndKeepsObservation() =
        runBlocking {
            val nextId = timeline(Goal.MAX)
            profileWithEquipment()
            val battery = lockCompleteRetest()
            val first = end.plusDays(1)
            db.profileDao().insertUserRestriction(
                UserRestrictionEntity(
                    kind = RestrictionKind.FORBID_EXERCISE,
                    targetCode = ExerciseCode.SKLEK.code,
                    activeFrom = first,
                    activeTo = first.plusDays(6),
                    createdAt = now,
                ),
            )
            val evaluation = checkNotNull(CycleEvaluationReader(db).read(world.cycle, end))
            val continuation = CycleContinuationRepository(db)
            assertTrue(continuation.continueAfterRetest(evaluation, Goal.MAX, now, end) { generate(it, end) })
            assertTrue(
                continuation.continueAfterRetest(evaluation, Goal.MAX, now, end) { error("Repeated generation") },
            )
            val next = checkNotNull(db.cycleDao().activeCycle())
            assertEquals(nextId, next.id)
            assertEquals(CycleStatus.TRAINING, next.status)
            assertEquals(battery.id, next.initialBatteryId)
            assertTrue(db.testDao().batteriesOfCycle(nextId).isEmpty())
            val days = db.planDao().daysOfVersion(checkNotNull(next.currentPlanVersionId))
            assertEquals(days.size, days.map { it.date }.distinct().size)
            assertEquals(first, days.first().date)
            val exerciseDays =
                days.filter { day ->
                    db
                        .planDao()
                        .currentPlanDayTree(nextId, day.date)
                        ?.blocks
                        .orEmpty()
                        .any { block -> block.items.any { it.exerciseCode == ExerciseCode.SKLEK.code } }
                }
            assertTrue(exerciseDays.isNotEmpty())
            assertTrue(exerciseDays.all { it.date >= first.plusWeeks(1) })
            val observation = db.testDao().observation(battery.id, TestCode.S)
            assertNotNull(observation)
            assertEquals(observation?.id, db.testDao().currentTrainingMax(TestCode.S, first)?.sourceObservationId)
        }

    @Test
    fun bridgeKeepsTodayActionUntilAPlanCanBeConfirmedExactlyOnce() =
        runBlocking {
            val nextId = timeline(Goal.MAX)
            profileWithEquipment()
            val battery = lockCompleteRetest()
            val continuation = CycleContinuationRepository(db)
            val evaluation = checkNotNull(CycleEvaluationReader(db).read(world.cycle, end))
            assertTrue(
                continuation.continueAfterRetest(evaluation, Goal.MAX, now, end) {
                    BaselineResult.NotReady(ReasonCode.GUARD_BASELINE_MISSING)
                },
            )
            val bridge = db.injuryDao().effectiveRecoveryPhases(nextId).single()
            assertEquals(RecoveryPhaseType.BRIDGE, bridge.type)
            val reviewDate = bridge.plannedEndDate.plusDays(1)
            assertFalse(TodayReader(db).read(bridge.plannedEndDate).snapshot.bridgeReviewDue)
            checkIn(reviewDate)
            val missing = BridgeContinuation.Blocked(ReasonCode.GUARD_BASELINE_MISSING, listOf(TestCode.Z))
            repeat(2) {
                val result =
                    continuation.confirmBridge(nextId, reviewDate, now) {
                        BaselineResult.NotReady(missing.reason, missing.missing)
                    }
                assertEquals(missing, result)
                assertNull(db.planDao().baseline(nextId))
                val today = TodayReader(db).read(reviewDate)
                assertEquals(
                    NextActionArgs.MODE_BRIDGE,
                    resolveNextAction(today.snapshot, reviewDate).args[NextActionArgs.MODE],
                )
            }
            val resumed = continuation.confirmBridge(nextId, reviewDate, now) { generate(it, reviewDate) }
            assertEquals(BridgeContinuation.Continued, resumed)
            val repeated = continuation.confirmBridge(nextId, reviewDate, now) { error("Repeated generation") }
            assertEquals(resumed, repeated)
            val next = checkNotNull(db.cycleDao().activeCycle())
            assertEquals(battery.id, next.initialBatteryId)
            assertEquals(CycleStatus.TRAINING, next.status)
            assertEquals(reviewDate, db.planDao().baseline(nextId)?.effectiveFrom)
            assertEquals(RecoveryStatus.COMPLETED, db.injuryDao().recoveryPhase(bridge.id)?.status)
            assertEquals(
                1,
                db
                    .auditDao()
                    .recentAuditLog(
                        100,
                    ).count { it.entityId == nextId && it.event == "cycle_resume_training" },
            )
        }

    private suspend fun profileWithEquipment() {
        val profiles = db.profileDao()
        profiles.insertTrainingProfile(TrainingProfileEntity(createdAt = now, updatedAt = now))
        for (kind in listOf(EquipmentKind.PULLUP_BAR, EquipmentKind.DIP_BARS, EquipmentKind.LOW_BAR)) {
            profiles.insertEquipmentItem(EquipmentItemEntity(kind = kind, addedAt = now))
        }
    }

    private suspend fun openRetest(): TestBatteryEntity {
        val proposal = repo.prepare(world.cycle, start) as RetestPreparation.Proposal
        return (repo.confirm(proposal, start, now) as RetestConfirmation.Started).battery
    }

    private suspend fun lockCompleteRetest(): TestBatteryEntity {
        tolerantSession()
        checkIn(start)
        checkIn(end)
        val battery = openRetest()
        val observations = TestObservationRepository(db)
        for ((code, protocol) in battery.retestProtocols()) {
            val def = TEST_DEFS.getValue(code)
            val draft = TestResultDraft(code, protocol, def.exercise, def.paused, reps = 25)
            assertTrue(
                observations.save(
                    battery.id,
                    end,
                    draft,
                    end.atTime(8, 0).toInstant(ZoneOffset.UTC),
                    ZoneOffset.UTC,
                ) is TestResultOutcome.Saved,
            )
        }
        val version = checkNotNull(db.testDao().battery(battery.id)).version
        assertTrue(repo.lock(battery.id, version, end, now))
        return battery
    }

    private suspend fun generate(
        cycleId: Long,
        on: LocalDate,
    ): BaselineResult {
        val repository = CyclePlanRepository(db)
        val source = checkNotNull(repository.load(cycleId, ZoneOffset.UTC, on))
        return when (val prepared = prepareBaseline(source)) {
            is BaselinePreparation.Ready -> repository.write(prepared.draft, now, on)
            is BaselinePreparation.MissingTests ->
                BaselineResult.NotReady(
                    ReasonCode.GUARD_BASELINE_MISSING,
                    prepared.codes,
                )
        }
    }

    private suspend fun timeline(nextGoal: Goal): Long {
        val cycles = db.cycleDao()
        val macros = db.macrocycleDao()
        val current = checkNotNull(cycles.cycle(world.cycle))
        val revision = checkNotNull(macros.macrocycleRevision(current.macrocycleRevisionId))
        check(macros.decideRevision(revision.id, revision.version, DecisionStatus.OBSOLETE, null, now) == 1)
        val followingEnd = end.plusWeeks(9)
        val planned =
            listOf(
                PlannedCycle(1, current.goal, current.templateVersion, current.plannedStartDate, end, 6, 2, 0, false),
                PlannedCycle(2, nextGoal, current.templateVersion, start, followingEnd, 6, 2, 0, true),
            )
        val established =
            macros.insertMacrocycleRevision(
                revision.copy(
                    id = 0,
                    revisionNo = 2,
                    status = DecisionStatus.CONFIRMED,
                    openMarker = null,
                    plannedEndDate = followingEnd,
                    plannedCyclesJson = planned.toPlannedCyclesJson(),
                    decidedAt = now,
                ),
            )
        check(macros.setCurrentRevision(world.macrocycle, 1, established, followingEnd) == 1)
        return cycles.insertCycle(
            MacrocycleFixtures.cycle(world.macrocycle, established, sequenceNo = 2).copy(
                goal = nextGoal,
                plannedStartDate = start,
                plannedEndDate = followingEnd,
                previousCycleId = current.id,
            ),
        )
    }

    private suspend fun checkIn(
        date: LocalDate,
        illness: Boolean = false,
    ) {
        val symptoms = if (illness) listOf(SafetySymptom.ACUTE_ILLNESS) else emptyList()
        val answers = CheckInAnswers(480, 5, 5, 1, 1, symptoms = symptoms)
        CheckInRepository(db).submit(date, answers, "checkin:$date:$illness", now)
    }

    private suspend fun tolerantSession() {
        val sample = world.baseline.days.last { it.weekKind == WeekKind.DELOAD && it.dayType in TRAINING_DAY_TYPES }
        val sessionId = world.session(sample.date, SessionStatus.COMPLETED)
        val version = checkNotNull(db.sessionDao().session(sessionId)).version
        check(db.sessionDao().savePostWorkout(sessionId, version, 5, 30, now) == 1)
    }

    private suspend fun initialObservation(): Long {
        val batteryId = db.testDao().insertTestBattery(MacrocycleFixtures.battery(world.cycle))
        val draft = TestResultDraft(TestCode.Z, TestProtocol.MAX, ExerciseCode.ZGIB, reps = 18)
        val saved =
            TestObservationRepository(
                db,
            ).save(batteryId, MacrocycleFixtures.START, draft, now) as TestResultOutcome.Saved
        val batteryVersion = checkNotNull(db.testDao().battery(batteryId)).version
        check(db.testDao().updateBatteryState(batteryId, batteryVersion, TestBatteryStatus.LOCKED, now) == 1)
        val cycleVersion = checkNotNull(db.cycleDao().cycle(world.cycle)).version
        check(db.cycleDao().setInitialBattery(world.cycle, cycleVersion, batteryId) == 1)
        return saved.observation.id
    }
}
