package dev.trening.data.repo

import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.PlanFixtures
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.PlanLayer
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/**
 * Brojevi liste Istorije (PRD F10) na ručno izračunatom fixture-u.
 *
 * Ciklus 1 (završen, lakat): baseline 3 dana (6 + 4 + 4 serije) i dan posle kraja ciklusa (4, ne računa se);
 * sesija 16. nov sa snapshot-om od 4 serije (sve čekirane), sesija 18. nov sa 4 serije (2 čekirane); 20. nov
 * nema sesije (ostaje 4 iz važećeg plana). Baseline 14, prilagođeno 12, započeto 8, urađeno 6.
 */
@RunWith(RobolectricTestRunner::class)
class HistoryRepositoryTest {
    private lateinit var db: TreningDatabase
    private lateinit var repo: HistoryRepository
    private var finished = 0L
    private var aborted = 0L

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        repo = HistoryRepository(db)
        runBlocking { build() }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun listaZavrsenihCiklusaIzbacujeAktivanIDajeMakrociklusSaZbirom() =
        runBlocking {
            val overview = repo.overview()
            val macro = overview.macrocycles.single()
            assertEquals(MacrocycleStatus.COMPLETED, macro.macrocycle.status)
            assertEquals(HistoryPriorities(50, 30, 20), macro.priorities)
            assertEquals(listOf(2, 1), macro.cycles.map { it.cycle.sequenceNo })
            assertEquals(mapOf(Goal.MAX to 6, Goal.IZGLED to 4), macro.developmentWeeks)
            assertEquals(HistorySets(14, 12, 8, 6), macro.sets)
        }

    @Test
    fun ciklusSaLaktomRezultatimaISerijamaPoTriNivoa() =
        runBlocking {
            val cycle =
                repo
                    .overview()
                    .macrocycles
                    .single()
                    .cycles
                    .single { it.cycle.id == finished }
            assertTrue(cycle.elbowMode)
            assertEquals(HistoryPriorities(50, 30, 20), cycle.priorities)
            assertEquals(HistorySets(14, 12, 8, 6), cycle.sets)
            assertEquals(42.9, cycle.sets.baselinePct)
            assertEquals(50.0, cycle.sets.adjustedPct)
            assertEquals(75.0, cycle.sets.actualPct)
            val kinds = cycle.results.associate { it.code to it.kind }
            assertEquals(
                mapOf(
                    TestCode.Z to HistoryResultKind.COMPARED,
                    TestCode.S to HistoryResultKind.NEW_REFERENCE,
                    TestCode.N to HistoryResultKind.NOT_RETESTED,
                ),
                kinds,
            )
            val z = cycle.results.first { it.code == TestCode.Z }
            assertEquals(3.0, z.diff)
            assertEquals(25.0, z.pct)
            assertNull(cycle.results.first { it.code == TestCode.S }.diff)
        }

    @Test
    fun prekinutCiklusBezPlanaIRezultataNemaSerijaNiLakta() =
        runBlocking {
            val cycle =
                repo
                    .overview()
                    .macrocycles
                    .single()
                    .cycles
                    .single { it.cycle.id == aborted }
            assertEquals(CycleStatus.ABORTED, cycle.cycle.status)
            assertFalse(cycle.elbowMode)
            assertTrue(cycle.results.isEmpty())
            assertEquals(HistorySets.EMPTY, cycle.sets)
            assertNull(cycle.sets.baselinePct)
        }

    @Test
    fun citanjeNeMenjaSacuvanePodatke() =
        runBlocking {
            suspend fun counts() =
                db.planDao().planVersionsOfCycle(finished).size to db.sessionDao().sessionsOfCycle(finished).size
            val before = counts()
            repo.overview()
            repo.overview()
            assertEquals(before, counts())
        }

    private suspend fun build() {
        val rule = db.profileDao().insertRuleConfig(MacrocycleFixtures.ruleConfig())
        val macrocycles = db.macrocycleDao()
        val macro = macrocycles.insertMacrocycle(MacrocycleFixtures.macrocycle(MacrocycleStatus.COMPLETED))
        val revision =
            macrocycles.insertMacrocycleRevision(
                MacrocycleFixtures.revision(macro, rule, status = DecisionStatus.CONFIRMED),
            )
        macrocycles.setCurrentRevision(macro, 1, revision, END)
        val cycles = db.cycleDao()
        finished =
            cycles.insertCycle(
                MacrocycleFixtures
                    .cycle(macro, revision, 1, CycleStatus.COMPLETED)
                    .copy(startDate = START, endDate = END, plannedEndDate = END),
            )
        aborted =
            cycles.insertCycle(
                MacrocycleFixtures
                    .cycle(macro, revision, 2, CycleStatus.ABORTED)
                    .copy(goal = Goal.IZGLED, developmentWeeks = 4, startDate = END, endDate = END.plusDays(3)),
            )
        // Aktivan ciklus sledećeg makrociklusa ne ulazi u Istoriju.
        val next = macrocycles.insertMacrocycle(MacrocycleFixtures.macrocycle(MacrocycleStatus.ACTIVE))
        val nextRevision = macrocycles.insertMacrocycleRevision(MacrocycleFixtures.revision(next, rule))
        cycles.insertCycle(MacrocycleFixtures.cycle(next, nextRevision, 1, CycleStatus.TRAINING))

        results(finished)
        plan(PlanFixtures.Cycle(rule, macro, finished))
    }

    private suspend fun results(cycle: Long) {
        val tests = db.testDao()
        val start =
            tests.insertTestBattery(
                MacrocycleFixtures.battery(cycle, TestBatteryKind.INITIAL),
            )
        val retest =
            tests.insertTestBattery(MacrocycleFixtures.battery(cycle, TestBatteryKind.RETEST))
        val observations =
            listOf(
                MacrocycleFixtures.observation(start, TestCode.Z, 12),
                MacrocycleFixtures.observation(start, TestCode.S, 20),
                MacrocycleFixtures.observation(start, TestCode.N, 8),
                MacrocycleFixtures.observation(retest, TestCode.Z, 15),
                MacrocycleFixtures.observation(retest, TestCode.S, 24).copy(conditionsHash = "cond-2"),
            )
        observations.forEach { tests.insertTestObservation(it) }
        for (battery in listOf(start, retest)) {
            tests.updateBatteryState(battery, 1, TestBatteryStatus.LOCKED, MacrocycleFixtures.NOW)
        }
        val cycles = db.cycleDao()
        val current = checkNotNull(cycles.cycle(cycle))
        cycles.setInitialBattery(cycle, current.version, start)
        cycles.setRetestBattery(cycle, current.version + 1, retest)
    }

    private suspend fun plan(base: PlanFixtures.Cycle) {
        val plans = db.planDao()
        val version = plans.insertPlanVersion(PlanFixtures.newVersion(base))
        val week = plans.insertPlanWeek(PlanFixtures.newWeek(version, base.cycle))
        val days = mutableMapOf<LocalDate, Long>()
        // Prvi dan ima dve stavke po 3 serije (6), ostali jednu stavku; poslednji dan je posle kraja ciklusa.
        val planned = listOf(START to 3, START.plusDays(2) to 4, START.plusDays(4) to 4, END.plusDays(8) to 4)
        for ((date, sets) in planned) {
            val elbow = if (date == START) ElbowPhase.L1 else null
            val day = plans.insertPlanDay(PlanFixtures.newDay(version, week, base.cycle, date).copy(elbowPhase = elbow))
            days[date] = day
            block(day, sets, if (date == START) 2 else 1)
        }
        plans.activateDaysOfVersion(version)
        plans.confirmPlanVersion(version, 1, MacrocycleFixtures.NOW, ChangeSource.ENGINE)
        val first = Snapshot(base, week, version, days.getValue(START), START)
        snapshot(first, SessionStatus.COMPLETED, sets = 2, items = 2, done = 4)
        val second = Snapshot(base, week, version, days.getValue(START.plusDays(2)), START.plusDays(2))
        snapshot(second, SessionStatus.PARTIAL, sets = 4, items = 1, done = 2)
    }

    private suspend fun block(
        day: Long,
        sets: Int,
        items: Int,
    ): List<Long> {
        val plans = db.planDao()
        val block = plans.insertPlanBlock(PlanFixtures.newBlock(day).copy(sets = sets))
        return (0 until items).map { plans.insertPlanItem(PlanFixtures.newItem(block, it)) }
    }

    private class Snapshot(
        val base: PlanFixtures.Cycle,
        val week: Long,
        val version: Long,
        val source: Long,
        val date: LocalDate,
    )

    private suspend fun snapshot(
        target: Snapshot,
        status: SessionStatus,
        sets: Int,
        items: Int,
        done: Int,
    ) {
        val sessions = db.sessionDao()
        val session = sessions.insertSession(PlanFixtures.newSession(target.base, target.source, target.date))
        val day =
            db.planDao().insertPlanDay(
                PlanFixtures.newDay(
                    target.version,
                    target.week,
                    target.base.cycle,
                    target.date,
                    PlanLayer.SESSION,
                    session,
                    sourceDayId = target.source,
                ),
            )
        var remaining = done
        for (item in block(day, sets, items)) {
            for (index in 0 until sets) {
                if (remaining == 0) break
                remaining--
                sessions.insertSetLog(setLog(item, session, index))
            }
        }
        val row = checkNotNull(sessions.session(session))
        sessions.updateSession(row.copy(status = status, startedAt = MacrocycleFixtures.NOW))
    }

    private fun setLog(
        item: Long,
        session: Long,
        index: Int,
    ) = SetLogEntity(
        planItemId = item,
        sessionId = session,
        setIndex = index,
        targetReps = 5,
        actualReps = 5,
        loggedAt = MacrocycleFixtures.NOW,
        updatedAt = MacrocycleFixtures.NOW,
    )

    private companion object {
        val START: LocalDate = PlanFixtures.DAY1
        val END: LocalDate = START.plusDays(6)
    }
}
