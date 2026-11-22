package dev.trening.data.repo

import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.PlanFixtures
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.mapper.decodePlannedCycles
import dev.trening.data.db.mapper.toPlannedCyclesJson
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SessionEndReason
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.periodization.PlannedCycle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class CycleLifecycleRepositoryTest {
    private lateinit var db: TreningDatabase
    private lateinit var repository: CycleLifecycleRepository
    private val start: LocalDate = MacrocycleFixtures.START
    private val now: Instant = MacrocycleFixtures.NOW
    private val today: LocalDate = start.plusWeeks(2)

    private var macroId = 0L
    private var revisionId = 0L
    private var ruleId = 0L
    private val cycleIds = mutableListOf<Long>()

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        repository = CycleLifecycleRepository(db)
        world()
    }

    @After
    fun tearDown() = db.close()

    /** Makrociklus sa tri ciklusa: prvi je u toku (trening), druga dva su okvirna. */
    private fun world() =
        runBlocking {
            ruleId = db.profileDao().insertRuleConfig(MacrocycleFixtures.ruleConfig())
            macroId = db.macrocycleDao().insertMacrocycle(MacrocycleFixtures.macrocycle(MacrocycleStatus.ACTIVE))
            val shapes = (1..3).map(::shape)
            revisionId =
                db.macrocycleDao().insertMacrocycleRevision(
                    MacrocycleFixtures
                        .revision(macroId, ruleId, 1, DecisionStatus.CONFIRMED)
                        .copy(plannedCyclesJson = shapes.toPlannedCyclesJson()),
                )
            db.macrocycleDao().setCurrentRevision(macroId, 1, revisionId, shapes.last().endDate)
            shapes.forEach { shape ->
                val status = if (shape.ordinal == 1) CycleStatus.TRAINING else CycleStatus.PROPOSED
                val base = MacrocycleFixtures.cycle(macroId, revisionId, shape.ordinal, status)
                cycleIds +=
                    db.cycleDao().insertCycle(
                        base.copy(
                            plannedStartDate = shape.startDate,
                            plannedEndDate = shape.endDate,
                            startDate = if (shape.ordinal == 1) shape.startDate else null,
                        ),
                    )
            }
        }

    private fun shape(ordinal: Int): PlannedCycle {
        val from = start.plusWeeks(8L * (ordinal - 1))
        return PlannedCycle(
            ordinal = ordinal,
            goal = Goal.MAX,
            templateVersion = "letnji_v1",
            startDate = from,
            endDate = from.plusWeeks(9).minusDays(1),
            developmentWeeks = 6,
            transitionWeeks = 1,
            elbowDeloadWeeks = 0,
            provisional = ordinal > 1,
        )
    }

    private fun cycle(index: Int): CycleEntity = runBlocking { checkNotNull(db.cycleDao().cycle(cycleIds[index])) }

    private fun abort(
        index: Int = 0,
        version: Int = cycle(index).version,
    ) = runBlocking { repository.abort(cycleIds[index], version, now, today) }

    private fun discard(
        index: Int,
        version: Int = cycle(index).version,
    ) = runBlocking { repository.discardProvisional(cycleIds[index], version, now, today) }

    private fun transitions() = runBlocking { db.auditDao().recentStateTransitions(50) }

    private fun audit() = runBlocking { db.auditDao().recentAuditLog(50) }

    @Test
    fun `prekid ciklusa upisuje prelaz, audit i skida marker aktivnosti`() {
        assertEquals(CycleActionResult.Applied(), abort())

        val aborted = cycle(0)
        assertEquals(CycleStatus.ABORTED, aborted.status)
        assertNull(aborted.activeMarker)
        assertEquals(today, aborted.endDate)
        assertEquals(2, aborted.version)
        val transition = transitions().single()
        assertEquals("abort:cycle:${cycleIds[0]}:v1", transition.idempotencyKey)
        assertEquals(CommandStatus.APPLIED, transition.status)
        assertEquals("training", transition.fromState)
        assertEquals("aborted", transition.toState)
        assertEquals(ChangeSource.USER, transition.source)
        val row = audit().single()
        assertEquals(AuditEntity.CYCLE, row.entityType)
        assertEquals("cycle_abort", row.event)
        assertEquals(ChangeSource.USER, row.source)
        // odbačeni ciklusi i ostali ciklusi su nedirnuti
        assertEquals(CycleStatus.PROPOSED, cycle(1).status)
    }

    @Test
    fun `dupli tap vraca sacuvan rezultat bez drugog prelaza`() {
        val version = cycle(0).version
        assertEquals(CycleActionResult.Applied(), abort(version = version))
        assertEquals(CycleActionResult.Applied(), abort(version = version))

        assertEquals(1, transitions().size)
        assertEquals(1, audit().size)
        assertEquals(2, cycle(0).version)
    }

    @Test
    fun `prekid zatvara svaku zapocetu sesiju jednom i cuva ostale`() {
        val base = PlanFixtures.Cycle(ruleId, macroId, cycleIds[0])
        val statuses =
            listOf(
                SessionStatus.IN_PROGRESS,
                SessionStatus.PLANNED,
                SessionStatus.READY,
                SessionStatus.IN_PROGRESS,
                SessionStatus.ADJUSTED,
            )
        val sessions =
            runBlocking {
                val plan = db.planDao()
                val version = plan.insertPlanVersion(PlanFixtures.newVersion(base, status = DecisionStatus.CONFIRMED))
                val week = plan.insertPlanWeek(PlanFixtures.newWeek(version, base.cycle))
                statuses.mapIndexed { index, status ->
                    val date = PlanFixtures.DAY1.plusDays(index.toLong())
                    val day = plan.insertPlanDay(PlanFixtures.newDay(version, week, base.cycle, date))
                    val session =
                        PlanFixtures.newSession(base, day, date).copy(
                            status = status,
                            startedAt = now.takeIf { status == SessionStatus.IN_PROGRESS },
                        )
                    session.copy(id = db.sessionDao().insertSession(session))
                }
            }
        val open = sessions.filter { it.status == SessionStatus.IN_PROGRESS }
        val version = cycle(0).version
        val expected = CycleActionResult.Applied(open.map { it.planDayId })
        assertEquals(expected, abort(version = version))
        assertEquals(expected, abort(version = version))

        val actual = runBlocking { db.sessionDao().sessionsOfCycle(base.cycle) }
        assertEquals(
            sessions.map {
                if (it.status == SessionStatus.IN_PROGRESS) {
                    it.copy(
                        status = SessionStatus.PARTIAL,
                        endedAt = now,
                        endReason = SessionEndReason.USER_STOP,
                        updatedAt = now,
                        version = it.version + 1,
                    )
                } else {
                    it
                }
            },
            actual,
        )
        val rows = audit().filter { it.event == "session_closed_by_cycle_abort" }
        assertEquals(open.map { it.id }.sorted(), rows.map { it.entityId }.sorted())
        assertTrue(
            rows.all {
                it.entityType == AuditEntity.SESSION && it.fromState == "in_progress" &&
                    it.toState == "partial"
            },
        )
    }

    @Test
    fun `zastarela verzija ne menja ciklus`() {
        assertEquals(CycleActionResult.Stale, abort(version = 7))

        assertEquals(CycleStatus.TRAINING, cycle(0).status)
        assertTrue(transitions().none { it.status == CommandStatus.APPLIED })
    }

    @Test
    fun `vec prekinut ciklus se ne prekida ponovo`() {
        abort()

        val second = abort()

        assertTrue(second is CycleActionResult.NotAllowed)
        assertEquals(1, transitions().count { it.status == CommandStatus.APPLIED })
    }

    @Test
    fun `prekid zatvara otvoren predlog plana tog ciklusa`() {
        val base = PlanFixtures.Cycle(ruleId, macroId, cycleIds[0])
        val baseline = PlanFixtures.newVersion(base, status = DecisionStatus.CONFIRMED)
        runBlocking {
            db.planDao().insertPlanVersion(baseline)
            db.planDao().insertPlanVersion(PlanFixtures.newVersion(base, revisionNo = 2))
        }
        assertNotNull(runBlocking { db.planDao().openProposal(cycleIds[0]) })

        abort()

        assertNull(runBlocking { db.planDao().openProposal(cycleIds[0]) })
        assertTrue(audit().any { it.entityType == AuditEntity.PLAN_VERSION && it.event == "plan_version_obsolete" })
    }

    @Test
    fun `odbacivanje okvirnog ciklusa pravi potvrdjenu reviziju makrociklusa bez njega`() {
        assertEquals(CycleActionResult.Applied(), discard(2))

        assertEquals(CycleStatus.DISCARDED, cycle(2).status)
        assertNull(cycle(2).planMarker)
        assertEquals(CycleStatus.PROPOSED, cycle(1).status)
        val revisions = runBlocking { db.macrocycleDao().revisionsOf(macroId) }
        assertEquals(2, revisions.size)
        val revision = revisions.last()
        assertEquals(DecisionStatus.CONFIRMED, revision.status)
        assertEquals(ReasonCode.USER_CHOICE, revision.reasonCode)
        assertEquals(ChangeSource.USER, revision.source)
        assertEquals(listOf(1, 2), decodePlannedCycles(revision.plannedCyclesJson).map { it.ordinal })
        val macro = runBlocking { checkNotNull(db.macrocycleDao().macrocycle(macroId)) }
        assertEquals(revision.id, macro.currentRevisionId)
        assertEquals(cycle(1).plannedEndDate, macro.plannedEndDate)
        val primary = transitions().single()
        assertEquals("discard:cycle:${cycleIds[2]}:v1", primary.idempotencyKey)
        assertEquals(AuditEntity.MACROCYCLE_REVISION, primary.entityType)
        val events = audit().map { it.entityType to it.event }
        assertTrue(AuditEntity.CYCLE to "cycle_discarded" in events)
        assertTrue(AuditEntity.MACROCYCLE to "macrocycle_revision_applied" in events)
    }

    @Test
    fun `odbacivanje prvog okvirnog ciklusa odbacuje i sve posle njega`() {
        assertEquals(CycleActionResult.Applied(), discard(1))

        assertEquals(CycleStatus.DISCARDED, cycle(1).status)
        assertEquals(CycleStatus.DISCARDED, cycle(2).status)
        assertEquals(CycleStatus.TRAINING, cycle(0).status)
        val timeline = runBlocking { MacrocycleTimelineRepository(db).observe().first() }
        assertEquals(listOf(1), timeline?.cycles?.map { it.cycle.sequenceNo })
        assertEquals(listOf(1), timeline?.cycles?.map { it.planned?.ordinal })
        assertEquals(2, audit().count { it.event == "cycle_discarded" })
    }

    @Test
    fun `dupli tap odbacivanja ne pravi drugu reviziju`() {
        val version = cycle(2).version
        discard(2, version)
        assertEquals(CycleActionResult.Applied(), discard(2, version))

        assertEquals(2, runBlocking { db.macrocycleDao().revisionsOf(macroId) }.size)
        assertEquals(1, transitions().size)
    }

    @Test
    fun `ciklus u toku i prvi ciklus se ne odbacuju`() {
        assertTrue(discard(0) is CycleActionResult.NotAllowed)

        assertEquals(CycleStatus.TRAINING, cycle(0).status)
        assertEquals(1, runBlocking { db.macrocycleDao().revisionsOf(macroId) }.size)
        assertEquals(0, transitions().size)
    }

    @Test
    fun `otvoren predlog revizije makrociklusa postaje obsolete`() {
        val open =
            runBlocking {
                db.macrocycleDao().insertMacrocycleRevision(
                    MacrocycleFixtures.revision(macroId, ruleId, 2, DecisionStatus.PROPOSED),
                )
            }

        assertEquals(CycleActionResult.Applied(), discard(2))

        val revisions = runBlocking { db.macrocycleDao().revisionsOf(macroId) }
        assertEquals(DecisionStatus.OBSOLETE, revisions.first { it.id == open }.status)
        assertEquals(DecisionStatus.CONFIRMED, revisions.last().status)
        assertNull(runBlocking { db.macrocycleDao().openRevision(macroId) })
    }

    @Test
    fun `zastarela verzija odbacivanja ne menja nista`() {
        assertEquals(CycleActionResult.Stale, discard(2, version = 9))

        assertEquals(CycleStatus.PROPOSED, cycle(2).status)
        assertEquals(1, runBlocking { db.macrocycleDao().revisionsOf(macroId) }.size)
    }
}
