package dev.trening.data.repo

import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.revision.ProposeResult
import dev.trening.data.revision.RevisionCause
import dev.trening.data.revision.RevisionDiff
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.Dose
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.PlanVersionKind
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.Scope
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TestCode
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

@RunWith(RobolectricTestRunner::class)
class PlanRevisionProposeTest {
    private lateinit var db: TreningDatabase
    private lateinit var w: RevisionWorld
    private val plans get() = db.planDao()

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        w = RevisionWorld(db)
    }

    @After
    fun tearDown() = db.close()

    private fun propose(draft: dev.trening.data.revision.RevisionDraft = w.draft()): ProposeResult.Proposed =
        runBlocking { w.repo.propose(draft, w.now, w.today) } as ProposeResult.Proposed

    @Test
    fun `predlog upisuje novu verziju sa danima od effective_from i bez markera`() =
        runBlocking {
            val result = propose()
            assertTrue(result.created)
            assertEquals(DecisionStatus.PROPOSED, result.status)
            assertEquals(w.today, result.effectiveFrom)

            val version = checkNotNull(plans.planVersion(result.planVersionId))
            assertEquals(2, version.revisionNo)
            assertEquals(PlanVersionKind.REVISION, version.kind)
            assertEquals(DecisionStatus.PROPOSED, version.status)
            assertEquals(1, version.openMarker)
            assertEquals(2, version.basedOnVersion)
            assertEquals(w.baselineId, version.parentVersionId)
            assertEquals(w.ruleConfig, version.ruleConfigId)
            assertEquals("a".repeat(64), version.inputsHash)
            assertEquals(64, version.outputHash.length)
            assertEquals("""{"x":1}""", version.inputsJson)

            val days = plans.daysOfVersion(version.id)
            // 2026-12-01 .. 2027-01-24
            assertEquals(55, days.size)
            assertEquals(w.today, days.first().date)
            assertTrue(days.all { it.currentMarker == null })
            assertTrue(plans.planWeeks(version.id).isNotEmpty())
            // Stari plan se ne dira dok se ne potvrdi.
            assertEquals(
                63,
                plans.currentPlanDays(w.cycle, LocalDate.parse("2026-11-01"), LocalDate.parse("2027-12-31")).size,
            )
            assertTrue(
                plans.currentPlanDays(w.cycle, w.today, LocalDate.parse("2027-12-31")).all {
                    it.planVersionId ==
                        w.baselineId
                },
            )
        }

    @Test
    fun `sazetak razlike ima dane serije i kraj ciklusa`() =
        runBlocking {
            val draft = w.draft(plan = w.revised(endDate = "2027-01-31"))
            val version = checkNotNull(plans.planVersion(propose(draft).planVersionId))
            val diff = checkNotNull(RevisionDiff.parse(version.diffSummaryJson))
            assertEquals("2026-12-01", diff.from)
            assertTrue(diff.daysChanged > 0)
            assertTrue(diff.setsAfter < diff.setsBefore)
            assertEquals("2027-01-24", diff.endBefore)
            assertEquals("2027-01-31", diff.endAfter)
            assertEquals(mapOf("sets" to "1"), diff.reasonArgs)
            assertTrue(diff.families.isNotEmpty())
        }

    @Test
    fun `isti predlog dvaput daje jednu reviziju`() =
        runBlocking {
            val first = propose()
            val again = propose()
            assertTrue(first.created)
            assertFalse(again.created)
            assertEquals(first.planVersionId, again.planVersionId)
            assertEquals(2, plans.planVersionsOfCycle(w.cycle).size)
            assertEquals(1, db.auditDao().stateTransitionsFor(AuditEntity.PLAN_VERSION, first.planVersionId).size)
        }

    @Test
    fun `nov predlog zamenjuje prethodni otvoren koji postaje obsolete`() =
        runBlocking {
            val first = propose()
            val second = propose(w.draft(inputsHash = "b".repeat(64)))
            val old = checkNotNull(plans.planVersion(first.planVersionId))
            assertEquals(DecisionStatus.OBSOLETE, old.status)
            assertNull(old.openMarker)
            assertEquals(second.planVersionId, plans.openProposal(w.cycle)?.id)
            assertEquals(3, checkNotNull(plans.planVersion(second.planVersionId)).revisionNo)
        }

    @Test
    fun `zastarela osnova ne upisuje nista`() =
        runBlocking {
            val result = w.repo.propose(w.draft(basedOn = 1), w.now, w.today)
            assertEquals(ProposeResult.Stale, result)
            assertEquals(1, plans.planVersionsOfCycle(w.cycle).size)
        }

    @Test
    fun `plan bez dana od effective_from nema sta da se menja`() =
        runBlocking {
            val past = w.baseline.copy(days = w.baseline.days.filter { it.date < "2026-12-01" })
            assertEquals(ProposeResult.NothingToRevise, w.repo.propose(w.draft(plan = past), w.now, w.today))
            assertEquals(1, plans.planVersionsOfCycle(w.cycle).size)
        }

    @Test
    fun `trening u toku danas pomera effective_from na sutra`() =
        runBlocking {
            w.session("2026-12-01", SessionStatus.IN_PROGRESS, setLog = false)
            val result = propose()
            assertEquals(LocalDate.parse("2026-12-02"), result.effectiveFrom)
            val days = plans.daysOfVersion(result.planVersionId)
            assertEquals(LocalDate.parse("2026-12-02"), days.first().date)
        }

    @Test
    fun `zavrsen i preskocen dan u buducnosti pomeraju effective_from iza poslednjeg`() =
        runBlocking {
            w.session("2026-12-03", SessionStatus.COMPLETED)
            w.session("2026-12-05", SessionStatus.SKIPPED)
            assertEquals(LocalDate.parse("2026-12-06"), propose().effectiveFrom)
        }

    @Test
    fun `neodradjena sesija sa preskocenom serijom se ne zamenjuje`() =
        runBlocking {
            w.session("2026-12-01", SessionStatus.PLANNED, setLog = true)
            assertEquals(LocalDate.parse("2026-12-02"), propose().effectiveFrom)
        }

    @Test
    fun `ciklus koji nije u toku ili nema baseline nije za reviziju`() =
        runBlocking {
            db.cycleDao().updateCycleState(w.cycle, 2, dev.trening.engine.model.CycleStatus.COMPLETED, null, 1)
            val completed = w.repo.propose(w.draft(basedOn = 3), w.now, w.today)
            assertEquals(ProposeResult.NotRevisable(ReasonCode.TRANSITION_NOT_ALLOWED), completed)
        }

    @Test
    fun `uzroci se vezuju za predlog a training max ulazi u plan_version_training_max`() =
        runBlocking {
            val decision = w.phaseDecision()
            val recovery = w.recoveryPhase()
            val tm = w.trainingMax()
            val result =
                propose(
                    w.draft(
                        causes = listOf(RevisionCause.Phase(decision), RevisionCause.Recovery(recovery)),
                        trainingMaxes = mapOf(TestCode.Z to tm),
                    ),
                )
            assertEquals(result.planVersionId, db.injuryDao().phaseDecision(decision)?.planVersionId)
            assertEquals(result.planVersionId, db.injuryDao().recoveryPhase(recovery)?.planVersionId)
            val rows = plans.trainingMaxesOfVersion(result.planVersionId)
            assertEquals(listOf(TestCode.Z), rows.map { it.baseCode })
            assertEquals(tm, rows.single().trainingMaxRevisionId)
            // Stavke sa bazom Z dobijaju reviziju TM-a.
            val items = plans.dayTreesOfVersion(result.planVersionId).flatMap { d -> d.blocks.flatMap { it.items } }
            assertTrue(items.filter { it.baseCode == TestCode.Z }.all { it.trainingMaxRevisionId == tm })
            assertTrue(items.any { it.baseCode == TestCode.Z })
        }

    @Test
    fun `zamena predloga zadrzava uzrok koji nov predlog ponovo koristi`() =
        runBlocking {
            val decision = w.phaseDecision()
            val other = w.recoveryPhase()
            propose(w.draft(causes = listOf(RevisionCause.Phase(decision), RevisionCause.Recovery(other))))
            propose(w.draft(inputsHash = "c".repeat(64), causes = listOf(RevisionCause.Phase(decision))))
            assertEquals(DecisionStatus.PROPOSED, db.injuryDao().phaseDecision(decision)?.status)
            assertEquals(
                dev.trening.engine.model.RecoveryStatus.CANCELLED,
                db.injuryDao().recoveryPhase(other)?.status,
            )
        }

    @Test
    fun `izmene pipeline-a postaju plan_adjustment sazetak sa ciljem`() =
        runBlocking {
            val modification =
                Modification(
                    seq = 1,
                    stage = PipelineStage.RECOVERY,
                    reason = ReasonCode.PLANNED_DELOAD,
                    source = RuleRef("v1", "deload.sets"),
                    target = ItemRef(date = LocalDate.parse("2026-12-03"), blockIndex = 0, itemIndex = 0),
                    before = Dose(sets = 3),
                    after = Dose(sets = 2),
                    scope = Scope.WEEK,
                    requiresConfirmation = true,
                    action = AdjustmentAction.REDUCE_SETS,
                )
            val past = modification.copy(seq = 2, target = ItemRef(date = LocalDate.parse("2026-11-24")))
            val weekLevel = modification.copy(seq = 3, target = ItemRef(weekIndex = 2))
            val result = propose(w.draft(modifications = listOf(modification, past, weekLevel)))
            val rows = db.sessionDao().adjustmentsOfVersion(result.planVersionId)
            assertEquals(2, rows.size)
            val day = rows.first { it.planDayId != null }
            assertEquals(LocalDate.parse("2026-12-03"), plans.planDay(checkNotNull(day.planDayId))?.date)
            assertNotNull(day.planItemId)
            assertNull(rows.first { it.planDayId == null }.planItemId)
        }

    @Test
    fun `predlog upisuje state_transition i audit`() =
        runBlocking {
            val first = propose()
            val second = propose(w.draft(inputsHash = "d".repeat(64)))
            val transitions = db.auditDao().stateTransitionsFor(AuditEntity.PLAN_VERSION, second.planVersionId)
            assertEquals(CommandStatus.APPLIED, transitions.single().status)
            val audit = db.auditDao().auditLogForTransition(transitions.single().id)
            assertEquals(
                listOf("plan_version_proposed", "plan_version_superseded"),
                audit.map { it.event },
            )
            assertEquals(first.planVersionId, audit[1].entityId)
        }
}
