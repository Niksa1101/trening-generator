package dev.trening.data.repo

import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.data.db.entity.PhaseDecisionEntity
import dev.trening.data.db.mapper.PhaseEvidence
import dev.trening.data.db.mapper.symptoms
import dev.trening.data.revision.RevisionDecision
import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.injury.MissingEvidenceField
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.InjuryActivationSource
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.PhaseTrigger
import dev.trening.engine.model.RomStatus
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SkipReason
import dev.trening.engine.today.NextActionKind
import dev.trening.engine.today.resolveNextAction
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate

/** Bol log, odluke o fazi i isključivanje lakat režima (T080, AT12). */
@RunWith(RobolectricTestRunner::class)
class ElbowRepositoryTest {
    private lateinit var db: TreningDatabase
    private lateinit var world: RevisionWorld
    private lateinit var repo: ElbowRepository

    private val trainings = listOf("2026-11-24", "2026-11-26", "2026-11-28")
    private val activated = LocalDate.parse("2026-11-10")

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        world = RevisionWorld(db)
        repo = repository(ReportProblemRepository(db, world.repo, ReportFaults()))
    }

    private fun repository(reports: ReportProblemRepository) =
        ElbowRepository(db, world.repo, { proposal, _ -> "Obrazloženje ${proposal.kind.code}" }, reports)

    @After
    fun tearDown() {
        db.close()
    }

    private val injury get() = db.injuryDao()

    /** Aktivna epizoda sa potvrđenim početnim fazama od [activated]. */
    private fun activeElbow(
        elbow: ElbowPhase = ElbowPhase.L1,
        dips: DipsPhase = DipsPhase.P1,
    ): Long =
        runBlocking {
            val id =
                injury.insertInjuryState(
                    InjuryStateEntity(
                        activationSource = InjuryActivationSource.REPORT_PROBLEM,
                        activatedOn = activated,
                        activatedAt = world.now,
                        currentLPhase = elbow,
                        currentPPhase = dips,
                        lPhaseSince = activated,
                        pPhaseSince = activated,
                        createdAt = world.now,
                        updatedAt = world.now,
                    ),
                )
            for ((kind, phase) in listOf(PhaseKind.L to elbow.code, PhaseKind.P to dips.code)) {
                injury.insertPhaseDecision(
                    PhaseDecisionEntity(
                        injuryStateId = id,
                        phaseKind = kind,
                        toPhase = phase,
                        decision = PhaseDecisionKind.POCETNA,
                        trigger = PhaseTrigger.ACTIVATION,
                        status = DecisionStatus.CONFIRMED,
                        effectiveFrom = activated,
                        engineVersion = ENGINE_VERSION,
                        ruleConfigId = world.ruleConfig,
                        basedOnVersion = 1,
                        proposedAt = world.now,
                        decidedAt = Instant.parse("2026-11-10T08:00:00Z"),
                        decidedBy = ChangeSource.SAFETY,
                    ),
                )
            }
            id
        }

    /** Odrađene sesije sa unosom posle treninga (session RPE), pa je tehnika poznata. */
    private fun trainedDays(dates: List<String> = trainings) {
        for (date in dates) {
            val id = world.session(date, SessionStatus.COMPLETED)
            runBlocking {
                val session = checkNotNull(db.sessionDao().session(id))
                db.sessionDao().updateSession(session.copy(sessionRpe = 5))
            }
        }
    }

    private fun entry(
        date: String,
        moment: PainMoment,
        score: Int,
        functionLoss: FunctionLoss = FunctionLoss.NONE,
    ) = PainEntry(
        date = LocalDate.parse(date),
        moment = moment,
        scores = PainCellKey.ALL.associateWith { score },
        rom = RomStatus.FULL,
        functionLoss = functionLoss,
    )

    private fun save(
        date: String,
        moment: PainMoment,
        score: Int,
    ): PainSaveOutcome = runBlocking { repo.save(entry(date, moment, score), world.now, world.today) }

    private fun state(): InjuryStateEntity = runBlocking { checkNotNull(injury.activeInjury(BodyRegion.ELBOW)) }

    @Test
    fun painEntryIsUpsertedByNaturalKey() {
        activeElbow()
        trainedDays(listOf("2026-11-28"))
        save("2026-11-28", PainMoment.TOKOM, 2)
        save("2026-11-28", PainMoment.TOKOM, 3)
        val logs = runBlocking { injury.painLogsForDate(LocalDate.parse("2026-11-28")) }
        assertEquals(4, logs.size)
        assertTrue(logs.all { it.score == 3 && it.sessionId != null && it.rom == RomStatus.FULL })
        val setup = runBlocking { repo.setup(LocalDate.parse("2026-11-28"), PainMoment.TOKOM, world.today) }
        assertEquals(
            3,
            setup.saved
                ?.scores
                ?.values
                ?.first(),
        )
        assertTrue(setup.trained)
    }

    @Test
    fun morningLogForTodayOrFutureIsRejected() {
        activeElbow()
        val today = save(world.today.toString(), PainMoment.SUTRADAN, 1)
        assertEquals(PainSaveOutcome.NotAllowed(PainNotAllowed.MORNING_TOO_EARLY), today)
        val future = save("2026-12-05", PainMoment.TOKOM, 1)
        assertEquals(PainSaveOutcome.NotAllowed(PainNotAllowed.OUT_OF_RANGE), future)
    }

    @Test
    fun noElbowModeNoEntry() {
        assertEquals(PainSaveOutcome.NotAllowed(PainNotAllowed.NO_ELBOW_MODE), save("2026-11-28", PainMoment.TOKOM, 1))
        assertNull(runBlocking { repo.overview(world.today) }.episode)
    }

    @Test
    fun at12MissingMorningLogBlocksProgressionAndDanasAsks() {
        activeElbow()
        trainedDays(listOf("2026-11-24", "2026-11-26", "2026-11-28", "2026-11-30"))
        for (date in listOf("2026-11-24", "2026-11-26", "2026-11-28", "2026-11-30")) {
            save(date, PainMoment.TOKOM, 1)
        }
        val outcome = save("2026-11-30", PainMoment.TOKOM, 1) as PainSaveOutcome.Saved
        assertTrue(outcome.evaluation.proposed.isEmpty())
        assertTrue(outcome.evaluation.missing.any { it.field == MissingEvidenceField.MORNING_LOG })
        assertTrue(runBlocking { injury.openPhaseDecisions(state().id) }.isEmpty())
        assertEquals(ElbowPhase.L1, state().currentLPhase)

        val today = runBlocking { TodayReader(db).read(world.today) }
        assertEquals(listOf(LocalDate.parse("2026-11-30")), today.snapshot.missingMorningPainDates)
        // Fixture sveta ima otvorenu reviziju makrociklusa (prioritet 6); bez nje Danas traži jutarnji unos.
        val snapshot = today.snapshot.copy(openProposals = emptyList())
        assertEquals(NextActionKind.MORNING_PAIN_LOG, resolveNextAction(snapshot, world.today).kind)
        val pending = runBlocking { repo.overview(world.today) }.pending
        assertEquals(PendingPainLog(LocalDate.parse("2026-11-30"), PainMoment.SUTRADAN), pending.first())
    }

    @Test
    fun forwardBecomesProposalAndConfirmMakesRevisionKeepingOldDays() {
        activeElbow()
        trainedDays()
        for (date in trainings) {
            save(date, PainMoment.TOKOM, 1)
            save(date, PainMoment.SUTRADAN, 1)
        }
        val overview = runBlocking { repo.overview(world.today) }
        val proposals = overview.proposals
        assertEquals(setOf(PhaseKind.L, PhaseKind.P), proposals.map { it.kind }.toSet())
        assertTrue(proposals.all { it.decision == PhaseDecisionKind.NAPRED })
        // Napred čeka potvrdu: faza se ne menja sama.
        assertEquals(ElbowPhase.L1, state().currentLPhase)
        val planVersionId = checkNotNull(proposals.first().planVersionId)
        assertEquals(planVersionId, proposals.last().planVersionId)
        assertFalse(overview.canTurnOff)

        val plan = checkNotNull(runBlocking { db.planDao().planVersion(planVersionId) })
        val decision = runBlocking { world.repo.confirm(planVersionId, plan.version, world.now, world.today) }
        assertTrue(decision is dev.trening.data.revision.RevisionDecision.Applied)
        assertEquals(ElbowPhase.L2, state().currentLPhase)
        assertEquals(DipsPhase.P2, state().currentPPhase)
        assertEquals(plan.effectiveFrom, state().lPhaseSince)
        runBlocking {
            val confirmed = injury.lastConfirmedPhaseDecision(state().id, PhaseKind.L)
            assertEquals("L2", confirmed?.toPhase)
            assertEquals(planVersionId, confirmed?.planVersionId)
            // Stara verzija budućih dana ostaje u istoriji (F7.9), važeći dan je iz revizije.
            assertNotNull(db.planDao().planDayTreeOfVersion(world.baselineId, plan.effectiveFrom))
            assertEquals(planVersionId, world.currentDay(plan.effectiveFrom.toString()).planVersionId)
        }
        // Isti dokaz ne pravi isti predlog ponovo.
        val again = runBlocking { repo.evaluate(world.now, world.today) }
        assertTrue(again.proposed.isEmpty())
    }

    @Test
    fun laterMissingMorningInvalidatesOpenForwardRevision() {
        activeElbow()
        trainedDays()
        for (date in trainings) {
            save(date, PainMoment.TOKOM, 1)
            save(date, PainMoment.SUTRADAN, 1)
        }
        val pendingPhase = runBlocking { repo.overview(world.today) }.proposals.first()
        val planId = checkNotNull(pendingPhase.planVersionId)
        val plan = checkNotNull(runBlocking { db.planDao().planVersion(planId) })

        // Završen je nov trening. Njegov jutarnji unos nedostaje iako je predlog faze već otvoren.
        trainedDays(listOf("2026-11-30"))
        save("2026-11-30", PainMoment.TOKOM, 1)
        val result = runBlocking { world.repo.confirm(planId, plan.version, world.now, world.today) }
        assertEquals(RevisionDecision.Stale, result)
        assertEquals(ElbowPhase.L1, state().currentLPhase)
        assertTrue(runBlocking { repo.overview(world.today) }.proposals.isEmpty())

        save("2026-11-30", PainMoment.SUTRADAN, 1)
        val renewed = runBlocking { repo.overview(world.today) }.proposals.first()
        val renewedPlanId = checkNotNull(renewed.planVersionId)
        assertTrue(renewedPlanId != planId)
    }

    @Test
    fun rejectingProposalKeepsPhaseAndPlan() {
        activeElbow()
        trainedDays()
        for (date in trainings) {
            save(date, PainMoment.TOKOM, 1)
            save(date, PainMoment.SUTRADAN, 1)
        }
        val open = runBlocking { repo.overview(world.today) }.proposals.first()
        val result = runBlocking { repo.reject(open.id, open.version, world.now, world.today) }
        assertEquals(PhaseDecisionResult.Applied, result)
        assertEquals(ElbowPhase.L1, state().currentLPhase)
        assertTrue(runBlocking { repo.overview(world.today) }.proposals.isEmpty())
        assertEquals(world.baselineId, runBlocking { world.currentDay("2026-12-02") }.planVersionId)
        assertTrue(runBlocking { repo.evaluate(world.now, world.today) }.proposed.isEmpty())
    }

    @Test
    fun regressionAppliesImmediatelyWithSafetyRevision() {
        activeElbow()
        trainedDays(listOf("2026-11-30"))
        val outcome = save("2026-11-30", PainMoment.TOKOM, 7) as PainSaveOutcome.Saved
        assertEquals(setOf(PhaseKind.L, PhaseKind.P), outcome.evaluation.regressed.toSet())
        assertEquals(ElbowPhase.L0, state().currentLPhase)
        assertEquals(DipsPhase.P0, state().currentPPhase)
        runBlocking {
            val decision = checkNotNull(injury.lastConfirmedPhaseDecision(state().id, PhaseKind.L))
            assertEquals(PhaseTrigger.IMMEDIATE_REGRESSION, decision.trigger)
            assertEquals(ChangeSource.SAFETY, decision.decidedBy)
            val version = checkNotNull(db.planDao().planVersion(checkNotNull(decision.planVersionId)))
            assertEquals(DecisionStatus.CONFIRMED, version.status)
            assertEquals(ChangeSource.SAFETY, version.source)
        }
        // Isti loš trening ne vraća fazu još jednom.
        save("2026-11-30", PainMoment.TOKOM, 8)
        val decisions = runBlocking { injury.phaseDecisionsOfInjury(state().id) }
        assertEquals(1, decisions.count { it.phaseKind == PhaseKind.L && it.decision == PhaseDecisionKind.NAZAD })
    }

    /** Unos na dan [on] (procena koristi taj datum), kao da trening i unosi teku redom. */
    private fun saveOn(
        on: String,
        date: String,
        moment: PainMoment,
        score: Int,
    ): PainSaveOutcome.Saved =
        runBlocking {
            val now = Instant.parse("${on}T20:00:00Z")
            repo.save(entry(date, moment, score), now, LocalDate.parse(on)) as PainSaveOutcome.Saved
        }

    private fun regressions(kind: PhaseKind): Int =
        runBlocking {
            injury
                .phaseDecisionsOfInjury(state().id)
                .count { it.phaseKind == kind && it.decision == PhaseDecisionKind.NAZAD }
        }

    @Test
    fun everyNewBadTrainingRegressesExactlyOneStep() {
        activeElbow(elbow = ElbowPhase.L4, dips = DipsPhase.P4)
        val expected =
            listOf(
                "2026-11-24" to (ElbowPhase.L3 to DipsPhase.P3),
                "2026-11-26" to (ElbowPhase.L2 to DipsPhase.P2),
                "2026-11-28" to (ElbowPhase.L1 to DipsPhase.P1),
                "2026-11-30" to (ElbowPhase.L0 to DipsPhase.P0),
            )
        for ((date, phases) in expected) {
            trainedDays(listOf(date))
            saveOn(date, date, PainMoment.TOKOM, 8)
            assertEquals(date, phases, state().currentLPhase to state().currentPPhase)
        }
        assertEquals(4, regressions(PhaseKind.L))
        assertEquals(4, regressions(PhaseKind.P))
    }

    @Test
    fun sameTrainingNeverRegressesTwice() {
        activeElbow(elbow = ElbowPhase.L4, dips = DipsPhase.P4)
        trainedDays(listOf("2026-11-30"))
        saveOn("2026-11-30", "2026-11-30", PainMoment.TOKOM, 7)
        saveOn("2026-11-30", "2026-11-30", PainMoment.TOKOM, 8)
        val morning = saveOn("2026-12-01", "2026-11-30", PainMoment.SUTRADAN, 8)
        assertTrue(morning.evaluation.regressed.isEmpty())
        assertEquals(1, regressions(PhaseKind.L))
        assertEquals(1, regressions(PhaseKind.P))
        assertEquals(ElbowPhase.L3, state().currentLPhase)
    }

    @Test
    fun stableTrainingsAfterRegressionProposeForward() {
        activeElbow(elbow = ElbowPhase.L2, dips = DipsPhase.P2)
        trainedDays(listOf("2026-11-24"))
        saveOn("2026-11-24", "2026-11-24", PainMoment.TOKOM, 8)
        for ((date, morning) in listOf(
            "2026-11-28" to "2026-11-29",
            "2026-12-02" to "2026-12-03",
            "2026-12-07" to "2026-12-08",
        )) {
            trainedDays(listOf(date))
            saveOn(date, date, PainMoment.TOKOM, 1)
            saveOn(morning, date, PainMoment.SUTRADAN, 1)
        }
        val open = runBlocking { injury.openPhaseDecisions(state().id) }
        assertEquals(setOf(PhaseKind.L, PhaseKind.P), open.map { it.phaseKind }.toSet())
        assertTrue(open.all { it.decision == PhaseDecisionKind.NAPRED })
        assertEquals(ElbowPhase.L1, state().currentLPhase)
    }

    @Test
    fun morningPainStillRegressesAfterTwoDecisionsOnTheSameDay() {
        activeElbow(elbow = ElbowPhase.L4, dips = DipsPhase.P4)
        trainedDays(listOf("2026-11-29", "2026-11-30"))
        saveOn("2026-11-30", "2026-11-29", PainMoment.SUTRADAN, 8)
        saveOn("2026-11-30", "2026-11-30", PainMoment.TOKOM, 8)
        assertEquals(ElbowPhase.L2, state().currentLPhase)
        trainedDays(listOf("2026-12-01"))
        val outcome = saveOn("2026-12-02", "2026-12-01", PainMoment.SUTRADAN, 8)
        assertTrue(PhaseKind.L in outcome.evaluation.regressed)
        assertEquals(ElbowPhase.L1, state().currentLPhase)
    }

    private fun saveLoss(
        date: String,
        moment: PainMoment,
        score: Int,
        by: ElbowRepository = repo,
        on: LocalDate = world.today,
    ): PainSaveOutcome.Saved =
        runBlocking {
            val entry = entry(date, moment, score, FunctionLoss.SIGNIFICANT)
            val now = if (on == world.today) world.now else Instant.parse("${on}T20:00:00Z")
            by.save(entry, now, on) as PainSaveOutcome.Saved
        }

    private fun safetyEvents() = runBlocking { injury.unresolvedSafetyEvents() }

    @Test
    fun significantLossStopsWorkEvenWithLowScores() {
        activeElbow(elbow = ElbowPhase.L2, dips = DipsPhase.P2)
        trainedDays(listOf("2026-12-01"))
        val outcome = saveLoss("2026-12-01", PainMoment.TOKOM, 1)
        val stop = checkNotNull(outcome.safetyStop)
        assertEquals(SafetyAction.STOP_AFFECTED, stop.action)
        val event = safetyEvents().single()
        assertEquals(stop.safetyEventId, event.id)
        assertEquals(BodyRegion.ELBOW, event.region)
        assertEquals(listOf(SafetySymptom.SUDDEN_WEAKNESS), event.symptoms())
        assertEquals(ElbowPhase.L1 to DipsPhase.P1, state().currentLPhase to state().currentPPhase)
        runBlocking {
            val ids = injury.painLogsForDate(world.today).map { it.id.toString() }.toSet()
            val decision = checkNotNull(injury.lastConfirmedPhaseDecision(state().id, PhaseKind.L))
            assertEquals(ids, PhaseEvidence.fromJson(decision.evidenceJson).painLogIds.toSet())
        }
    }

    @Test
    fun significantLossWithHighScoresRegressesExactlyOneStep() {
        activeElbow(elbow = ElbowPhase.L3, dips = DipsPhase.P3)
        trainedDays(listOf("2026-12-01"))
        val outcome = saveLoss("2026-12-01", PainMoment.TOKOM, 8)
        assertNotNull(outcome.safetyStop)
        assertTrue(outcome.evaluation.regressed.isEmpty())
        assertEquals(1, regressions(PhaseKind.L))
        assertEquals(1, regressions(PhaseKind.P))
        assertEquals(ElbowPhase.L2 to DipsPhase.P2, state().currentLPhase to state().currentPPhase)
    }

    @Test
    fun savingSignificantLossAgainAddsNothing() {
        activeElbow(elbow = ElbowPhase.L3, dips = DipsPhase.P3)
        trainedDays(listOf("2026-11-30"))
        saveLoss("2026-11-30", PainMoment.TOKOM, 8)
        val decisions = runBlocking { injury.phaseDecisionsOfInjury(state().id) }
        val again = saveLoss("2026-11-30", PainMoment.TOKOM, 9)
        assertTrue(checkNotNull(again.safetyStop).repeated)
        saveLoss("2026-11-30", PainMoment.SUTRADAN, 9)
        assertEquals(1, safetyEvents().size)
        assertEquals(decisions, runBlocking { injury.phaseDecisionsOfInjury(state().id) })
    }

    @Test
    fun significantLossAfterResolvedStopStopsAgain() {
        activeElbow(elbow = ElbowPhase.L3, dips = DipsPhase.P3)
        trainedDays(listOf("2026-11-30"))
        val dayBefore = world.today.minusDays(1)
        val first = checkNotNull(saveLoss("2026-11-30", PainMoment.TOKOM, 2, on = dayBefore).safetyStop)
        assertEquals(ElbowPhase.L2, state().currentLPhase)
        val reports = ReportProblemRepository(db, world.repo, ReportFaults())
        assertTrue(runBlocking { reports.resolve(checkNotNull(first.safetyEventId), world.now, world.today) })
        assertTrue(safetyEvents().isEmpty())

        val second = checkNotNull(saveLoss("2026-11-30", PainMoment.SUTRADAN, 2).safetyStop)
        assertFalse(second.repeated)
        assertNotEquals(first.safetyEventId, second.safetyEventId)
        assertEquals(second.safetyEventId, safetyEvents().single().id)
        assertEquals(ElbowPhase.L1 to DipsPhase.P1, state().currentLPhase to state().currentPPhase)

        // Isti unos ponovo, dok je nov stop otvoren: ništa novo.
        val decisions = runBlocking { injury.phaseDecisionsOfInjury(state().id) }
        assertTrue(checkNotNull(saveLoss("2026-11-30", PainMoment.SUTRADAN, 3).safetyStop).repeated)
        assertEquals(decisions, runBlocking { injury.phaseDecisionsOfInjury(state().id) })
    }

    @Test
    fun significantLossOlderThanYesterdayDoesNotStop() {
        activeElbow(elbow = ElbowPhase.L2, dips = DipsPhase.P2)
        trainedDays(listOf("2026-11-29"))
        val outcome = saveLoss("2026-11-29", PainMoment.SUTRADAN, 1)
        assertNull(outcome.safetyStop)
        assertTrue(safetyEvents().isEmpty())
        assertEquals(ElbowPhase.L2, state().currentLPhase)
    }

    @Test
    fun significantLossSkipsTodaysUnstartedTraining() {
        activeElbow(elbow = ElbowPhase.L2, dips = DipsPhase.P2)
        trainedDays(listOf("2026-11-30"))
        val today = world.session(world.today.toString(), SessionStatus.PLANNED)
        val outcome = saveLoss("2026-11-30", PainMoment.SUTRADAN, 1)
        assertTrue(checkNotNull(outcome.safetyStop).todaySkipped)
        val session = checkNotNull(runBlocking { db.sessionDao().session(today) })
        assertEquals(SessionStatus.SKIPPED, session.status)
        assertEquals(SkipReason.SAFETY, session.skipReason)
    }

    @Test
    fun failedStopIsNotSwallowedAndRetryCompletesIt() {
        activeElbow(elbow = ElbowPhase.L2, dips = DipsPhase.P2)
        trainedDays(listOf("2026-12-01"))
        val faults = ReportFaults(beforeLocalCommit = { error("prekid") })
        val broken = repository(ReportProblemRepository(db, world.repo, faults))
        assertThrows(IllegalStateException::class.java) { saveLoss("2026-12-01", PainMoment.TOKOM, 1, broken) }
        assertEquals(4, runBlocking { injury.painLogsForDate(world.today) }.size)
        assertTrue(safetyEvents().isEmpty())
        assertNotNull(saveLoss("2026-12-01", PainMoment.TOKOM, 1).safetyStop)
        assertEquals(1, safetyEvents().size)
        assertEquals(ElbowPhase.L1, state().currentLPhase)
    }

    @Test
    fun morningRegressionTightensAnOngoingSessionAndRevisesOnlyUnstartedDays() {
        activeElbow(elbow = ElbowPhase.L4, dips = DipsPhase.P4)
        val yesterday = world.today.minusDays(1)
        trainedDays(listOf(yesterday.toString()))
        val session = world.session(world.today.toString(), SessionStatus.IN_PROGRESS)
        val (item, checked, before) =
            runBlocking {
                val item = world.pushupsAtFullDose(session)
                val checked = db.sessionDao().setLogsOfSession(session)
                val before = listOf(world.currentDay(yesterday.toString()), world.currentDay(world.today.toString()))
                Triple(item, checked, before)
            }

        val outcome = save(yesterday.toString(), PainMoment.SUTRADAN, 8) as PainSaveOutcome.Saved
        assertEquals(setOf(PhaseKind.L, PhaseKind.P), outcome.evaluation.regressed.toSet())
        assertEquals(ElbowPhase.L3, state().currentLPhase)
        assertEquals(world.today, state().lPhaseSince)
        runBlocking {
            val after =
                checkNotNull(db.sessionDao().snapshotOfSession(session)).blocks.flatMap { it.items }.single {
                    it.id ==
                        item
                }
            assertEquals(9_000, after.pctBp)
            assertEquals(18, after.reps)
            assertEquals(checked, db.sessionDao().setLogsOfSession(session))
            assertEquals(before, before.map { world.currentDay(it.date.toString()) })
            val current = checkNotNull(db.cycleDao().cycle(world.cycle)?.currentPlanVersionId)
            val revision = checkNotNull(db.planDao().planVersion(current))
            assertEquals(DecisionStatus.CONFIRMED, revision.status)
            assertEquals(world.today.plusDays(1), revision.effectiveFrom)
            assertEquals(2, revision.revisionNo)
        }
    }

    @Test
    fun dipsNeverDropToP0FromP2() {
        activeElbow(elbow = ElbowPhase.L2, dips = DipsPhase.P2)
        trainedDays(listOf("2026-11-30"))
        save("2026-11-30", PainMoment.TOKOM, 9)
        assertEquals(ElbowPhase.L1, state().currentLPhase)
        assertEquals(DipsPhase.P1, state().currentPPhase)
    }

    @Test
    fun foreignOpenRevisionIsResolvedBeforePhaseChangesThePlan() {
        // Predlog faze ne preskače postojeći predlog plana (npr. reaktivni deload).
        activeElbow()
        trainedDays()
        val foreign = runBlocking { world.repo.propose(world.draft(), world.now, world.today) }
        val foreignId = (foreign as dev.trening.data.revision.ProposeResult.Proposed).planVersionId
        for (date in trainings) {
            save(date, PainMoment.TOKOM, 1)
            save(date, PainMoment.SUTRADAN, 1)
        }
        val open = runBlocking { repo.overview(world.today) }.proposals.first { it.kind == PhaseKind.L }
        assertNull(open.planVersionId)
        assertEquals(
            PhaseDecisionResult.Stale,
            runBlocking { repo.confirm(open.id, open.version + 5, world.now, world.today) },
        )
        assertEquals(
            PhaseDecisionResult.Stale,
            runBlocking { repo.confirm(open.id, open.version, world.now, world.today) },
        )
        assertEquals(ElbowPhase.L1, state().currentLPhase)
        val foreignPlan = checkNotNull(runBlocking { db.planDao().planVersion(foreignId) })
        assertEquals(DecisionStatus.PROPOSED, foreignPlan.status)
        assertEquals(foreignId, runBlocking { repo.overview(world.today) }.blockingPlanVersionId)
        runBlocking { world.repo.reject(foreignId, foreignPlan.version, world.now, world.today) }

        assertEquals(
            PhaseDecisionResult.Applied,
            runBlocking { repo.confirm(open.id, open.version, world.now, world.today) },
        )
        assertEquals(ElbowPhase.L2, state().currentLPhase)
        assertNotNull(runBlocking { injury.phaseDecision(open.id) }?.planVersionId)
    }

    @Test
    fun turningOffNeedsCriteria() {
        activeElbow()
        val early = runBlocking { repo.turnOff(state().version, world.now, world.today) }
        assertEquals(TurnOffResult.NotAllowed, early)
        assertEquals(InjuryStatus.ACTIVE, state().status)
    }

    @Test
    fun turningOffAtL4P4WithStableDataResolves() {
        activeElbow(elbow = ElbowPhase.L4, dips = DipsPhase.P4)
        trainedDays()
        for (date in trainings) {
            save(date, PainMoment.TOKOM, 0)
            save(date, PainMoment.SUTRADAN, 0)
        }
        val overview = runBlocking { repo.overview(world.today) }
        assertTrue(overview.exit?.unmet.toString(), overview.canTurnOff)
        val version = checkNotNull(overview.episode).version
        assertEquals(TurnOffResult.Done, runBlocking { repo.turnOff(version, world.now, world.today) })
        assertNull(runBlocking { injury.activeInjury(BodyRegion.ELBOW) })
        // Dupli tap posle isključivanja ne radi ništa.
        assertEquals(TurnOffResult.Stale, runBlocking { repo.turnOff(version, world.now, world.today) })
    }
}
