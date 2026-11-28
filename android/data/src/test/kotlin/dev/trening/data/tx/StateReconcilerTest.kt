package dev.trening.data.tx

import dev.trening.data.db.InjuryTestFixtures
import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.PlanFixtures
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.repo.TodayFixtures
import dev.trening.data.repo.TodayFixtures.TODAY
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.WeekKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class StateReconcilerTest {
    private lateinit var db: TreningDatabase
    private lateinit var reconciler: StateReconciler
    private val now: Instant = MacrocycleFixtures.NOW

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        reconciler = StateReconciler(db)
    }

    @After
    fun tearDown() = db.close()

    private fun reconcile() = runBlocking { reconciler.reconcile(TODAY, now) }

    private fun cycle(id: Long) = runBlocking { checkNotNull(db.cycleDao().cycle(id)) }

    private fun transitionRows() = runBlocking { db.auditDao().recentStateTransitions(50) }

    private fun auditRows() = runBlocking { db.auditDao().recentAuditLog(50) }

    @Test
    fun `prvi planirani deload dan prebacuje trening u deload, dvaput isti dan daje jedan prelaz i jedan audit red`() {
        val world = TodayFixtures.insert(db, weekKind = WeekKind.DELOAD)

        assertEquals(1, reconcile())
        assertEquals(0, reconcile())

        assertEquals(CycleStatus.DELOAD, cycle(world.base.cycle).status)
        assertEquals(1, transitionRows().size)
        assertEquals(1, auditRows().size)
        assertEquals(AuditEntity.CYCLE, auditRows().single().entityType)
        assertEquals("auto:cycle:${world.base.cycle}:to_deload:$TODAY:v1", transitionRows().single().idempotencyKey)
    }

    @Test
    fun `ponovljen kljuc istog dana ne pise drugi red ni posle ponovnog pokretanja`() {
        val world = TodayFixtures.insert(db, weekKind = WeekKind.LAKAT_DELOAD)
        repeat(3) { reconcile() }
        assertEquals(CycleStatus.DELOAD, cycle(world.base.cycle).status)
        assertEquals(1, transitionRows().size)
        assertEquals(2, cycle(world.base.cycle).version)
    }

    @Test
    fun `trening nedelja bez deloada ne menja nista`() {
        val world = TodayFixtures.insert(db)
        assertEquals(0, reconcile())
        assertEquals(CycleStatus.TRAINING, cycle(world.base.cycle).status)
        assertEquals(0, transitionRows().size)
    }

    @Test
    fun `kraj deloada vraca ciklus u trening`() {
        val world = TodayFixtures.insert(db, cycle = CycleStatus.DELOAD, weekKind = WeekKind.TRENING)
        assertEquals(1, reconcile())
        assertEquals(CycleStatus.TRAINING, cycle(world.base.cycle).status)
    }

    @Test
    fun `taper nedelja prebacuje trening u taper`() {
        val world = TodayFixtures.insert(db, weekKind = WeekKind.TAPER)
        assertEquals(1, reconcile())
        assertEquals(CycleStatus.TAPER, cycle(world.base.cycle).status)
    }

    @Test
    fun `taper nedelja prebacuje deload u taper jednim prelazom i jednim audit redom`() {
        val world = TodayFixtures.insert(db, cycle = CycleStatus.DELOAD, weekKind = WeekKind.TAPER)

        assertEquals(1, reconcile())
        assertEquals(0, reconcile())

        assertEquals(CycleStatus.TAPER, cycle(world.base.cycle).status)
        assertEquals(1, transitionRows().size)
        assertEquals(1, auditRows().size)
    }

    @Test
    fun `taper nedelja ne menja ciklus koji je vec u taperu`() {
        val world = TodayFixtures.insert(db, cycle = CycleStatus.TAPER, weekKind = WeekKind.TAPER)

        assertEquals(0, reconcile())

        assertEquals(CycleStatus.TAPER, cycle(world.base.cycle).status)
        assertEquals(0, transitionRows().size)
    }

    @Test
    fun `redosled nedelja makrociklusa prolazi trening, deload i taper, a retest ceka potvrdu`() {
        // Redosled iz BuildMacrocycle.timeline: razvoj, deload, taper, retest.
        val world = TodayFixtures.insert(db)
        addWeek(world, index = 2, kind = WeekKind.DELOAD)
        addWeek(world, index = 3, kind = WeekKind.TAPER)
        addWeek(world, index = 4, kind = WeekKind.RETEST, dayType = DayType.TEST)

        val statuses =
            (0L..3L).map { week ->
                runBlocking { reconciler.reconcile(TODAY.plusWeeks(week), now) }
                cycle(world.base.cycle).status
            }

        assertEquals(
            listOf(CycleStatus.TRAINING, CycleStatus.DELOAD, CycleStatus.TAPER, CycleStatus.TAPER),
            statuses,
        )
        assertEquals(2, transitionRows().size)
    }

    private fun addWeek(
        world: TodayFixtures.World,
        index: Int,
        kind: WeekKind,
        dayType: DayType = DayType.UPPER,
    ) = runBlocking {
        val date = TODAY.plusWeeks(index - 1L)
        val week =
            db.planDao().insertPlanWeek(
                PlanFixtures
                    .newWeek(world.version, world.base.cycle, index)
                    .copy(weekKind = kind, startDate = date, endDate = date.plusDays(6)),
            )
        db.planDao().insertPlanDay(
            TodayFixtures.day(world.version, week, world.base.cycle, date, dayType, index),
        )
        db.planDao().activateDaysOfVersion(world.version)
    }

    @Test
    fun `datum retesta sam ne menja stanje bez potvrđene spremnosti`() {
        listOf(CycleStatus.DELOAD, CycleStatus.TAPER).forEach { status ->
            val local = TestDatabases.inMemory()
            try {
                val world =
                    TodayFixtures.insert(
                        local,
                        cycle = status,
                        weekKind = WeekKind.RETEST,
                        dayType = DayType.TEST,
                    )
                assertEquals(0, runBlocking { StateReconciler(local).reconcile(TODAY, now) })
                assertEquals(status, runBlocking { local.cycleDao().cycle(world.base.cycle) }?.status)
            } finally {
                local.close()
            }
        }
    }

    @Test
    fun `retest se ne ulazi dok postoji nereseni bezbednosni dogadjaj`() {
        val world = TodayFixtures.insert(db, cycle = CycleStatus.TAPER, weekKind = WeekKind.RETEST)
        runBlocking { db.injuryDao().insertSafetyEvent(InjuryTestFixtures.safetyEvent()) }

        assertEquals(0, reconcile())

        assertEquals(CycleStatus.TAPER, cycle(world.base.cycle).status)
        assertEquals(0, transitionRows().size)
    }

    @Test
    fun `makrociklus ide u review kad je poslednji ciklus zavrsen`() {
        val world = TodayFixtures.insert(db, cycle = CycleStatus.COMPLETED, dayType = DayType.ODMOR)

        assertEquals(1, reconcile())
        assertEquals(0, reconcile())

        val macro = runBlocking { checkNotNull(db.macrocycleDao().macrocycle(world.base.macrocycle)) }
        assertEquals(MacrocycleStatus.REVIEW, macro.status)
        assertEquals(1, transitionRows().size)
        assertEquals(1, auditRows().size)
    }

    @Test
    fun `makrociklus ostaje aktivan dok postoji okvirni ciklus koji nije zavrsen`() {
        val world = TodayFixtures.insert(db, cycle = CycleStatus.COMPLETED, dayType = DayType.ODMOR)
        runBlocking {
            db.cycleDao().insertCycle(
                MacrocycleFixtures.cycle(world.base.macrocycle, world.revision, 2, CycleStatus.PROPOSED),
            )
        }

        assertEquals(0, reconcile())

        val macro = runBlocking { checkNotNull(db.macrocycleDao().macrocycle(world.base.macrocycle)) }
        assertEquals(MacrocycleStatus.ACTIVE, macro.status)
    }

    @Test
    fun `makrociklus bez zavrsenog ciklusa ne ide u review`() {
        val world = TodayFixtures.insert(db, cycle = CycleStatus.DISCARDED, dayType = DayType.ODMOR)
        assertEquals(0, reconcile())
        val macro = runBlocking { checkNotNull(db.macrocycleDao().macrocycle(world.base.macrocycle)) }
        assertEquals(MacrocycleStatus.ACTIVE, macro.status)
    }

    @Test
    fun `predlog plana cija je osnova promenjena istice, istovetna osnova ostaje`() {
        val world = TodayFixtures.insert(db)
        val cycleVersion = cycle(world.base.cycle).version
        runBlocking {
            val stale =
                db.planDao().insertPlanVersion(
                    PlanFixtures.newVersion(world.base, revisionNo = 2).copy(
                        basedOnVersion =
                            cycleVersion - 1,
                    ),
                )
            assertEquals(1, reconciler.reconcile(TODAY, now))
            val row = checkNotNull(db.planDao().planVersion(stale))
            assertEquals(DecisionStatus.EXPIRED, row.status)
            assertNull(row.openMarker)
            assertEquals(2, row.version)

            db.planDao().insertPlanVersion(
                PlanFixtures.newVersion(world.base, revisionNo = 3).copy(basedOnVersion = cycleVersion),
            )
            assertEquals(0, reconciler.reconcile(TODAY, now))
            assertEquals(0, reconciler.reconcile(TODAY, now))
        }
        assertEquals(1, transitionRows().size)
        assertEquals(1, auditRows().size)
    }

    @Test
    fun `predlog faze lakta i oporavka istice kad se promeni verzija roditelja`() {
        val world = TodayFixtures.insert(db)
        runBlocking {
            val injury = db.injuryDao().insertInjuryState(InjuryTestFixtures.injuryState())
            val rule = world.base.ruleConfig
            val decision =
                db.injuryDao().insertPhaseDecision(
                    InjuryTestFixtures.phaseDecision(injury, rule).copy(basedOnVersion = 0),
                )
            val recovery =
                db.injuryDao().insertRecoveryPhase(
                    InjuryTestFixtures
                        .recoveryPhase(world.base.cycle, rule, "2026-11-23", "2026-11-29")
                        .copy(status = RecoveryStatus.PROPOSED, openMarker = 1, basedOnVersion = 0),
                )

            assertEquals(2, reconciler.reconcile(TODAY, now))

            assertEquals(DecisionStatus.EXPIRED, db.injuryDao().phaseDecision(decision)?.status)
            assertEquals(RecoveryStatus.CANCELLED, db.injuryDao().recoveryPhase(recovery)?.status)
            assertNull(db.injuryDao().recoveryPhase(recovery)?.openMarker)
            assertEquals(0, reconciler.reconcile(TODAY, now))
        }
        assertEquals(2, transitionRows().size)
    }

    @Test
    fun `predlog revizije makrociklusa istice kad se promeni verzija makrociklusa`() {
        val world = TodayFixtures.insert(db)
        runBlocking {
            val revision =
                db.macrocycleDao().insertMacrocycleRevision(
                    MacrocycleFixtures
                        .revision(
                            world.base.macrocycle,
                            world.base.ruleConfig,
                            2,
                        ).copy(basedOnVersion = 0),
                )
            assertEquals(1, reconciler.reconcile(TODAY, now))
            assertEquals(DecisionStatus.EXPIRED, db.macrocycleDao().macrocycleRevision(revision)?.status)
            assertNull(db.macrocycleDao().openRevision(world.base.macrocycle))
        }
    }
}
