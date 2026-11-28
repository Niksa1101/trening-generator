package dev.trening.data.repo

import dev.trening.data.db.InjuryTestFixtures
import dev.trening.data.db.RecordSet
import dev.trening.data.db.SetPerformance
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.db.mapper.toGeneratedDay
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.InjuryActivationSource
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.PhaseTrigger
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RomStatus
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.SessionEndReason
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SkipReason
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.fromCode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** T079: prijava problema, hard stop i bezbednosna revizija (AT04, AT11, AT23). */
@RunWith(RobolectricTestRunner::class)
class ReportProblemRepositoryTest {
    private lateinit var db: TreningDatabase
    private lateinit var w: RevisionWorld
    private lateinit var repo: ReportProblemRepository
    private val plans get() = db.planDao()
    private val sessions get() = db.sessionDao()
    private val injury get() = db.injuryDao()

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        w = RevisionWorld(db)
        repo = ReportProblemRepository(db)
    }

    @After
    fun tearDown() = db.close()

    /** Prvi dan od [from] čiji plan ima vuču sa bar dve serije. */
    private suspend fun pullDay(from: LocalDate = w.today): LocalDate =
        (0L..20L).map { from.plusDays(it) }.first { date ->
            plans.currentPlanDayTree(w.cycle, date)?.blocks.orEmpty().any { block ->
                (block.block.sets ?: 0) >= 2 &&
                    block.items.any {
                        fromCode<ExerciseCode>(it.exerciseCode)?.let(::getExercise)?.pattern ==
                            Pattern.VUCA
                    }
            }
        }

    private suspend fun planSnapshot(): List<Pair<LocalDate, String>> =
        plans.currentPlanDayTreesFrom(w.cycle, LocalDate.of(2026, 11, 23)).map {
            it.day.date to it.toGeneratedDay(WeekKind.TRENING).toString()
        }

    /** Sesija u toku sa čekiranom prvom serijom prve stavke vuče; vraća (sesija, stavka). */
    private suspend fun inProgress(date: LocalDate): Pair<Long, Long> {
        val session = w.session(date.toString(), SessionStatus.IN_PROGRESS)
        val pull =
            sessions.snapshotOfSession(session)!!.blocks.flatMap { it.items }.first {
                getExercise(checkNotNull(fromCode<ExerciseCode>(it.exerciseCode))).pattern == Pattern.VUCA
            }
        sessions.insertSetLog(
            SetLogEntity(
                planItemId = pull.id,
                sessionId = session,
                setIndex = 0,
                done = true,
                loggedAt = w.now,
                updatedAt = w.now,
            ),
        )
        return session to pull.id
    }

    @Test
    fun `AT04 hard stop lakta na treningu prekida pogodjene serije, cuva cekirane i preracunava buducnost`() =
        runBlocking {
            val today = pullDay()
            val before = planSnapshot()
            val (session, pull) = inProgress(today)
            val outcome =
                repo.report(
                    ProblemReport.HardStop(setOf(SafetySymptom.SHARP_PAIN), BodyRegion.ELBOW),
                    "k1",
                    w.now,
                    today,
                )

            assertEquals(SafetyAction.STOP_AFFECTED, outcome.action)
            assertTrue(outcome.stoppedItems > 0)
            val item = sessions.snapshotItems(session).first { it.id == pull }
            assertEquals(1, item.cancelledFromSet)
            assertEquals(ReasonCode.SAFETY_STOP, item.cancelReasonCode)
            // Čekirana serija ostaje.
            assertTrue(sessions.setLog(pull, 0)!!.done)
            val adjustments = sessions.adjustmentsOfSession(session)
            assertTrue(
                adjustments.all {
                    it.action == AdjustmentAction.STOP_REMAINING &&
                        it.source == ChangeSource.SAFETY
                },
            )
            assertEquals(outcome.stoppedItems, adjustments.size)

            val event = injury.unresolvedSafetyEvents().single()
            assertEquals(session, event.sessionId)
            val state = checkNotNull(injury.activeInjury(BodyRegion.ELBOW))
            assertEquals(InjuryActivationSource.SAFETY_EVENT, state.activationSource)
            assertEquals(event.id, state.safetyEventId)
            assertEquals(state.id, event.injuryStateId)
            assertEquals(ElbowPhase.L0, state.currentLPhase)
            assertEquals(DipsPhase.P0, state.currentPPhase)
            val decisions = injury.confirmedPhaseDecisions(state.id)
            assertEquals(setOf(PhaseKind.L, PhaseKind.P), decisions.map { it.phaseKind }.toSet())
            assertTrue(
                decisions.all { it.decision == PhaseDecisionKind.POCETNA && it.trigger == PhaseTrigger.ACTIVATION },
            )
            assertTrue(decisions.all { it.decidedBy == ChangeSource.SAFETY && it.effectiveFrom == today })

            // Budući dani: bezbednosna revizija odmah potvrđena, od sutra (danas je trening u toku).
            val revised = outcome.replan as ReplanOutcome.Revised
            assertEquals(today.plusDays(1).toString(), revised.from)
            val version = checkNotNull(plans.planVersion(revised.planVersionId))
            assertEquals(DecisionStatus.CONFIRMED, version.status)
            assertEquals(ChangeSource.SAFETY, version.source)
            assertEquals(ReasonCode.INJURY_ACTIVATED, version.reasonCode)
            val after = planSnapshot()
            // Prošli dani i današnji dan su nepromenjeni.
            assertEquals(before.filter { it.first <= today }, after.filter { it.first <= today })
            val future = plans.currentPlanDayTreesFrom(w.cycle, today.plusDays(1))
            assertTrue(future.all { it.day.planVersionId == revised.planVersionId })
            assertTrue(
                future.filter { it.blocks.isNotEmpty() && it.day.elbowPhase != null }.all {
                    it.day.elbowPhase ==
                        ElbowPhase.L0
                },
            )
        }

    @Test
    fun `poostravanje L4 na L3 menja samo preostalu dozu i ponavljanje ne pravi izmene`() =
        runBlocking {
            injury.insertInjuryState(
                InjuryTestFixtures.injuryState().copy(currentLPhase = ElbowPhase.L4, currentPPhase = DipsPhase.P4),
            )
            val session = w.session(w.today.toString(), SessionStatus.IN_PROGRESS)
            val pushup = w.pushupsAtFullDose(session)
            val unavailableBase = w.pushupsAtFullDose(session, baseValue = null)
            val checked = sessions.setLogsOfSession(session)
            val report = ProblemReport.Limitation(rom = RomStatus.LIMITED)
            repo.report(report, "dose", w.now, w.today)

            val items =
                checkNotNull(
                    sessions.snapshotOfSession(session),
                ).blocks.flatMap { it.items }.associateBy { it.id }
            val reduced = items.getValue(pushup)
            assertEquals(9_000, reduced.pctBp)
            assertEquals(18, reduced.reps)
            assertNull(reduced.cancelledFromSet)
            assertEquals(1, items.getValue(unavailableBase).cancelledFromSet)
            assertEquals(checked, sessions.setLogsOfSession(session))
            val adjustments = sessions.adjustmentsOfSession(session)
            assertTrue(adjustments.any { it.planItemId == pushup && it.action == AdjustmentAction.REDUCE_PCT })
            assertTrue(repo.report(report, "dose", w.now, w.today).repeated)
            assertEquals(adjustments, sessions.adjustmentsOfSession(session))
            assertEquals(10_000, sessions.snapshotItems(session).first { it.id == pushup }.pctBp)
            assertEquals(18, RecordSet(db).record(session, pushup, 1, SetPerformance(), w.now).targetReps)
        }

    @Test
    fun `AT23 ponovljena prijava sa istim kljucem ne pravi duplikate`() =
        runBlocking {
            val today = pullDay()
            val (session, _) = inProgress(today)
            val report = ProblemReport.HardStop(setOf(SafetySymptom.SHARP_PAIN), BodyRegion.ELBOW)
            val first = repo.report(report, "k1", w.now, today)
            val adjustments = sessions.adjustmentsOfSession(session).size
            val versions = plans.planVersionsOfCycle(w.cycle).size
            val second = repo.report(report, "k1", w.now, today)

            assertTrue(second.repeated)
            assertEquals(first.copy(repeated = true), second)
            assertEquals(1, injury.unresolvedSafetyEvents().size)
            assertEquals(1, injury.injuryHistory(BodyRegion.ELBOW).size)
            assertEquals(adjustments, sessions.adjustmentsOfSession(session).size)
            assertEquals(versions, plans.planVersionsOfCycle(w.cycle).size)
        }

    @Test
    fun `AT23 pad pre commit-a lokalnog stopa ne ostavlja nista`() =
        runBlocking {
            val today = pullDay()
            val (session, pull) = inProgress(today)
            val crashing =
                ReportProblemRepository(
                    db,
                    PlanRevisionRepository(db),
                    ReportFaults(beforeLocalCommit = { error("pad") }),
                )
            try {
                crashing.report(
                    ProblemReport.HardStop(setOf(SafetySymptom.NUMBNESS), BodyRegion.ELBOW),
                    "k1",
                    w.now,
                    today,
                )
                fail("očekivan pad")
            } catch (_: IllegalStateException) {
                // ubijen proces
            }
            assertTrue(injury.unresolvedSafetyEvents().isEmpty())
            assertNull(injury.activeInjury(BodyRegion.ELBOW))
            assertNull(sessions.snapshotItems(session).first { it.id == pull }.cancelledFromSet)
            assertTrue(sessions.adjustmentsOfSession(session).isEmpty())
            assertNull(db.auditDao().stateTransitionByKey("k1"))

            // Ponovljen pokušaj sa istim ključem radi ceo posao jednom.
            val outcome =
                repo.report(ProblemReport.HardStop(setOf(SafetySymptom.NUMBNESS), BodyRegion.ELBOW), "k1", w.now, today)
            assertFalse(outcome.repeated)
            assertEquals(1, injury.unresolvedSafetyEvents().size)
        }

    @Test
    fun `AT23 pad posle lokalnog stopa, preracun se dovrsava jednom`() =
        runBlocking {
            val crashing =
                ReportProblemRepository(db, PlanRevisionRepository(db), ReportFaults(beforeReplan = { error("pad") }))
            val versions = plans.planVersionsOfCycle(w.cycle).size
            try {
                crashing.report(ProblemReport.Limitation(), "k2", w.now, w.today)
                fail("očekivan pad")
            } catch (_: IllegalStateException) {
                // ubijen proces posle commit-a
            }
            assertNotNull(injury.activeInjury(BodyRegion.ELBOW))
            assertEquals(versions, plans.planVersionsOfCycle(w.cycle).size)

            try {
                crashing.report(
                    ProblemReport.HardStop(setOf(SafetySymptom.CHEST_PAIN), null),
                    "k2-urgent",
                    w.now,
                    w.today,
                )
                fail("očekivan pad")
            } catch (_: IllegalStateException) {
                // Kasniji stop ne briše nedovršenu reviziju lakta.
            }
            val first = repo.replanPending(w.now, w.today)
            assertTrue(first is ReplanOutcome.Revised)
            assertEquals(first, repo.replanPending(w.now, w.today))
            assertEquals(versions + 1, plans.planVersionsOfCycle(w.cycle).size)
        }

    @Test
    fun `hitni simptom pre treninga preskace danasnji trening, bez lakat rezima`() =
        runBlocking {
            val outcome =
                repo.report(ProblemReport.HardStop(setOf(SafetySymptom.CHEST_PAIN), null), "k3", w.now, w.today)
            assertEquals(SafetyAction.URGENT_CARE, outcome.action)
            assertNull(outcome.elbow)
            assertEquals(ReplanOutcome.NotNeeded, outcome.replan)
            assertNull(injury.activeInjury(BodyRegion.ELBOW))
            val today = sessions.sessionOn(w.today)
            if (plans.currentPlanDayOn(w.today)?.dayType != dev.trening.engine.model.DayType.ODMOR) {
                assertTrue(outcome.todaySkipped)
                assertEquals(SessionStatus.SKIPPED, today?.status)
                assertEquals(SkipReason.SAFETY, today?.skipReason)
            }
            val event = injury.unresolvedSafetyEvents().single()
            assertEquals(SafetyAction.URGENT_CARE, event.action)
            assertEquals("urgent_care", event.adviceCode)
        }

    @Test
    fun `hitni simptom na treningu zatvara sesiju sa razlogom safety_stop`() =
        runBlocking {
            val today = pullDay()
            val (session, _) = inProgress(today)
            val outcome =
                repo.report(ProblemReport.HardStop(setOf(SafetySymptom.FAINTING), null), "k4", w.now, today)
            assertTrue(outcome.sessionClosed)
            val closed = checkNotNull(sessions.session(session))
            assertEquals(SessionEndReason.SAFETY_STOP, closed.endReason)
            assertTrue(closed.status == SessionStatus.PARTIAL || closed.status == SessionStatus.COMPLETED)
            assertTrue(outcome.stoppedItems > 0)
            assertTrue(sessions.setLogsOfSession(session).single().done)
        }

    @Test
    fun `ogranicenje bez treninga ukljucuje rezim i menja plan od danas, prosli dani ostaju`() =
        runBlocking {
            val before = planSnapshot()
            val outcome = repo.report(ProblemReport.Limitation(rom = RomStatus.FULL), "k5", w.now, w.today)
            val change = checkNotNull(outcome.elbow)
            assertEquals(ElbowChangeKind.ACTIVATED, change.kind)
            assertFalse(change.carriedOver)
            assertNull(outcome.action)
            assertTrue(injury.unresolvedSafetyEvents().isEmpty())
            val state = checkNotNull(injury.activeInjury(BodyRegion.ELBOW))
            assertEquals(InjuryActivationSource.REPORT_PROBLEM, state.activationSource)
            val revised = outcome.replan as ReplanOutcome.Revised
            assertEquals(w.today.toString(), revised.from)
            assertEquals(before.filter { it.first < w.today }, planSnapshot().filter { it.first < w.today })
        }

    @Test
    fun `aktivan rezim se poostrava jednu fazu nazad, pa ostaje na L0 P0`() =
        runBlocking {
            val id =
                injury.insertInjuryState(
                    InjuryTestFixtures.injuryState().copy(currentLPhase = ElbowPhase.L1, currentPPhase = DipsPhase.P0),
                )
            val open =
                injury.insertPhaseDecision(InjuryTestFixtures.phaseDecision(id, w.ruleConfig, from = "L1", to = "L2"))
            val first = repo.report(ProblemReport.Limitation(), "k6", w.now, w.today)
            val change = checkNotNull(first.elbow)
            assertEquals(ElbowChangeKind.TIGHTENED, change.kind)
            assertEquals(ElbowPhase.L1, change.fromElbow)
            assertEquals(ElbowPhase.L0, change.elbow)
            assertEquals(DipsPhase.P0, change.dips)
            val state = checkNotNull(injury.injuryState(id))
            assertEquals(ElbowPhase.L0, state.currentLPhase)
            assertEquals(2, state.version)
            assertEquals(DecisionStatus.OBSOLETE, injury.phaseDecision(open)?.status)
            val decision = injury.lastConfirmedPhaseDecision(id, PhaseKind.L)!!
            assertEquals(PhaseDecisionKind.RUCNO, decision.decision)
            assertEquals(PhaseTrigger.USER_REQUEST, decision.trigger)
            assertTrue(first.replan is ReplanOutcome.Revised)

            val second = repo.report(ProblemReport.Limitation(), "k7", w.now, w.today)
            assertEquals(ElbowChangeKind.UNCHANGED, second.elbow?.kind)
            assertEquals(ReplanOutcome.NotNeeded, second.replan)
        }

    @Test
    fun `stop se resava tek narednog dana, uputstvo se samo potvrdjuje`() =
        runBlocking {
            repo.report(ProblemReport.HardStop(setOf(SafetySymptom.NIGHT_PAIN), BodyRegion.KNEE), "k8", w.now, w.today)
            val view = repo.state(w.today).unresolved.single()
            assertFalse(view.canResolve)
            assertFalse(view.acknowledged)
            assertTrue(repo.acknowledge(view.id, w.now))
            assertFalse(repo.resolve(view.id, w.now, w.today))
            assertTrue(
                repo
                    .state(w.today)
                    .unresolved
                    .single()
                    .acknowledged,
            )
            val tomorrow = w.today.plusDays(1)
            assertTrue(
                repo
                    .state(tomorrow)
                    .unresolved
                    .single()
                    .canResolve,
            )
            assertTrue(repo.resolve(view.id, w.now, tomorrow))
            assertTrue(repo.state(tomorrow).unresolved.isEmpty())
            assertFalse(repo.acknowledge(999, w.now))
            assertFalse(repo.resolve(999, w.now, tomorrow))
            assertNull(repo.state(tomorrow).elbow)
        }

    @Test
    fun `najstroza akcija`() {
        assertEquals(
            SafetyAction.URGENT_CARE,
            ReportProblemRepository.strongest(listOf(SafetyAction.STOP_AFFECTED, SafetyAction.URGENT_CARE)),
        )
        assertNull(ReportProblemRepository.strongest(emptyList()))
    }
}
