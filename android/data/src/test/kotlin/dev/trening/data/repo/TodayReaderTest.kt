package dev.trening.data.repo

import dev.trening.data.db.InjuryTestFixtures
import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.PlanFixtures
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.data.db.entity.ReadinessLogEntity
import dev.trening.data.repo.TodayFixtures.TODAY
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.Dose
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.WizardStep
import dev.trening.engine.today.OpenProposal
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

@RunWith(RobolectricTestRunner::class)
class TodayReaderTest {
    private lateinit var db: TreningDatabase
    private lateinit var reader: TodayReader

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        reader = TodayReader(db)
    }

    @After
    fun tearDown() = db.close()

    private fun read(backup: BackupFacts = BackupFacts()) = runBlocking { reader.read(TODAY, backup) }

    @Test
    fun `prazna baza daje podrazumevane cinjenice`() {
        val state = read()
        assertNull(state.snapshot.macrocycleStatus)
        assertNull(state.snapshot.todayDayType)
        assertTrue(state.snapshot.openProposals.isEmpty())
        assertNull(state.view.cycle)
        assertNull(state.view.day)
    }

    @Test
    fun `trening dan sa ciklusom, sesijom i sledecim treningom`() {
        val world = TodayFixtures.insert(db)
        TodayFixtures.addDay(db, world, TODAY.plusDays(1), DayType.ODMOR)
        TodayFixtures.addDay(db, world, TODAY.plusDays(2), DayType.NOGE)
        TodayFixtures.session(db, world, status = SessionStatus.IN_PROGRESS)

        val state = read()

        assertEquals(MacrocycleStatus.ACTIVE, state.snapshot.macrocycleStatus)
        assertEquals(CycleStatus.TRAINING, state.snapshot.cycleStatus)
        assertEquals(DayType.UPPER, state.snapshot.todayDayType)
        assertEquals(SessionStatus.IN_PROGRESS, state.snapshot.todaySessionStatus)
        assertEquals(TODAY.plusDays(2), state.snapshot.nextTrainingDate)
        assertEquals(TODAY.plusDays(2), state.view.nextTrainingDate)
        assertEquals(WeekKind.TRENING, state.view.cycle?.weekKind)
        assertEquals(1, state.view.cycle?.weekIndex)
        assertFalse(state.snapshot.checkInDone)
    }

    @Test
    fun `check-in danas se vidi u cinjenicama`() {
        TodayFixtures.insert(db)
        runBlocking { db.sessionDao().insertReadinessLog(readiness(TODAY)) }
        assertTrue(read().snapshot.checkInDone)
    }

    @Test
    fun `nacrt wizarda i makrociklus u nacrtu`() {
        TodayFixtures.insert(db, macrocycle = MacrocycleStatus.DRAFT, cycle = CycleStatus.PROPOSED)
        TodayFixtures.wizardDraft(db)
        val snapshot = read().snapshot
        assertEquals(WizardStep.GOALS, snapshot.wizardStep)
        assertEquals(MacrocycleStatus.DRAFT, snapshot.macrocycleStatus)
    }

    @Test
    fun `bezbednosni dogadjaj i procena povrede`() {
        TodayFixtures.insert(db)
        runBlocking {
            db.injuryDao().insertSafetyEvent(InjuryTestFixtures.safetyEvent())
            db.injuryDao().insertInjuryState(
                InjuryTestFixtures.injuryState(status = InjuryStatus.ASSESSMENT_REQUIRED),
            )
        }
        val snapshot = read().snapshot
        assertTrue(snapshot.unresolvedSafetyEvent)
        assertTrue(snapshot.assessmentRequired)
        assertFalse(snapshot.elbowMode)
    }

    @Test
    fun `razresen bezbednosni dogadjaj se ne racuna`() {
        TodayFixtures.insert(db)
        runBlocking {
            db.injuryDao().insertSafetyEvent(InjuryTestFixtures.safetyEvent(resolvedAt = MacrocycleFixtures.NOW))
        }
        assertFalse(read().snapshot.unresolvedSafetyEvent)
    }

    @Test
    fun `otvoreni predlozi svih vrsta nose prioritete iz DB 5_1`() {
        val world = TodayFixtures.insert(db)
        runBlocking {
            val rule = world.base.ruleConfig
            val injury = db.injuryDao().insertInjuryState(InjuryTestFixtures.injuryState())
            db.injuryDao().insertPhaseDecision(InjuryTestFixtures.phaseDecision(injury, rule))
            db.injuryDao().insertRecoveryPhase(
                InjuryTestFixtures
                    .recoveryPhase(world.base.cycle, rule, "2026-11-23", "2026-11-29")
                    .copy(status = RecoveryStatus.PROPOSED, openMarker = EntityMarkers.ONE),
            )
            db.testDao().insertTrainingMaxRevision(MacrocycleFixtures.trainingMax(rule))
            db.planDao().insertPlanVersion(PlanFixtures.newVersion(world.base, revisionNo = 2))
            db.injuryDao().insertAccessoryProgress(InjuryTestFixtures.accessory(rule))
            db.macrocycleDao().insertMacrocycleRevision(MacrocycleFixtures.revision(world.base.macrocycle, rule, 2))
        }

        val proposals = read().snapshot.openProposals

        assertEquals(
            listOf(
                OpenProposal("phase_decision", 1),
                OpenProposal("recovery_phase", 2),
                OpenProposal("training_max_revision", 3),
                OpenProposal("plan_version", 4),
                OpenProposal("accessory_progress", 5),
                OpenProposal("macrocycle_revision", 6),
            ),
            proposals,
        )
        assertTrue(read().view.openPlanVersionId != null)
    }

    @Test
    fun `potvrdjen predlog ne ostaje otvoren`() {
        val world = TodayFixtures.insert(db)
        runBlocking {
            db.planDao().insertPlanVersion(
                PlanFixtures.newVersion(world.base, revisionNo = 2, status = DecisionStatus.CONFIRMED),
            )
        }
        assertTrue(read().snapshot.openProposals.isEmpty())
    }

    @Test
    fun `lakat rezim, jutarnji bol i upozorenje`() {
        val world = TodayFixtures.insert(db)
        val yesterday = TODAY.minusDays(1)
        TodayFixtures.session(db, world, yesterday, SessionStatus.COMPLETED)
        runBlocking {
            val injury = db.injuryDao().insertInjuryState(InjuryTestFixtures.injuryState())
            db.injuryDao().insertPainLog(
                InjuryTestFixtures.painLog(yesterday, PainMoment.TOKOM, score = 5, injuryStateId = injury),
            )
        }

        val snapshot = read().snapshot

        assertTrue(snapshot.elbowMode)
        assertEquals(listOf(yesterday), snapshot.missingMorningPainDates)
        assertTrue(snapshot.elbowWarning)
    }

    @Test
    fun `sutradan unos uklanja nedostajuci datum, nizak bol nije upozorenje`() {
        val world = TodayFixtures.insert(db)
        val yesterday = TODAY.minusDays(1)
        TodayFixtures.session(db, world, yesterday, SessionStatus.COMPLETED)
        runBlocking {
            val injury = db.injuryDao().insertInjuryState(InjuryTestFixtures.injuryState())
            db.injuryDao().insertPainLog(
                InjuryTestFixtures.painLog(yesterday, PainMoment.SUTRADAN, score = 2, injuryStateId = injury),
            )
        }

        val snapshot = read().snapshot

        assertTrue(snapshot.missingMorningPainDates.isEmpty())
        assertFalse(snapshot.elbowWarning)
    }

    @Test
    fun `dan testa je gotov kad je baterija zakljucana`() {
        val world = TodayFixtures.insert(db, cycle = CycleStatus.TESTING, dayType = DayType.TEST)
        assertEquals(DayType.TEST, read().snapshot.todayDayType)
        assertNull(read().snapshot.todaySessionStatus)

        runBlocking {
            val battery =
                db.testDao().insertTestBattery(
                    MacrocycleFixtures.battery(world.base.cycle, TestBatteryKind.INITIAL, TestBatteryStatus.LOCKED),
                )
            val cycle = checkNotNull(db.cycleDao().cycle(world.base.cycle))
            db.cycleDao().setInitialBattery(cycle.id, cycle.version, battery)
        }

        val snapshot = read().snapshot
        assertEquals(SessionStatus.COMPLETED, snapshot.todaySessionStatus)
        assertTrue(snapshot.postWorkoutDone)
    }

    @Test
    fun `retest u toku je spreman dok baterija nije zakljucana, posle toga ceka evaluaciju`() {
        val world =
            TodayFixtures.insert(
                db,
                cycle = CycleStatus.RETESTING,
                dayType = DayType.ODMOR,
                weekKind = WeekKind.RETEST,
            )
        TodayFixtures.addDay(db, world, TODAY.plusDays(1), DayType.TEST)

        val before = read()
        assertTrue(before.snapshot.retestReady)
        assertFalse(before.snapshot.cycleEndPending)
        assertEquals(TODAY.plusDays(1), before.view.nextTestDate)

        runBlocking {
            val battery =
                db.testDao().insertTestBattery(
                    MacrocycleFixtures.battery(world.base.cycle, TestBatteryKind.RETEST, TestBatteryStatus.LOCKED),
                )
            val cycle = checkNotNull(db.cycleDao().cycle(world.base.cycle))
            db.cycleDao().setRetestBattery(cycle.id, cycle.version, battery)
        }

        val after = read()
        assertFalse(after.snapshot.retestReady)
        assertTrue(after.snapshot.cycleEndPending)
        assertEquals(world.base.cycle, after.view.evaluationCycleId)
    }

    @Test
    fun `zavrsen ciklus bez aktivnog sledeceg ceka evaluaciju`() {
        val world = TodayFixtures.insert(db, cycle = CycleStatus.COMPLETED, dayType = DayType.ODMOR)
        val state = read()
        assertEquals(CycleStatus.COMPLETED, state.snapshot.cycleStatus)
        assertTrue(state.snapshot.cycleEndPending)
        assertEquals(world.base.cycle, state.view.evaluationCycleId)
        assertNull(state.view.cycle)
    }

    @Test
    fun `unos posle treninga se prepoznaje po RPE ili bolu posle treninga`() {
        val world = TodayFixtures.insert(db)
        val session = TodayFixtures.session(db, world, status = SessionStatus.COMPLETED)
        assertFalse(read().snapshot.postWorkoutDone)

        runBlocking {
            db.injuryDao().insertPainLog(
                InjuryTestFixtures.painLog(TODAY, PainMoment.POSLE, score = 1).copy(sessionId = session.id),
            )
        }
        assertTrue(read().snapshot.postWorkoutDone)
    }

    @Test
    fun `sesija sa RPE je unos posle treninga`() {
        val world = TodayFixtures.insert(db)
        TodayFixtures.session(db, world, status = SessionStatus.COMPLETED, rpe = 7)
        assertTrue(read().snapshot.postWorkoutDone)
    }

    @Test
    fun `izmene danas dolaze iz sesije i iz revizije plana, bez duplikata razloga`() {
        val world = TodayFixtures.insert(db)
        val session = TodayFixtures.session(db, world)
        assertFalse(read().snapshot.planChangedToday)

        TodayFixtures.adjustment(db, world, ReasonCode.READINESS_YELLOW_SINGLE, session)
        TodayFixtures.adjustment(db, world, ReasonCode.READINESS_YELLOW_SINGLE)

        val state = read()
        assertTrue(state.snapshot.planChangedToday)
        assertEquals(listOf(ReasonCode.READINESS_YELLOW_SINGLE), state.view.adjustments.map { it.reason })
    }

    @Test
    fun `izmene zbrajaju uklonjene serije po razlogu`() {
        val world = TodayFixtures.insert(db)
        val session = TodayFixtures.session(db, world)
        TodayFixtures.adjustment(db, world, ReasonCode.READINESS_YELLOW_MULTI, session, Dose(sets = 4), Dose(sets = 3))
        TodayFixtures.adjustment(db, world, ReasonCode.READINESS_YELLOW_MULTI, session, Dose(sets = 3), Dose(sets = 2))
        TodayFixtures.adjustment(db, world, ReasonCode.LOCAL_PAIN, session)

        val adjustments = read().view.adjustments.associate { it.reason to it.args }

        assertEquals(mapOf("sets" to "2"), adjustments[ReasonCode.READINESS_YELLOW_MULTI])
        assertEquals(emptyMap<String, String>(), adjustments[ReasonCode.LOCAL_PAIN])
    }

    @Test
    fun `backup cinjenice prolaze u snapshot`() {
        TodayFixtures.insert(db)
        val last = LocalDate.parse("2026-11-01")
        val snapshot = read(BackupFacts(lastSuccess = last, lastAttemptFailed = true)).snapshot
        assertEquals(last, snapshot.lastBackupSuccess)
        assertTrue(snapshot.backupFailed)
    }

    private fun readiness(date: LocalDate) =
        ReadinessLogEntity(
            localDate = date,
            status = ReadinessStatus.GREEN,
            inputCompletenessPct = 100,
            engineVersion = "test",
            ruleConfigId = checkRule(),
            createdAt = MacrocycleFixtures.NOW,
            updatedAt = MacrocycleFixtures.NOW,
        )

    private fun checkRule(): Long = runBlocking { checkNotNull(db.profileDao().ruleConfigs().firstOrNull()).id }
}
