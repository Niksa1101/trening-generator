package dev.trening.app.feature.wizard

import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.test.TestDayLoad
import dev.trening.app.feature.test.TestDayRepository
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.data.repo.TodayReader
import dev.trening.data.repo.WizardCompletionRepository
import dev.trening.data.repo.WizardDraftRepository
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.WizardStep
import dev.trening.engine.today.BannerKind
import dev.trening.engine.today.NextActionKind
import dev.trening.engine.today.resolveNextAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WizardCompletionTest {
    private val clock = FakeAppClock()
    private lateinit var database: TreningDatabase

    @Before
    fun createDatabase() {
        database = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun `proposal alternatives preserve priorities and can extend a short horizon`() {
        val payload =
            readyWizardPayload().copy(
                horizon = HorizonAnswers(weeks = 12, startDateText = StartDate.formatInput(clock.today())),
            )
        val original = checkNotNull(payload.proposal(clock.today()))
        assertNotNull(original.plan.horizonWarning)
        val alternate =
            checkNotNull(payload.copy(firstGoal = Goal.IZGLED, extendHorizon = true).proposal(clock.today()))
        assertEquals(
            Goal.IZGLED,
            alternate.plan.cycles
                .first()
                .goal,
        )
        assertEquals(original.plan.priorities, alternate.plan.priorities)
        assertTrue(alternate.plan.totalWeeks > original.plan.totalWeeks)
        assertTrue(alternate.canConfirm)
        assertTrue(alternate.calibrating)
    }

    @Test
    fun `double confirmation is idempotent and rollback leaves the original draft`() {
        runBlocking {
            val payload =
                readyWizardPayload().copy(
                    state = StateAnswers(elbowInjury = true, limitations = setOf(Limitation.NO_DIPS)),
                    tolerated = listOf(ToleratedEntry(ExerciseCode.ZGIB, repsPerSet = 5, totalPerSession = 20)),
                    muscles = MuscleAnswers(confirmed = true),
                )
            val drafts = WizardDraftRepository(database, clock::now)
            val draft = drafts.save(WizardStep.PROPOSAL, WizardPayloadCodec.encode(payload))
            val repository = WizardCompletionRepository(database)
            val request =
                payload.confirmation(
                    draft,
                    checkNotNull(payload.proposal(clock.today())),
                    clock.now(),
                    clock.today(),
                    clock.zone().id,
                )

            assertThrows(CancellationException::class.java) {
                runBlocking {
                    database.withTransaction {
                        repository.complete(request)
                        throw CancellationException("simulate process loss before commit")
                    }
                }
            }
            assertNull(database.profileDao().trainingProfile())
            assertNull(database.macrocycleDao().activeMacrocycle())
            assertNull(database.cycleDao().activeCycle())
            assertNull(database.injuryDao().activeInjury(BodyRegion.ELBOW))
            assertEquals(WizardStep.PROPOSAL, drafts.load()?.step)
            assertNull(database.auditDao().stateTransitionByKey(draft.completionKey))

            val one = async { repository.complete(request) }
            val two = async { repository.complete(request) }
            val id = one.await()
            assertEquals(id, two.await())
            assertEquals(MacrocycleStatus.ACTIVE, database.macrocycleDao().activeMacrocycle()?.status)
            val revision = checkNotNull(database.macrocycleDao().currentRevision(id))
            assertEquals(100, revision.priorityMaxPct + revision.priorityIzgledPct + revision.priorityIzdrzljivostPct)
            val cycle = checkNotNull(database.cycleDao().activeCycle())
            assertEquals(CycleStatus.TESTING, cycle.status)
            assertEquals(1, database.testDao().batteriesOfCycle(cycle.id).size)
            val injury = checkNotNull(database.injuryDao().activeInjury(BodyRegion.ELBOW))
            assertEquals(ElbowPhase.L0, injury.currentLPhase)
            assertEquals(2, database.injuryDao().confirmedPhaseDecisions(injury.id).size)
            assertEquals(1, database.profileDao().currentToleratedReferences().size)
            assertEquals(1, database.profileDao().userRestrictions().size)
            assertEquals(WizardStep.BACKUP, drafts.load()?.step)
            assertEquals(WizardStep.BACKUP, drafts.save(WizardStep.PROPOSAL, "{}").step)

            repository.finishBackup(draft.completionKey)
            assertNull(drafts.load())
            assertEquals(id, repository.complete(request))
        }
    }

    @Test
    fun `completion with backup deferred exposes a real initial test from the battery`() {
        runBlocking {
            val payload = readyWizardPayload()
            val draft =
                WizardDraftRepository(
                    database,
                    clock::now,
                ).save(WizardStep.PROPOSAL, WizardPayloadCodec.encode(payload))
            val proposal = checkNotNull(payload.proposal(clock.today()))
            val completion = WizardCompletionRepository(database)
            completion.complete(payload.confirmation(draft, proposal, clock.now(), clock.today(), clock.zone().id))
            val reader = TodayReader(database)
            val start = proposal.input.startDate
            assertEquals(NextActionKind.CONTINUE_SETUP, resolveNextAction(reader.read(start).snapshot, start).kind)
            completion.finishBackup(draft.completionKey)
            val scheduled = (0L..6L).map { start.plusDays(it) }.first { reader.read(it).snapshot.initialTestScheduled }
            val action = resolveNextAction(reader.read(scheduled).snapshot, scheduled)
            assertEquals(NextActionKind.TEST, action.kind)
            assertTrue(BannerKind.BACKUP_OVERDUE in action.banners)
            val result = TestDayRepository(SessionContainer(database), clock).load(scheduled)
            assertTrue(result is TestDayLoad.Ready)
            assertFalse((result as TestDayLoad.Ready).model.cards.isEmpty())
        }
    }
}

internal fun readyWizardPayload(): WizardPayload =
    WizardPayload(goals = GoalsAnswers(answers = mapOf(Goal.MAX to 4, Goal.IZDRZLJIVOST to 1, Goal.IZGLED to 2)))
