package dev.trening.data.repo

import dev.trening.data.db.InjuryTestFixtures
import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.data.db.entity.TrainingProfileEntity
import dev.trening.data.db.mapper.ScheduleJson
import dev.trening.data.db.mapper.provenance
import dev.trening.data.db.mapper.toGeneratedDay
import dev.trening.data.db.mapper.toGeneratedWeek
import dev.trening.engine.canonical.Canonical
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.PlanVersionKind
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.model.TmReason
import dev.trening.engine.model.fromCode
import dev.trening.engine.model.stringOrNull
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.trainingmax.TestResolutionInput
import dev.trening.engine.trainingmax.resolveTests
import dev.trening.engine.week.outputHash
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class CyclePlanRepositoryTest {
    private lateinit var db: TreningDatabase
    private lateinit var repo: CyclePlanRepository
    private val zone = ZoneId.of("Europe/Belgrade")
    private val now = Instant.parse("2026-11-22T18:00:00Z")
    private val today = LocalDate.parse("2026-11-22")
    private val start = MacrocycleFixtures.START
    private var macrocycle = 0L
    private var cycle = 0L
    private var nextCycle = 0L

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        repo = CyclePlanRepository(db)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `macrocycle review cannot complete with a proposed cycle remaining`() =
        runBlocking {
            world()
            val macrocycles = db.macrocycleDao()
            val draft = checkNotNull(macrocycles.macrocycle(macrocycle))
            assertEquals(1, macrocycles.updateMacrocycleState(draft.id, draft.version, MacrocycleStatus.REVIEW, 1))
            val closing = checkNotNull(db.cycleDao().cycle(cycle))
            assertEquals(
                1,
                db.cycleDao().updateCycleState(closing.id, closing.version, CycleStatus.COMPLETED, null, 1),
            )
            val review = checkNotNull(macrocycles.macrocycle(macrocycle))
            val continuation = CycleContinuationRepository(db)
            assertFalse(continuation.completeMacrocycle(review.id, review.version, now, today))
            val proposed = checkNotNull(db.cycleDao().cycle(nextCycle))
            assertEquals(
                1,
                db.cycleDao().updateCycleState(proposed.id, proposed.version, CycleStatus.DISCARDED, null, null),
            )
            assertTrue(continuation.completeMacrocycle(review.id, review.version, now, today))
            assertTrue(continuation.completeMacrocycle(review.id, review.version, now, today))
            assertEquals(MacrocycleStatus.COMPLETED, macrocycles.macrocycle(macrocycle)?.status)
        }

    @Test
    fun `AT14 - locked retest activates a new plan only once without a new test week`() =
        runBlocking {
            world()
            db.profileDao().insertTrainingProfile(TrainingProfileEntity(createdAt = now, updatedAt = now))
            val original = repo.write(prepare(), now, today) as BaselineResult.Written
            val current = checkNotNull(db.cycleDao().cycle(cycle))
            val retestEnd = current.plannedEndDate
            val assessmentDate = retestEnd.plusDays(2)
            val completedAt = assessmentDate.atStartOfDay(zone).toInstant()
            val retest =
                db.testDao().insertTestBattery(
                    MacrocycleFixtures.battery(cycle, TestBatteryKind.PARTIAL_RETEST).copy(
                        startDate = retestEnd.minusDays(6),
                        endDate = retestEnd,
                    ),
                )
            for ((code, value) in GOLDEN) {
                val old = checkNotNull(db.testDao().observation(checkNotNull(current.initialBatteryId), code))
                val result = observation(retest, code, old.method, value, null)
                db.testDao().insertTestObservation(
                    if (code == TestCode.P) {
                        result.copy(
                            resultStatus = TestResultStatus.DEFERRED,
                            observedReps = null,
                            observedAt = null,
                            deferredReasonCode = ReasonCode.RETEST_DEFERRED,
                        )
                    } else {
                        result.copy(referenceObservationId = old.id, observedAt = completedAt)
                    },
                )
            }
            check(db.testDao().updateBatteryState(retest, 1, TestBatteryStatus.LOCKED, completedAt) == 1)
            check(db.cycleDao().setRetestBattery(cycle, current.version, retest) == 1)
            check(
                db.cycleDao().updateCycleState(
                    cycle,
                    current.version + 1,
                    CycleStatus.RETESTING,
                    EntityMarkers.ONE,
                    EntityMarkers.ONE,
                ) == 1,
            )
            val evaluation = checkNotNull(CycleEvaluationReader(db).read(cycle, assessmentDate))
            val continuation = CycleContinuationRepository(db)

            suspend fun apply() =
                continuation.continueAfterRetest(evaluation, Goal.IZDRZLJIVOST, completedAt, assessmentDate) { id ->
                    val source = checkNotNull(repo.load(id, zone, assessmentDate))
                    val prepared = prepareBaseline(source) as BaselinePreparation.Ready
                    repo.write(prepared.draft, completedAt, assessmentDate)
                }

            assertTrue(apply())
            assertTrue(apply())
            val next = checkNotNull(db.cycleDao().cycle(nextCycle))
            assertEquals(CycleStatus.COMPLETED, db.cycleDao().cycle(cycle)?.status)
            assertEquals(CycleStatus.TRAINING, next.status)
            assertEquals(retest, next.initialBatteryId)
            assertTrue(db.testDao().batteriesOfCycle(nextCycle).isEmpty())
            val nextPlan = checkNotNull(next.currentPlanVersionId)
            val nextDates = db.planDao().dayTreesOfVersion(nextPlan).map { it.day.date }
            val priorDates = db.planDao().dayTreesOfVersion(original.planVersionId).map { it.day.date }
            assertEquals(assessmentDate.plusDays(1), nextDates.minOrNull())
            assertTrue(nextDates.intersect(priorDates.toSet()).isEmpty())
            val bases = db.testDao().currentTrainingMaxes(nextDates.min()).associateBy { it.baseCode }
            assertEquals(TmReason.RETEST, bases[TestCode.Z]?.reason)
            assertEquals(db.testDao().observation(retest, TestCode.Z)?.id, bases[TestCode.Z]?.sourceObservationId)
            assertEquals(TmReason.CARRIED_OVER, bases[TestCode.P]?.reason)
            assertEquals(48, bases[TestCode.P]?.value)
            assertNull(bases[TestCode.P]?.sourceObservationId)
        }

    @Test
    fun `stored baseline equals the engine output for a full cycle`() =
        runBlocking {
            world()
            val planned = checkNotNull(db.cycleDao().cycle(cycle))
            assertEquals(
                1,
                db.cycleDao().updatePlannedDates(cycle, planned.version, start.minusWeeks(1), planned.plannedEndDate),
            )
            val draft = prepare()
            val result = repo.write(draft, now, today) as BaselineResult.Written
            assertTrue(result.created)

            val plans = db.planDao()
            val version = checkNotNull(plans.planVersion(result.planVersionId))
            assertEquals(PlanVersionKind.BASELINE, version.kind)
            assertEquals(1, version.revisionNo)
            assertEquals(DecisionStatus.CONFIRMED, version.status)
            assertNull(version.openMarker)
            assertEquals(draft.inputsHash, version.inputsHash)
            assertEquals(draft.plan.outputHash(), version.outputHash)
            assertEquals(version.inputsHash, Canonical.inputsHash(EngineJson.parseToJsonElement(version.inputsJson)))

            val generated = draft.plan.plan
            val weeks = plans.planWeeks(version.id)
            assertEquals(generated.weeks, weeks.map { it.toGeneratedWeek() })
            val kinds = weeks.associate { it.weekIndex to it.weekKind }
            val trees = plans.dayTreesOfVersion(version.id)
            assertEquals(generated.days, trees.map { it.toGeneratedDay(kinds.getValue(it.day.weekIndex)) })
            for (tree in trees) {
                val date = tree.day.date
                assertEquals(1, tree.day.currentMarker)
                assertEquals(draft.plan.modifications.filter { it.target.date == date }, tree.provenance())
                draft.plan.dayRoles[date.toString()]?.let { assertEquals(it, tree.day.dayRole) }
            }

            // TM revizije su potvrđene, plan ih koristi i nijedna nije PR (F19.2).
            val bases = plans.trainingMaxesOfVersion(version.id)
            assertEquals(draft.trainingMaxes.map { it.baseCode }.sorted(), bases.map { it.baseCode }.sorted())
            for (row in bases) {
                val tm = checkNotNull(db.testDao().trainingMaxRevision(row.trainingMaxRevisionId))
                assertEquals(DecisionStatus.CONFIRMED, tm.status)
                assertEquals(cycle, tm.cycleId)
            }
            val zgib =
                checkNotNull(db.testDao().currentTrainingMax(TestCode.Z, LocalDate.parse(generated.days[0].date)))
            assertEquals(45, zgib.value)
            assertNotNull(zgib.sourceObservationId)
            val items = trees.flatMap { tree -> tree.blocks.flatMap { it.items } }.filter { it.baseCode == TestCode.Z }
            assertTrue(items.isNotEmpty() && items.all { it.trainingMaxRevisionId == zgib.id })

            // Ciklus, makrociklus i okvirni sledeći ciklus.
            val stored = checkNotNull(db.cycleDao().cycle(cycle))
            val end = LocalDate.parse(generated.endDate)
            assertEquals(version.id, stored.currentPlanVersionId)
            assertEquals(start, stored.plannedStartDate)
            assertEquals(end, stored.plannedEndDate)
            assertEquals(generated.engineVersion, stored.engineVersion)
            val delta = end.toEpochDay() - start.plusWeeks(PLANNED_WEEKS).toEpochDay()
            assertEquals(
                start.plusWeeks(MACRO_WEEKS).plusDays(delta),
                db.macrocycleDao().macrocycle(macrocycle)?.plannedEndDate,
            )
            val next = checkNotNull(db.cycleDao().cycle(nextCycle))
            assertEquals(end.minusDays(6), next.plannedStartDate)

            // Planirane faze: deload i taper, nedelje pokazuju na njih.
            val phases = db.injuryDao().recoveryPhasesForCycle(cycle)
            assertEquals(listOf(RecoveryPhaseType.PLANNED_DELOAD, RecoveryPhaseType.TAPER), phases.map { it.type })
            assertTrue(phases.all { it.status == RecoveryStatus.SCHEDULED && it.planVersionId == version.id })
            assertEquals(phases.map { it.id }, weeks.mapNotNull { it.recoveryPhaseId })
            assertEquals(
                1,
                db.auditDao().stateTransitionsFor(dev.trening.engine.model.AuditEntity.PLAN_VERSION, version.id).size,
            )
        }

    @Test
    fun `running again with the same input gives the same hashes and writes nothing`() =
        runBlocking {
            world()
            val first = repo.write(prepare(), now, today) as BaselineResult.Written
            val counts = counts()
            val again = prepare()
            val version = checkNotNull(db.planDao().planVersion(first.planVersionId))
            assertEquals(version.inputsHash, again.inputsHash)
            assertEquals(version.outputHash, again.outputHash)
            val second = repo.write(again, now.plusSeconds(60), today.plusDays(1)) as BaselineResult.Written
            assertEquals(first.planVersionId, second.planVersionId)
            assertEquals(false, second.created)
            assertEquals(counts, counts())
        }

    @Test
    fun `novi ciklus bez specijalizacije i sipke ne propisuje vezbe sa sipkom i ima stabilne heseve`() =
        runBlocking {
            world()
            db.profileDao().insertTrainingProfile(TrainingProfileEntity(createdAt = now, updatedAt = now))

            fun exercises(draft: BaselineDraft) =
                draft.plan.plan.days.flatMap { it.blocks }.flatMap { block ->
                    val embedded = block.meta.stringOrNull(MetaKeys.EXERCISE_CODE)?.let { fromCode<ExerciseCode>(it) }
                    block.items.map { it.exerciseCode } + listOfNotNull(embedded)
                }
            val withBar = prepare()
            assertTrue(exercises(withBar).any { EquipmentKind.PULLUP_BAR in getExercise(it).equipment })
            val settings = TrainingSettingsRepository(db)
            val change =
                SettingsChange.Oprema(
                    db.profileDao().availableEquipment().filter { it.kind != EquipmentKind.PULLUP_BAR }.map {
                        EquipmentSpec(it.kind, loadG = it.loadG)
                    },
                )
            assertEquals(SettingsApplyResult.Saved, settings.apply(settings.preview(change, today), null, now, today))

            val withoutBar = prepare()
            assertNull(withoutBar.source.specialization)
            assertTrue(exercises(withoutBar).isNotEmpty())
            assertTrue(exercises(withoutBar).none { EquipmentKind.PULLUP_BAR in getExercise(it).equipment })
            assertTrue(withBar.inputsHash != withoutBar.inputsHash)
            val repeated = prepare()
            assertEquals(withoutBar.inputsHash, repeated.inputsHash)
            assertEquals(withoutBar.outputHash, repeated.outputHash)
            assertTrue(repo.write(withoutBar, now, today) is BaselineResult.Written)
        }

    @Test
    fun `overlapping elbow checkpoint and final deload are stored merged`() =
        runBlocking {
            world(elbow = true)
            val draft = prepare()
            val result = repo.write(draft, now, today) as BaselineResult.Written
            val injury = db.injuryDao()
            assertEquals(0, injury.overlappingRecoveryPhasePairs(cycle))
            val phases = injury.recoveryPhasesForCycle(cycle)
            val merged = phases.single { it.status == RecoveryStatus.MERGED }
            val survivor = phases.single { it.id == merged.mergedIntoId }
            assertEquals(RecoveryStatus.SCHEDULED, survivor.status)
            assertEquals(RecoveryPhaseType.INJURY_DELOAD, survivor.type)
            assertEquals(survivor.plannedStartDate, merged.plannedStartDate)
            val elbowDeload = phases.single { it.pausedTemplateWeek != null }
            assertEquals(elbowDeload.pausedTemplateWeek, elbowDeload.resumeTemplateWeek)
            val weeks = db.planDao().planWeeks(result.planVersionId)
            assertTrue(weeks.none { it.recoveryPhaseId == merged.id })
            assertTrue(weeks.any { it.recoveryPhaseId == survivor.id })
        }

    @Test
    fun `stale cycle, different existing baseline and missing tests are refused`() =
        runBlocking {
            world()
            val draft = prepare()
            val newerSource = draft.source.copy(cycleVersion = draft.source.cycleVersion + 1)
            assertEquals(BaselineResult.Stale, repo.write(draft.copy(source = newerSource), now, today))
            assertNull(db.planDao().baseline(cycle))

            val written = repo.write(draft, now, today) as BaselineResult.Written
            val other = draft.copy(outputHash = "f".repeat(64), source = newerSource)
            assertEquals(BaselineResult.Exists(written.planVersionId), repo.write(other, now, today))
        }

    @Test
    fun `injury activation during generation prevents a stale baseline`() =
        runBlocking {
            world()
            val draft = prepare()
            db.injuryDao().insertInjuryState(InjuryTestFixtures.injuryState())
            val stored = checkNotNull(db.cycleDao().cycle(cycle))

            assertEquals(draft.source.cycleVersion, stored.version)
            assertEquals(BaselineResult.Stale, repo.write(draft, now, today))
            assertNull(db.planDao().baseline(cycle))
        }

    @Test
    fun `missing blocking test gives no plan`() =
        runBlocking {
            world(skip = setOf(TestCode.Z))
            val source = checkNotNull(repo.load(cycle, zone, today))
            val prepared = prepareBaseline(source)
            assertTrue(prepared is BaselinePreparation.MissingTests)
            assertTrue(TestCode.Z in (prepared as BaselinePreparation.MissingTests).codes)
        }

    private suspend fun prepare(): BaselineDraft {
        val source = checkNotNull(repo.load(cycle, zone, today))
        assertTrue(source.batteryLocked)
        return (prepareBaseline(source) as BaselinePreparation.Ready).draft
    }

    private suspend fun counts(): List<Int> =
        listOf(
            db.planDao().planVersionsOfCycle(cycle).size,
            db.injuryDao().recoveryPhasesForCycle(cycle).size,
            TestCode.entries.sumOf { db.testDao().trainingMaxHistory(it).size },
            checkNotNull(db.cycleDao().cycle(cycle)).version,
        )

    private fun world(
        elbow: Boolean = false,
        skip: Set<TestCode> = emptySet(),
    ) = runBlocking {
        val rule = db.profileDao().insertRuleConfig(MacrocycleFixtures.ruleConfig())
        for (kind in EquipmentKind.entries) {
            db.profileDao().insertEquipmentItem(
                EquipmentItemEntity(
                    kind = kind,
                    loadG = 5_000.takeIf { kind == EquipmentKind.DUMBBELL },
                    addedAt = now,
                ),
            )
        }
        macrocycle =
            db.macrocycleDao().insertMacrocycle(
                MacrocycleFixtures
                    .macrocycle(
                        MacrocycleStatus.ACTIVE,
                    ).copy(plannedEndDate = start.plusWeeks(MACRO_WEEKS)),
            )
        val revision =
            db.macrocycleDao().insertMacrocycleRevision(
                MacrocycleFixtures.revision(macrocycle, rule, status = DecisionStatus.CONFIRMED),
            )
        val schedule =
            ScheduleJson.encode(
                ScheduleJson.decode(
                    """{"pon":"upper","uto":"noge","sre":"odmor","cet":"upper","pet":"noge","sub":"upper","ned":"odmor"}""",
                ),
            )
        cycle =
            db.cycleDao().insertCycle(
                MacrocycleFixtures.cycle(macrocycle, revision, status = CycleStatus.TESTING).copy(
                    goal = Goal.MAX,
                    templateId = TemplateId.LETNJI,
                    plannedEndDate = start.plusWeeks(PLANNED_WEEKS),
                    scheduleSnapshotJson = schedule,
                ),
            )
        nextCycle =
            db.cycleDao().insertCycle(
                MacrocycleFixtures.cycle(macrocycle, revision, sequenceNo = 2).copy(
                    goal = Goal.IZDRZLJIVOST,
                    plannedStartDate = start.plusWeeks(PLANNED_WEEKS).minusDays(6),
                    plannedEndDate = start.plusWeeks(PLANNED_WEEKS + 8),
                ),
            )
        if (elbow) db.injuryDao().insertInjuryState(InjuryTestFixtures.injuryState())
        val battery = db.testDao().insertTestBattery(MacrocycleFixtures.battery(cycle))
        check(db.cycleDao().setInitialBattery(cycle, 1, battery) == 1)
        val required =
            resolveTests(TestResolutionInput(goal = Goal.MAX, elbowMode = elbow), RuleConfigs.current, today).tests
        for (test in required) {
            if (test.status != null || test.testCode in skip) continue
            val value = GOLDEN[test.testCode] ?: continue
            val rir = if (test.protocol == TestProtocol.SUBMAKS_RIR) 2 else null
            db.testDao().insertTestObservation(observation(battery, test.testCode, test.protocol, value, rir))
        }
        check(db.testDao().updateBatteryState(battery, 1, TestBatteryStatus.LOCKED, now) == 1)
    }

    private fun observation(
        battery: Long,
        code: TestCode,
        protocol: TestProtocol,
        value: Int,
        rir: Int?,
    ): TestObservationEntity =
        MacrocycleFixtures.observation(battery, code, value, rir).copy(
            protocolCode = protocol.code,
            method = protocol,
            resultStatus = TestResultStatus.OBSERVED,
            observedReps = value,
            reportedRir = rir,
            estimatedMax = rir?.let { value + it },
        )

    private companion object {
        const val PLANNED_WEEKS = 9L
        const val MACRO_WEEKS = 26L

        // Sistem 7.1 (golden Letnji).
        val GOLDEN =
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
