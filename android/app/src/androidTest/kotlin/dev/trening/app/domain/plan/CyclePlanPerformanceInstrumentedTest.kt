package dev.trening.app.domain.plan

import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.test.TestDayLoad
import dev.trening.app.feature.test.TestDayRepository
import dev.trening.app.time.AppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.entity.RuleConfigEntity
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.data.db.mapper.ScheduleJson
import dev.trening.data.db.mapper.toEntity
import dev.trening.data.repo.BaselineResult
import dev.trening.data.repo.CyclePlanRepository
import dev.trening.data.repo.LockInitialTestsResult
import dev.trening.data.security.DatabaseOpener
import dev.trening.data.security.OpenResult
import dev.trening.engine.injury.Restriction
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.Goal
import dev.trening.engine.model.InjuryActivationSource
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.trainingmax.TestResolutionInput
import dev.trening.engine.trainingmax.forbiddenTestCodes
import dev.trening.engine.trainingmax.resolveTests
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * PRD 7: generisanje ciklusa < 2 s na telefonu. Prava SQLCipher baza; meri se ceo `GenerateCyclePlanUseCase`
 * (čitanje, `resolveTests` + `buildCyclePlan` na `Dispatchers.Default`, upis u jednoj transakciji) za najduži
 * šablon (Beast, 7 razvojnih nedelja) i za lakat režim (Zimski, sa lakat deload-om i spajanjem faza).
 * Rezultat ide u logcat (`CyclePlanPerf`).
 */
@RunWith(AndroidJUnit4::class)
class CyclePlanPerformanceInstrumentedTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val names = mutableListOf<String>()
    private val opened = mutableListOf<TreningDatabase>()

    private val clock =
        object : AppClock {
            override fun now(): Instant = Instant.parse("2026-11-22T10:00:00Z")

            override fun zone(): ZoneId = AppClock.DEFAULT_ZONE
        }

    @After
    fun tearDown() {
        opened.forEach { it.close() }
        names.forEach { context.deleteDatabase(it) }
    }

    @Test
    fun zakljucavanjeTestNedeljeUzZabranuPropadanja() =
        runBlocking {
            val db = open("cycle-plan-no-dips-${UUID.randomUUID()}.db")
            val ban = Restriction(RestrictionKind.FORBID_FAMILY, family = ExerciseFamily.PROPADANJE)
            val cycle = insertWorld(db, TemplateId.LETNJI, Goal.MAX, elbow = false, restriction = ban)
            val repository = TestDayRepository(SessionContainer(db), clock)
            val model = (repository.load(clock.today(), review = true) as TestDayLoad.Ready).model
            assertTrue(model.missingTests.isEmpty())
            assertTrue(model.cards.none { it.code == TestCode.P || it.code == TestCode.Ps })

            val locked = repository.lockInitialResults(model) as LockInitialTestsResult.Locked

            assertEquals(TestBatteryStatus.LOCKED, db.testDao().battery(model.batteryId)?.status)
            assertEquals(CycleStatus.TRAINING, db.cycleDao().cycle(cycle)?.status)
            assertTrue(db.planDao().daysOfVersion(locked.planVersionId).isNotEmpty())
        }

    @Test
    fun generisanjeCiklusaTrajeManjeOdDveSekunde() {
        val results =
            listOf(
                measure("beast", TemplateId.BEAST, Goal.IZDRZLJIVOST, elbow = false),
                measure("zimski-lakat", TemplateId.ZIMSKI, Goal.MAX, elbow = true),
            )
        val summary = results.joinToString(" ") { (name, ms) -> "$name=${ms}ms" }
        Log.i(TAG, summary)
        InstrumentationRegistry.getInstrumentation().sendStatus(
            0,
            Bundle().apply { putString("cycle_plan_perf", summary) },
        )
        for ((name, ms) in results) {
            assertTrue("Generisanje ciklusa $name traje $ms ms (cilj < 2000 ms)", ms < LIMIT_MS)
        }
    }

    private fun measure(
        name: String,
        template: TemplateId,
        goal: Goal,
        elbow: Boolean,
    ): Pair<String, Long> {
        val db = open("cycle-plan-perf-$name-${UUID.randomUUID()}.db")
        val cycle = runBlocking { insertWorld(db, template, goal, elbow) }
        val useCase = GenerateCyclePlanUseCase(CyclePlanRepository(db), clock)
        val start = System.nanoTime()
        val result = runBlocking { useCase(cycle) }
        val ms = (System.nanoTime() - start) / NANOS_PER_MS
        assertTrue("Baseline $name nije upisan: $result", result is BaselineResult.Written)
        val days = runBlocking { db.planDao().daysOfVersion((result as BaselineResult.Written).planVersionId).size }
        assertTrue(days > 0)
        return name to ms
    }

    private fun open(name: String): TreningDatabase {
        names += name
        val key = ByteArray(KEY_SIZE) { (it * KEY_STEP + 7).toByte() }
        val result = DatabaseOpener(context, name).open(key)
        assertTrue("baza se mora otvoriti, a dobijeno $result", result is OpenResult.Success)
        return (result as OpenResult.Success).value.also { opened += it }
    }

    private suspend fun insertWorld(
        db: TreningDatabase,
        template: TemplateId,
        goal: Goal,
        elbow: Boolean,
        restriction: Restriction? = null,
    ): Long {
        val now = clock.now()
        val rule = db.profileDao().insertRuleConfig(RuleConfigEntity(configHash = "perf", createdAt = now))
        for (kind in EquipmentKind.entries) {
            db.profileDao().insertEquipmentItem(
                EquipmentItemEntity(
                    kind = kind,
                    loadG = 5_000.takeIf { kind == EquipmentKind.DUMBBELL },
                    addedAt = now,
                ),
            )
        }
        val macro =
            db.macrocycleDao().insertMacrocycle(
                MacrocycleEntity(
                    horizonWeeks = 26,
                    startDate = START,
                    targetEndDate = START.plusWeeks(26),
                    createdAt = now,
                ),
            )
        val revision =
            db.macrocycleDao().insertMacrocycleRevision(
                MacrocycleRevisionEntity(
                    macrocycleId = macro,
                    revisionNo = 1,
                    reasonCode = ReasonCode.INITIAL_PLAN,
                    source = ChangeSource.ENGINE,
                    priorityMaxPct = 100,
                    priorityIzdrzljivostPct = 0,
                    priorityIzgledPct = 0,
                    horizonWeeks = 26,
                    plannedEndDate = START.plusWeeks(26),
                    plannedCyclesJson = "[]",
                    explanation = "Perf",
                    engineVersion = "perf",
                    ruleConfigId = rule,
                    inputsJson = "{}",
                    inputsHash = "a".repeat(HASH_LENGTH),
                    basedOnVersion = 1,
                    proposedAt = now,
                ),
            )
        val cycle =
            db.cycleDao().insertCycle(
                CycleEntity(
                    macrocycleId = macro,
                    macrocycleRevisionId = revision,
                    sequenceNo = 1,
                    goal = goal,
                    templateId = template,
                    templateVersion = "perf_v1",
                    status = CycleStatus.TESTING,
                    activeMarker = 1,
                    developmentWeeks = 7,
                    plannedStartDate = START,
                    plannedEndDate = START.plusWeeks(10),
                    scheduleSnapshotJson = ScheduleJson.encode(ScheduleJson.decode(SCHEDULE)),
                    createdAt = now,
                ),
            )
        if (elbow) {
            db.injuryDao().insertInjuryState(
                InjuryStateEntity(
                    region = BodyRegion.ELBOW,
                    activationSource = InjuryActivationSource.REPORT_PROBLEM,
                    activatedOn = START,
                    activatedAt = now,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
        val battery =
            db.testDao().insertTestBattery(
                TestBatteryEntity(
                    cycleId = cycle,
                    kind = TestBatteryKind.INITIAL,
                    startDate = START,
                    endDate = START.plusDays(6),
                    createdAt = now,
                ),
            )
        check(db.cycleDao().setInitialBattery(cycle, 1, battery) == 1)
        if (restriction != null) {
            db.profileDao().insertUserRestriction(restriction.toEntity(activeFrom = START, createdAt = now))
        }
        val input =
            TestResolutionInput(
                goal = goal,
                elbowMode = elbow,
                forbiddenTests = SafetyConstraints(restrictions = listOfNotNull(restriction)).forbiddenTestCodes(),
            )
        val required = resolveTests(input, RuleConfigs.current, START).tests
        for (test in required) {
            if (test.status != null) continue
            val value = MAXES[test.testCode] ?: if (test.protocol == TestProtocol.BEEP) BEEP_LEVEL else continue
            val level = test.protocol == TestProtocol.BEEP
            val rir = if (test.protocol == TestProtocol.SUBMAKS_RIR) 2 else null
            db.testDao().insertTestObservation(
                TestObservationEntity(
                    batteryId = battery,
                    testCode = test.testCode,
                    protocolCode = test.protocol.code,
                    protocolVersion = 1,
                    exerciseCode = "zgib",
                    method = test.protocol,
                    resultStatus = TestResultStatus.OBSERVED,
                    observedReps = value.takeUnless { level },
                    observedLevel = value.takeIf { level },
                    reportedRir = rir,
                    estimatedMax = rir?.let { value + it },
                    conditionsHash = "cond-${test.testCode.code}",
                    observedAt = now,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
        if (restriction == null) {
            check(db.testDao().updateBatteryState(battery, 1, TestBatteryStatus.LOCKED, now) == 1)
        }
        return cycle
    }

    private companion object {
        const val TAG = "CyclePlanPerf"
        const val KEY_SIZE = 32
        const val KEY_STEP = 31
        const val LIMIT_MS = 2_000L
        const val NANOS_PER_MS = 1_000_000L
        const val HASH_LENGTH = 64
        const val BEEP_LEVEL = 8
        val START: LocalDate = LocalDate.parse("2026-11-16")
        const val SCHEDULE =
            """{"pon":"upper","uto":"noge","sre":"odmor","cet":"upper","pet":"noge","sub":"upper","ned":"odmor"}"""
        val MAXES =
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
                TestCode.BUR to 20,
            )
    }
}
