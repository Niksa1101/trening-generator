package dev.trening.data.repo

import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.PlanAdjustmentEntity
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.AdjustmentScope
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.WeekKind
import dev.trening.engine.recovery.ReactiveRecoveryPlan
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

/**
 * T076, AT10: istorija od tri uporediva treninga u kojoj su dva loše podneta daje predlog reaktivnog rasterećenja
 * (ili pauze), koji se potvrđuje jednim korakom ili odbija bez promene plana.
 *
 * Plan je parity plan `cycle-letnji-normal-default-small`: nedelja 1 počinje 2026-11-23, 5 trening dana nedeljno
 * (pon, uto, čet, pet, sub), nedelja 3 počinje 2026-12-07.
 */
@RunWith(RobolectricTestRunner::class)
class ReactiveDeloadTest {
    private lateinit var db: TreningDatabase
    private lateinit var w: RevisionWorld
    private lateinit var reactive: ReactiveDeloadRepository
    private val plans get() = db.planDao()
    private val sessions get() = db.sessionDao()
    private val injury get() = db.injuryDao()

    private val week1 = listOf("2026-11-23", "2026-11-24", "2026-11-26", "2026-11-27", "2026-11-28")
    private val week2 = listOf("2026-11-30", "2026-12-01", "2026-12-03", "2026-12-04", "2026-12-05")
    private val explainer = ReactiveExplainer { plan: ReactiveRecoveryPlan -> "objašnjenje ${plan.type.code}" }

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        w = RevisionWorld(db)
        reactive = ReactiveDeloadRepository(db, w.repo, CheckInRepository(db), explainer)
    }

    @After
    fun tearDown() = db.close()

    /** Završen trening sa session RPE; [rpe] 9+ je loše podnet (F16.3). */
    private fun finished(
        date: String,
        rpe: Int,
    ): Long {
        val id = w.session(date, SessionStatus.COMPLETED)
        runBlocking {
            val session = checkNotNull(sessions.session(id))
            check(sessions.savePostWorkout(id, session.version, rpe, null, w.now) == 1)
        }
        return id
    }

    private fun history(
        weekOne: Boolean = true,
        week2Rpe: List<Int> = listOf(6, 6, 6, 9, 9),
    ) {
        if (weekOne) week1.forEach { finished(it, 6) }
        week2.zip(week2Rpe).forEach { (date, rpe) -> finished(date, rpe) }
    }

    private fun evaluate(
        date: String = "2026-12-05",
        today: String = date,
    ): ReactiveResult = runBlocking { reactive.evaluate(LocalDate.parse(date), LocalDate.parse(today), w.now) }

    private fun proposed(result: ReactiveResult): ReactiveResult.Proposed {
        assertTrue("očekivan predlog, dobijeno $result", result is ReactiveResult.Proposed)
        return result as ReactiveResult.Proposed
    }

    @Test
    fun `AT10 dve od tri lose podnete sesije daju predlog rasterecenja sa razlogom`() {
        history()
        val result = proposed(evaluate())

        assertFalse(result.pause)
        runBlocking {
            val version = checkNotNull(plans.planVersion(result.planVersionId))
            assertEquals(DecisionStatus.PROPOSED, version.status)
            assertEquals(ReasonCode.REACTIVE_DELOAD, version.reasonCode)
            assertEquals(ChangeSource.ENGINE, version.source)
            assertEquals(LocalDate.parse("2026-12-06"), version.effectiveFrom)
            assertTrue(checkNotNull(version.explanation).startsWith("objašnjenje"))
            // plan se ne menja dok se ne potvrdi
            assertEquals(w.baselineId, plans.currentPlanDay(w.cycle, LocalDate.parse("2026-12-08"))?.planVersionId)

            val phase = checkNotNull(injury.openRecoveryPhase(w.cycle))
            assertEquals(RecoveryPhaseType.REACTIVE_DELOAD, phase.type)
            assertEquals(RecoveryStatus.PROPOSED, phase.status)
            assertEquals(version.id, phase.planVersionId)
            assertEquals(LocalDate.parse("2026-12-07"), phase.plannedStartDate)
            assertEquals(LocalDate.parse("2026-12-13"), phase.plannedEndDate)
            // šablon se pauzira na nedelji 4 i nastavlja ponavljanjem tolerisane nedelje 1 (šablon 2)
            assertEquals(4, phase.pausedTemplateWeek)
            assertEquals(2, phase.resumeTemplateWeek)
            assertTrue(phase.reasonsJson.contains("2026-12-05"))
            assertFalse(phase.reasonsJson.contains("2026-12-03\"],\"poor\":[\"2026-12-03"))
        }
    }

    @Test
    fun `AT10 predlog se vidi na Danas kao potvrda promene sa otvorenom revizijom`() {
        history()
        val result = proposed(evaluate())

        val state = runBlocking { TodayReader(db).read(LocalDate.parse("2026-12-06"), BackupFacts()) }

        assertEquals(result.planVersionId, state.view.openPlanVersionId)
        assertTrue(state.snapshot.openProposals.any { it.kind == "recovery_phase" })
        assertTrue(state.snapshot.openProposals.any { it.kind == "plan_version" })
        val action =
            dev.trening.engine.today
                .resolveNextAction(state.snapshot, LocalDate.parse("2026-12-06"))
        assertEquals(dev.trening.engine.today.NextActionKind.CONFIRM_PROPOSAL, action.kind)
    }

    @Test
    fun `potvrda dodaje nedelje deloada, pomera plan i pauzira sablon`() {
        history()
        val result = proposed(evaluate())
        val version = runBlocking { checkNotNull(plans.planVersion(result.planVersionId)) }

        val decision = runBlocking { w.repo.confirm(version.id, version.version, w.now, LocalDate.parse("2026-12-05")) }

        assertTrue(decision is dev.trening.data.revision.RevisionDecision.Applied)
        runBlocking {
            val weeks = plans.currentPlanWeeks(w.cycle).associateBy { it.weekIndex }
            assertEquals(WeekKind.REAKTIVNI_DELOAD, weeks.getValue(3).weekKind)
            assertEquals(LocalDate.parse("2026-12-07"), weeks.getValue(3).startDate)
            assertNotNull(weeks.getValue(3).recoveryPhaseId)
            assertEquals(WeekKind.TRENING, weeks.getValue(4).weekKind)
            assertEquals(2, weeks.getValue(4).templateWeek)
            assertEquals(4, weeks.getValue(5).templateWeek)
            assertEquals(WeekKind.RETEST, weeks.getValue(11).weekKind)
            assertEquals(LocalDate.parse("2027-02-07"), checkNotNull(db.cycleDao().cycle(w.cycle)).plannedEndDate)

            val phase = checkNotNull(injury.recoveryPhase(checkNotNull(weeks.getValue(3).recoveryPhaseId)))
            assertEquals(RecoveryStatus.SCHEDULED, phase.status)
            assertEquals(version.id, phase.planVersionId)
            // deload je lakši od baseline nedelje 3 i nikad teži
            val deload = plans.currentWeekDays(w.cycle, 3).map { plans.planDayTree(it.id)!! }
            val baseline = w.baseline.days.filter { it.weekIndex == 3 }
            assertEquals(baseline.size, deload.size)
            assertTrue(
                deload.sumOf { tree -> tree.blocks.sumOf { block -> block.block.sets ?: 0 } } <=
                    baseline.sumOf { day -> day.blocks.sumOf { it.sets ?: 0 } },
            )
            // prošli dani se ne diraju
            assertEquals(w.baselineId, plans.currentPlanDay(w.cycle, LocalDate.parse("2026-12-05"))?.planVersionId)
        }
    }

    @Test
    fun `odbijanje ostavlja plan i isti dokaz se ne predlaze ponovo`() {
        history()
        val result = proposed(evaluate())
        val version = runBlocking { checkNotNull(plans.planVersion(result.planVersionId)) }

        val decision = runBlocking { w.repo.reject(version.id, version.version, w.now, LocalDate.parse("2026-12-05")) }

        assertTrue(decision is dev.trening.data.revision.RevisionDecision.Applied)
        runBlocking {
            assertEquals(DecisionStatus.REJECTED, plans.planVersion(version.id)?.status)
            assertEquals(w.baselineId, plans.currentPlanDay(w.cycle, LocalDate.parse("2026-12-08"))?.planVersionId)
            assertEquals(RecoveryStatus.REJECTED, injury.recoveryPhasesForCycle(w.cycle).single().status)
        }
        assertEquals(ReactiveResult.NoTrigger, evaluate())
        // jedan lakši trening ne vraća veliki volumen sam: plan je i dalje baseline, bez novog predloga
        finished("2026-12-07", 5)
        assertEquals(ReactiveResult.NoTrigger, evaluate("2026-12-07"))
        runBlocking { assertNull(plans.openProposal(w.cycle)) }
    }

    @Test
    fun `bez tolerisane nedelje predlog je pauza od nedelju dana`() {
        history(weekOne = false)
        val result = proposed(evaluate())

        assertTrue(result.pause)
        runBlocking {
            val phase = checkNotNull(injury.openRecoveryPhase(w.cycle))
            assertEquals(RecoveryPhaseType.PAUSE, phase.type)
            assertEquals(4, phase.pausedTemplateWeek)
            assertEquals(4, phase.resumeTemplateWeek)
            val version = checkNotNull(plans.planVersion(result.planVersionId))
            assertEquals(ReasonCode.PAUSE_ENTRY, version.reasonCode)
            val decision = w.repo.confirm(version.id, version.version, w.now, LocalDate.parse("2026-12-05"))
            assertTrue(decision is dev.trening.data.revision.RevisionDecision.Applied)
            val weeks = plans.currentPlanWeeks(w.cycle).associateBy { it.weekIndex }
            assertEquals(WeekKind.PAUZA, weeks.getValue(3).weekKind)
            assertEquals(4, weeks.getValue(4).templateWeek)
            assertTrue(plans.currentWeekDays(w.cycle, 3).all { it.dayType == dev.trening.engine.model.DayType.ODMOR })
        }
    }

    @Test
    fun `ponovljena procena ne pravi drugi predlog dok prvi ceka`() {
        history()
        proposed(evaluate())

        assertEquals(ReactiveResult.NotProposed(NotProposedReason.OPEN_PROPOSAL), evaluate())
        runBlocking {
            assertEquals(1, injury.recoveryPhasesForCycle(w.cycle).size)
            assertEquals(2, plans.planVersionsOfCycle(w.cycle).size)
        }
    }

    @Test
    fun `jedna losa sesija ili nedovoljno sesija ne trazi rasterecenje`() {
        history(week2Rpe = listOf(6, 6, 6, 6, 9))
        assertEquals(ReactiveResult.NoTrigger, evaluate())
        runBlocking { assertTrue(injury.recoveryPhasesForCycle(w.cycle).isEmpty()) }
    }

    @Test
    fun `sesije bez unosa posle treninga nisu dokaz problema`() {
        week2.forEach { w.session(it, SessionStatus.COMPLETED) }

        assertEquals(ReactiveResult.NoTrigger, evaluate())
    }

    @Test
    fun `namerno smanjene sesije se ne racunaju kao neuspeh`() {
        history()
        runBlocking {
            for (date in listOf("2026-12-04", "2026-12-05")) {
                val session = checkNotNull(sessions.sessionOn(LocalDate.parse(date)))
                sessions.insertPlanAdjustment(
                    PlanAdjustmentEntity(
                        sessionId = session.id,
                        scope = AdjustmentScope.SESSION,
                        action = AdjustmentAction.REDUCE_SETS,
                        reasonCode = ReasonCode.USER_REDUCE,
                        source = ChangeSource.USER,
                        createdAt = w.now,
                    ),
                )
            }
        }

        assertEquals(ReactiveResult.NoTrigger, evaluate())
    }

    @Test
    fun `kad je sledeca nedelja vec deload nema predloga i nema zaostalih redova`() {
        // dani nedelje 6 (28. dec) i 3. jan: sledeća nedelja posle njih je deload nedelje 7
        val dates = listOf("2026-12-28", "2026-12-29", "2026-12-31", "2027-01-01", "2027-01-02")
        dates.zip(listOf(6, 6, 6, 9, 9)).forEach { (date, rpe) -> finished(date, rpe) }

        val result = evaluate("2027-01-02")

        assertEquals(ReactiveResult.NotProposed(NotProposedReason.ALREADY_RECOVERING), result)
        runBlocking {
            assertTrue(injury.recoveryPhasesForCycle(w.cycle).isEmpty())
            assertEquals(1, plans.planVersionsOfCycle(w.cycle).size)
        }
    }

    @Test
    fun `bez aktivnog ciklusa nema predloga`() {
        val other = TestDatabases.inMemory()
        try {
            val repo = ReactiveDeloadRepository(other, w.repo, CheckInRepository(other), explainer)
            val result =
                runBlocking { repo.evaluate(LocalDate.parse("2026-12-05"), LocalDate.parse("2026-12-05"), w.now) }

            assertEquals(ReactiveResult.NotProposed(NotProposedReason.NO_PLAN), result)
        } finally {
            other.close()
        }
    }
}
