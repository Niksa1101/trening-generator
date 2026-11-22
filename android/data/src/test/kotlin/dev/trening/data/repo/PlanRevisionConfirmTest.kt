package dev.trening.data.repo

import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.revision.ProposeResult
import dev.trening.data.revision.RevisionCause
import dev.trening.data.revision.RevisionDecision
import dev.trening.data.revision.RevisionPreviewState
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TestCode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class PlanRevisionConfirmTest {
    private lateinit var db: TreningDatabase
    private lateinit var w: RevisionWorld
    private val plans get() = db.planDao()
    private val sessions get() = db.sessionDao()
    private val farEnd = LocalDate.parse("2027-12-31")
    private val start = LocalDate.parse("2026-11-01")

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        w = RevisionWorld(db)
    }

    @After
    fun tearDown() = db.close()

    private fun propose(draft: dev.trening.data.revision.RevisionDraft = w.draft()): ProposeResult.Proposed =
        runBlocking { w.repo.propose(draft, w.now, w.today) } as ProposeResult.Proposed

    private fun confirm(
        id: Long,
        version: Int = 1,
    ): RevisionDecision = runBlocking { w.repo.confirm(id, version, w.now, w.today) }

    private suspend fun currentDays() = plans.currentPlanDays(w.cycle, start, farEnd)

    @Test
    fun `potvrda zamenjuje buduce dane a prosle ostavlja`() =
        runBlocking {
            val before = currentDays().associateBy { it.date }
            val proposal = propose()
            assertEquals(
                RevisionDecision.Applied(proposal.planVersionId, DecisionStatus.CONFIRMED),
                confirm(proposal.planVersionId),
            )

            val after = currentDays()
            assertEquals(63, after.size)
            assertEquals(63, after.map { it.date }.toSet().size)
            for (day in after) {
                if (day.date < w.today) {
                    assertEquals("prošli dan ${day.date}", before.getValue(day.date), day)
                } else {
                    assertEquals(proposal.planVersionId, day.planVersionId)
                }
            }
            val superseded = plans.daysOfVersion(w.baselineId).filter { it.date >= w.today }
            assertEquals(55, superseded.size)
            assertTrue(
                superseded.all { it.currentMarker == null && it.supersededByVersionId == proposal.planVersionId },
            )
            assertTrue(superseded.all { it.supersededAt == w.now })

            val version = checkNotNull(plans.planVersion(proposal.planVersionId))
            assertEquals(DecisionStatus.CONFIRMED, version.status)
            assertNull(version.openMarker)
            assertEquals(ChangeSource.USER, version.decidedBy)
            assertEquals(w.now, version.decidedAt)
            assertEquals(2, version.version)
        }

    @Test
    fun `potvrda podize verziju ciklusa i upisuje kraj i trenutnu reviziju`() =
        runBlocking {
            val proposal = propose(w.draft(plan = w.revised(endDate = "2027-01-31")))
            confirm(proposal.planVersionId)
            val cycle = checkNotNull(db.cycleDao().cycle(w.cycle))
            assertEquals(3, cycle.version)
            assertEquals(proposal.planVersionId, cycle.currentPlanVersionId)
            assertEquals(LocalDate.parse("2027-01-31"), cycle.plannedEndDate)
            // Kraj ciklusa se pomerio za 7 dana, pa i planirani kraj makrociklusa.
            val macrocycle = checkNotNull(db.macrocycleDao().macrocycle(w.macrocycle))
            assertEquals(LocalDate.parse("2027-01-31"), macrocycle.plannedEndDate)
            assertEquals(2, macrocycle.version)
        }

    @Test
    fun `neodradjene sesije gube snapshot a check-in ostaje`() =
        runBlocking {
            val ready = w.session("2026-12-03", SessionStatus.READY, checkIn = true)
            val adjusted = w.session("2026-12-04", SessionStatus.ADJUSTED)
            val planned = w.session("2026-12-05", SessionStatus.PLANNED)
            val proposal = propose()
            confirm(proposal.planVersionId)

            for (id in listOf(ready, adjusted, planned)) {
                val session = checkNotNull(sessions.session(id))
                assertEquals(SessionStatus.PLANNED, session.status)
                assertNull(sessions.snapshotDay(id))
                assertNull(session.readinessStatus)
                assertNull(session.engineVersion)
                val day = checkNotNull(plans.planDay(session.planDayId))
                assertEquals(proposal.planVersionId, day.planVersionId)
                assertEquals(session.localDate, day.date)
                assertEquals(1, day.currentMarker)
            }
            assertNotNull(checkNotNull(sessions.session(ready)).readinessLogId)
            assertEquals(2, checkNotNull(sessions.session(ready)).version)
        }

    @Test
    fun `zapoceto i cekirano se ne menja a sa sesijom u toku danas pocetak je sutra`() =
        runBlocking {
            val inProgress = w.session("2026-12-01", SessionStatus.IN_PROGRESS, setLog = true)
            val snapshotBefore = checkNotNull(sessions.snapshotOfSession(inProgress))
            val logsBefore = sessions.setLogsOfSession(inProgress)
            val todayBefore = checkNotNull(plans.currentPlanDay(w.cycle, w.today))

            val proposal = propose()
            assertEquals(LocalDate.parse("2026-12-02"), proposal.effectiveFrom)
            confirm(proposal.planVersionId)

            assertEquals(todayBefore, plans.currentPlanDay(w.cycle, w.today))
            assertEquals(snapshotBefore, sessions.snapshotOfSession(inProgress))
            assertEquals(logsBefore, sessions.setLogsOfSession(inProgress))
            assertEquals(SessionStatus.IN_PROGRESS, checkNotNull(sessions.session(inProgress)).status)
            assertEquals(
                proposal.planVersionId,
                plans.currentPlanDay(w.cycle, LocalDate.parse("2026-12-02"))?.planVersionId,
            )
        }

    @Test
    fun `uzroci se potvrdjuju u istoj transakciji`() =
        runBlocking {
            val decision = w.phaseDecision()
            val recovery = w.recoveryPhase()
            val tm = w.trainingMax()
            val proposal =
                propose(
                    w.draft(
                        causes = listOf(RevisionCause.Phase(decision), RevisionCause.Recovery(recovery)),
                        trainingMaxes = mapOf(TestCode.Z to tm),
                    ),
                )
            confirm(proposal.planVersionId)

            val phase = checkNotNull(db.injuryDao().phaseDecision(decision))
            assertEquals(DecisionStatus.CONFIRMED, phase.status)
            assertNull(phase.openMarker)
            assertEquals(w.today, phase.effectiveFrom)
            assertEquals(proposal.planVersionId, phase.planVersionId)
            assertEquals(ChangeSource.USER, phase.decidedBy)
            val phaseRecovery = checkNotNull(db.injuryDao().recoveryPhase(recovery))
            assertEquals(RecoveryStatus.SCHEDULED, phaseRecovery.status)
            assertNull(phaseRecovery.openMarker)
            val revision = checkNotNull(db.testDao().trainingMaxRevision(tm))
            assertEquals(DecisionStatus.CONFIRMED, revision.status)
            assertNull(revision.openMarker)
            // Stari TM redovi i baseline ostaju: nijedan potvrđen TM nije obrisan.
            assertNotNull(db.testDao().currentTrainingMax(TestCode.Z, w.today))
        }

    @Test
    fun `audit i state_transition se pisu u istoj transakciji`() =
        runBlocking {
            val decision = w.phaseDecision()
            w.session("2026-12-03", SessionStatus.READY)
            val proposal = propose(w.draft(causes = listOf(RevisionCause.Phase(decision))))
            confirm(proposal.planVersionId)

            val key = "confirm:plan_version:${proposal.planVersionId}:v1"
            val stored = checkNotNull(db.auditDao().stateTransitionByKey(key))
            assertEquals(CommandStatus.APPLIED, stored.status)
            assertEquals("confirmed", stored.toState)
            val events = db.auditDao().auditLogForTransition(stored.id).map { it.entityType to it.event }
            assertTrue(events.contains(AuditEntity.PLAN_VERSION to "plan_version_confirm"))
            assertTrue(events.contains(AuditEntity.CYCLE to "cycle_plan_revised"))
            assertTrue(events.contains(AuditEntity.SESSION to "session_plan_replaced"))
            assertTrue(events.contains(AuditEntity.PHASE_DECISION to "phase_decision_confirmed"))
        }

    @Test
    fun `greska usred potvrde ostavlja stari plan netaknut`() =
        runBlocking {
            val decision = w.phaseDecision()
            val ready = w.session("2026-12-03", SessionStatus.READY, checkIn = true)
            val proposal = propose(w.draft(causes = listOf(RevisionCause.Phase(decision))))
            val daysBefore = currentDays()
            val cycleBefore = checkNotNull(db.cycleDao().cycle(w.cycle))
            val sessionBefore = checkNotNull(sessions.session(ready))
            val snapshotBefore = checkNotNull(sessions.snapshotOfSession(ready))

            // Greška na poslednjem koraku (uzrok), posle upisa na ciklus, dane i sesije.
            val sql = db.openHelper.writableDatabase
            sql.execSQL("CREATE TRIGGER boom BEFORE UPDATE ON phase_decision BEGIN SELECT RAISE(ABORT, 'boom'); END")
            assertThrows(Exception::class.java) { confirm(proposal.planVersionId) }

            assertEquals(daysBefore, currentDays())
            assertEquals(cycleBefore, db.cycleDao().cycle(w.cycle))
            assertEquals(sessionBefore, sessions.session(ready))
            assertEquals(snapshotBefore, sessions.snapshotOfSession(ready))
            assertEquals(DecisionStatus.PROPOSED, plans.planVersion(proposal.planVersionId)?.status)
            assertEquals(1, plans.planVersion(proposal.planVersionId)?.openMarker)
            assertEquals(DecisionStatus.PROPOSED, db.injuryDao().phaseDecision(decision)?.status)
            assertNull(db.auditDao().stateTransitionByKey("confirm:plan_version:${proposal.planVersionId}:v1"))

            // Posle otklanjanja greške isti ključ može da se ponovi.
            sql.execSQL("DROP TRIGGER boom")
            assertEquals(
                RevisionDecision.Applied(proposal.planVersionId, DecisionStatus.CONFIRMED),
                confirm(proposal.planVersionId),
            )
        }

    @Test
    fun `dupla potvrda je idempotentna`() =
        runBlocking {
            val proposal = propose()
            val first = confirm(proposal.planVersionId)
            val cycleAfter = checkNotNull(db.cycleDao().cycle(w.cycle))
            val daysAfter = currentDays()
            val second = confirm(proposal.planVersionId)
            assertEquals(first, second)
            assertEquals(cycleAfter, db.cycleDao().cycle(w.cycle))
            assertEquals(daysAfter, currentDays())
            assertEquals(2, db.auditDao().stateTransitionsFor(AuditEntity.PLAN_VERSION, proposal.planVersionId).size)
        }

    @Test
    fun `potvrda vec potvrdjene verzije sa novim ključem nije dozvoljena`() =
        runBlocking {
            val proposal = propose()
            confirm(proposal.planVersionId)
            val again = confirm(proposal.planVersionId, version = 2)
            assertEquals(RevisionDecision.NotAllowed(ReasonCode.TRANSITION_NOT_ALLOWED), again)
        }

    @Test
    fun `zastarela osnova ciklusa daje rejected_stale i obsolete predlog`() =
        runBlocking {
            val decision = w.phaseDecision()
            val proposal = propose(w.draft(causes = listOf(RevisionCause.Phase(decision))))
            val daysBefore = currentDays()
            // Ciklus se promenio posle računanja predloga.
            check(db.cycleDao().bumpVersion(w.cycle, 2) == 1)

            assertEquals(RevisionDecision.Stale, confirm(proposal.planVersionId))
            val version = checkNotNull(plans.planVersion(proposal.planVersionId))
            assertEquals(DecisionStatus.OBSOLETE, version.status)
            assertNull(version.openMarker)
            assertEquals(DecisionStatus.OBSOLETE, db.injuryDao().phaseDecision(decision)?.status)
            assertEquals(daysBefore, currentDays())
            assertEquals(3, db.cycleDao().cycle(w.cycle)?.version)
            val stored =
                checkNotNull(db.auditDao().stateTransitionByKey("confirm:plan_version:${proposal.planVersionId}:v1"))
            assertEquals(CommandStatus.REJECTED_STALE, stored.status)
            // Ponovljen poziv vraća isti ishod bez novog upisa.
            assertEquals(RevisionDecision.Stale, confirm(proposal.planVersionId))
            assertEquals(
                1,
                db.auditDao().stateTransitionsFor(AuditEntity.PLAN_VERSION, proposal.planVersionId).count {
                    it.status ==
                        CommandStatus.REJECTED_STALE
                },
            )
        }

    @Test
    fun `zastarela verzija predloga je stale`() =
        runBlocking {
            val proposal = propose()
            assertEquals(RevisionDecision.Stale, confirm(proposal.planVersionId, version = 7))
            assertEquals(DecisionStatus.PROPOSED, plans.planVersion(proposal.planVersionId)?.status)
        }

    @Test
    fun `sesija zapoceta u medjuvremenu pravi rejected_guard i stale ishod`() =
        runBlocking {
            val proposal = propose()
            w.session("2026-12-04", SessionStatus.IN_PROGRESS)
            val daysBefore = currentDays()

            assertEquals(RevisionDecision.Stale, confirm(proposal.planVersionId))
            assertEquals(DecisionStatus.OBSOLETE, plans.planVersion(proposal.planVersionId)?.status)
            assertEquals(daysBefore, currentDays())
            val stored =
                checkNotNull(db.auditDao().stateTransitionByKey("confirm:plan_version:${proposal.planVersionId}:v1"))
            assertEquals(CommandStatus.REJECTED_GUARD, stored.status)
            assertEquals(ReasonCode.GUARD_STALE_BASIS, stored.reasonCode)
            assertEquals(2, db.cycleDao().cycle(w.cycle)?.version)
        }

    @Test
    fun `predlog od juce ne sme da menja prosle dane`() =
        runBlocking {
            val proposal = propose()
            val tomorrow = w.today.plusDays(1)
            val result = runBlocking { w.repo.confirm(proposal.planVersionId, 1, w.now.plusSeconds(86_400), tomorrow) }
            assertEquals(RevisionDecision.Stale, result)
            assertTrue(currentDays().all { it.planVersionId == w.baselineId })
        }

    @Test
    fun `odbijanje cuva plan i odbija uzroke`() =
        runBlocking {
            val decision = w.phaseDecision()
            val tm = w.trainingMax()
            val proposal =
                propose(
                    w.draft(causes = listOf(RevisionCause.Phase(decision)), trainingMaxes = mapOf(TestCode.Z to tm)),
                )
            val daysBefore = currentDays()
            val cycleBefore = checkNotNull(db.cycleDao().cycle(w.cycle))

            val result = runBlocking { w.repo.reject(proposal.planVersionId, 1, w.now, w.today) }
            assertEquals(RevisionDecision.Applied(proposal.planVersionId, DecisionStatus.REJECTED), result)
            val version = checkNotNull(plans.planVersion(proposal.planVersionId))
            assertEquals(DecisionStatus.REJECTED, version.status)
            assertNull(version.openMarker)
            assertEquals(DecisionStatus.REJECTED, db.injuryDao().phaseDecision(decision)?.status)
            assertEquals(DecisionStatus.REJECTED, db.testDao().trainingMaxRevision(tm)?.status)
            assertEquals(daysBefore, currentDays())
            assertEquals(cycleBefore, db.cycleDao().cycle(w.cycle))
            assertNull(plans.openProposal(w.cycle))

            // Dupli tap: isti ishod, bez drugog upisa.
            assertEquals(result, runBlocking { w.repo.reject(proposal.planVersionId, 1, w.now, w.today) })
            // Odbijen predlog se ne može potvrditi.
            assertEquals(
                RevisionDecision.NotAllowed(ReasonCode.TRANSITION_NOT_ALLOWED),
                confirm(proposal.planVersionId, version = 2),
            )
        }

    @Test
    fun `potvrdjena revizija se ne moze odbiti`() =
        runBlocking {
            val proposal = propose()
            confirm(proposal.planVersionId)
            assertEquals(
                RevisionDecision.NotAllowed(ReasonCode.TRANSITION_NOT_ALLOWED),
                runBlocking { w.repo.reject(proposal.planVersionId, 2, w.now, w.today) },
            )
        }

    @Test
    fun `bezbednosna revizija je odmah potvrdjena bez koraka korisnika`() =
        runBlocking {
            val ready = w.session("2026-12-03", SessionStatus.READY)
            val result = propose(w.draft(source = ChangeSource.SAFETY))
            assertEquals(DecisionStatus.CONFIRMED, result.status)
            val version = checkNotNull(plans.planVersion(result.planVersionId))
            assertEquals(DecisionStatus.CONFIRMED, version.status)
            assertEquals(ChangeSource.SAFETY, version.source)
            assertEquals(ChangeSource.SAFETY, version.decidedBy)
            assertEquals(
                result.planVersionId,
                plans.currentPlanDay(w.cycle, LocalDate.parse("2026-12-10"))?.planVersionId,
            )
            assertEquals(result.planVersionId, db.cycleDao().cycle(w.cycle)?.currentPlanVersionId)
            assertNull(sessions.snapshotDay(ready))
            // Prošli dani se ne diraju.
            assertEquals(w.baselineId, plans.currentPlanDay(w.cycle, LocalDate.parse("2026-11-30"))?.planVersionId)

            // Ponovljen poziv (dupli tap, pad procesa) ne pravi novu reviziju.
            val again = propose(w.draft(source = ChangeSource.SAFETY))
            assertEquals(result.planVersionId, again.planVersionId)
            assertEquals(DecisionStatus.CONFIRMED, again.status)
            assertEquals(2, plans.planVersionsOfCycle(w.cycle).size)
        }

    @Test
    fun `greska u bezbednosnoj reviziji poništava i predlog`() =
        runBlocking {
            val sql = db.openHelper.writableDatabase
            sql.execSQL("CREATE TRIGGER boom BEFORE UPDATE ON cycle BEGIN SELECT RAISE(ABORT, 'boom'); END")
            assertThrows(Exception::class.java) { propose(w.draft(source = ChangeSource.SAFETY)) }
            assertEquals(1, plans.planVersionsOfCycle(w.cycle).size)
            assertEquals(
                0L,
                db
                    .auditDao()
                    .recentStateTransitions(10)
                    .count { it.command == "PlanVersion.propose" }
                    .toLong(),
            )
        }

    @Test
    fun `prikaz predloga razlikuje otvoren zastareo potvrdjen i odbijen`() =
        runBlocking {
            val proposal = propose()
            val open = checkNotNull(w.repo.preview(proposal.planVersionId, w.today))
            assertEquals(RevisionPreviewState.OPEN, open.state)
            assertEquals(1, open.version)
            assertEquals(ReasonCode.USER_REDUCE, open.reason)
            assertNotNull(open.diff)
            assertEquals(w.today, open.effectiveFrom)

            check(db.cycleDao().bumpVersion(w.cycle, 2) == 1)
            assertEquals(RevisionPreviewState.STALE, w.repo.preview(proposal.planVersionId, w.today)?.state)
            assertNull(w.repo.preview(999, w.today))
        }

    @Test
    fun `prikaz potvrdjene i odbijene revizije`() =
        runBlocking {
            val a = propose()
            confirm(a.planVersionId)
            assertEquals(RevisionPreviewState.CONFIRMED, w.repo.preview(a.planVersionId, w.today)?.state)
            val b = propose(w.draft(inputsHash = "e".repeat(64), basedOn = 3))
            w.repo.reject(b.planVersionId, 1, w.now, w.today)
            assertEquals(RevisionPreviewState.REJECTED, w.repo.preview(b.planVersionId, w.today)?.state)
        }
}
