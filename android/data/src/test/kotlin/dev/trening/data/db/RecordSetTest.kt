package dev.trening.data.db

import android.database.sqlite.SQLiteConstraintException
import dev.trening.data.db.entity.RuleConfigEntity
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.PlanLayer
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SkipReason
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RecordSetTest {
    private lateinit var db: TreningDatabase
    private lateinit var world: PlanFixtures.World
    private lateinit var recorder: RecordSet
    private val now = PlanFixtures.NOW

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        world = PlanFixtures.insertWorld(db)
        recorder = RecordSet(db)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `duplicate taps start once and corrections preserve first log time and target`() {
        runBlocking {
            val first = async { record() }
            val second = async { record() }
            assertEquals(first.await().id, second.await().id)
            val later = now.plusSeconds(10)
            val corrected = recorder.record(world.session, world.snapshotItem, 0, SetPerformance(actualReps = 3), later)
            assertEquals(5, corrected.targetReps)
            assertEquals(3, corrected.actualReps)
            assertEquals(now, corrected.loggedAt)
            assertEquals(later, corrected.updatedAt)
            assertEquals(listOf(corrected), db.sessionDao().setLogsOfSession(world.session))
            val session = checkNotNull(db.sessionDao().session(world.session))
            assertEquals(SessionStatus.IN_PROGRESS, session.status)
            assertEquals(now, session.startedAt)
            assertEquals(2, session.version)
            assertEquals(
                "session_started",
                db
                    .auditDao()
                    .auditLogFor(AuditEntity.SESSION, session.id)
                    .single()
                    .event,
            )
            assertEquals(
                "in_progress",
                db
                    .auditDao()
                    .stateTransitionsFor(AuditEntity.SESSION, session.id)
                    .single()
                    .toState,
            )
        }
    }

    @Test
    fun `foreign and plan items invalid indices and reasonless skips are rejected before start`() {
        runBlocking {
            val foreignSession =
                db.sessionDao().insertSession(
                    PlanFixtures.newSession(world.base, world.day2, PlanFixtures.DAY2),
                )
            val foreignDay =
                db.planDao().insertPlanDay(
                    PlanFixtures.newDay(world.version, world.week, world.base.cycle, PlanFixtures.DAY2).copy(
                        layer = PlanLayer.SESSION,
                        sessionId = foreignSession,
                    ),
                )
            val foreignBlock = db.planDao().insertPlanBlock(PlanFixtures.newBlock(foreignDay))
            val foreignItem = db.planDao().insertPlanItem(PlanFixtures.newItem(foreignBlock))
            expectFailure<IllegalArgumentException> { record(itemId = foreignItem) }
            expectFailure<IllegalArgumentException> { record(itemId = world.item) }
            expectFailure<IllegalArgumentException> { record(index = -1) }
            expectFailure<IllegalArgumentException> { record(index = 3) }
            expectFailure<IllegalArgumentException> { record(performance = SetPerformance(done = false)) }
            assertStillPlanned()
            val skipped = record(performance = SetPerformance(done = false, skipReason = SkipReason.TIME))
            assertEquals(SkipReason.TIME, skipped.skipReason)
        }
    }

    @Test
    fun `engine counts TH BH parts and exact safety stop index is rejected`() {
        runBlocking {
            val plan = db.planDao()
            val block =
                plan.insertPlanBlock(
                    PlanFixtures.newBlock(world.snapshotDay, position = 1).copy(kind = BlockKind.TH_BH, sets = 2),
                )
            val item =
                plan.insertPlanItem(
                    PlanFixtures.newItem(block).copy(
                        reps = null,
                        repsSchemeJson = "[7,4,2]",
                        cancelledFromSet = 4,
                        cancelReasonCode = ReasonCode.SAFETY_STOP,
                    ),
                )
            expectFailure<IllegalArgumentException> { record(itemId = item, index = 4) }
            assertStillPlanned()
            assertEquals(7, record(itemId = item, index = 3).targetReps)
            expectFailure<IllegalArgumentException> { record(itemId = item, index = 5) }
            assertEquals(listOf(3), db.sessionDao().setLogsOfSession(world.session).map { it.setIndex })
        }
    }

    @Test
    fun `all closed states reject even a valid correction`() {
        runBlocking {
            val first = record()
            for (status in listOf("completed", "partial", "skipped")) {
                PlanFixtures.setSessionStatus(db.openHelper.writableDatabase, world.session, status)
                expectFailure<IllegalArgumentException> { record(performance = SetPerformance(actualReps = 9)) }
                assertEquals(listOf(first), db.sessionDao().setLogsOfSession(world.session))
            }
            assertEquals(1L, db.auditDao().auditLogCount())
        }
    }

    @Test
    fun `database error after start rolls back transition audit and set`() {
        runBlocking {
            expectFailure<SQLiteConstraintException> { record(performance = SetPerformance(actualReps = 1000)) }
            assertStillPlanned()
            assertEquals(5, record().targetReps)
        }
    }

    @Test
    fun `first tap copies the current plan atomically and repeat tap reuses its snapshot`() {
        runBlocking {
            val plan = db.planDao()
            plan.activateDaysOfVersion(world.version)
            val block = plan.insertPlanBlock(PlanFixtures.newBlock(world.day2))
            val sourceItem = plan.insertPlanItem(PlanFixtures.newItem(block))
            expectFailure<IllegalArgumentException> { recordFromPlan(world.item) }
            expectFailure<SQLiteConstraintException> { recordFromPlan(sourceItem, SetPerformance(actualReps = 1000)) }
            assertNull(db.sessionDao().sessionOn(PlanFixtures.DAY2))
            assertEquals(0L, db.auditDao().auditLogCount())

            val first = async { recordFromPlan(sourceItem) }
            val second = async { recordFromPlan(sourceItem) }
            val saved = first.await()
            assertEquals(saved.id, second.await().id)
            assertNotEquals(sourceItem, saved.planItemId)
            assertEquals(5, saved.targetReps)
            val session = checkNotNull(db.sessionDao().sessionOn(PlanFixtures.DAY2))
            assertEquals(ReadinessStatus.MISSING, session.readinessStatus)
            assertEquals(SessionStatus.IN_PROGRESS, session.status)
            assertEquals(world.day2, db.sessionDao().snapshotDay(session.id)?.sourcePlanDayId)
            assertEquals(
                sourceItem,
                db
                    .sessionDao()
                    .snapshotItems(session.id)
                    .single()
                    .sourceItemId,
            )
            assertEquals(listOf(saved), db.sessionDao().setLogsOfSession(session.id))
            assertEquals(1L, db.auditDao().auditLogCount())
        }
    }

    @Test
    fun `first tap updates a planned session without a snapshot to the current revision`() {
        runBlocking {
            val plan = db.planDao()
            val sessions = db.sessionDao()
            val date = PlanFixtures.DAY2
            val cycle = world.base.cycle
            plan.activateDaysOfVersion(world.version)
            plan.confirmPlanVersion(world.version, 1, now, ChangeSource.ENGINE)
            val existing = PlanFixtures.newSession(world.base, world.day2, date)
            val sessionId = sessions.insertSession(existing)
            val oldBlock = plan.insertPlanBlock(PlanFixtures.newBlock(world.day2))
            val oldItem = plan.insertPlanItem(PlanFixtures.newItem(oldBlock))

            val config = RuleConfigEntity(configHash = "revised", createdAt = now)
            val ruleConfigId = db.profileDao().insertRuleConfig(config)
            val revision =
                PlanFixtures.newVersion(world.base, revisionNo = 2, effectiveFrom = date).copy(
                    engineVersion = "2.0.0",
                    ruleConfigId = ruleConfigId,
                )
            val revisionId = plan.insertPlanVersion(revision)
            val week = plan.insertPlanWeek(PlanFixtures.newWeek(revisionId, cycle))
            val day = plan.insertPlanDay(PlanFixtures.newDay(revisionId, week, cycle, date = date))
            val block = plan.insertPlanBlock(PlanFixtures.newBlock(day))
            val item = plan.insertPlanItem(PlanFixtures.newItem(block).copy(reps = 7))
            plan.supersedeCurrentDays(cycle, date, now, revisionId)
            plan.activateDaysOfVersion(revisionId)
            plan.confirmPlanVersion(revisionId, 1, now, ChangeSource.USER)

            expectFailure<IllegalArgumentException> { recordFromPlan(oldItem) }
            assertEquals(existing.copy(id = sessionId), sessions.session(sessionId))
            assertNull(sessions.snapshotDay(sessionId))

            val skipped = recordFromPlan(item, SetPerformance(done = false, skipReason = SkipReason.TIME))
            val updated = checkNotNull(sessions.session(sessionId))
            assertEquals(SessionStatus.PLANNED, updated.status)
            assertEquals(day, updated.planDayId)
            assertEquals(ReadinessStatus.MISSING, updated.readinessStatus)
            assertEquals(revision.engineVersion, updated.engineVersion)
            assertEquals(ruleConfigId, updated.ruleConfigId)
            assertEquals(day, sessions.snapshotDay(sessionId)?.sourcePlanDayId)
            assertEquals(item, sessions.snapshotItems(sessionId).single().sourceItemId)

            val firstDone = recordFromPlan(item)
            assertEquals(skipped.id, firstDone.id)
            assertEquals(7, firstDone.targetReps)
            assertEquals(SessionStatus.IN_PROGRESS, sessions.session(sessionId)?.status)
            val audit = db.auditDao().auditLogFor(AuditEntity.SESSION, sessionId).single()
            assertEquals(revision.engineVersion, audit.engineVersion)
        }
    }

    @Test
    fun `skipped set does not start the session but a closed session still rejects it`() {
        runBlocking {
            val skipped = record(performance = SetPerformance(done = false, skipReason = SkipReason.FATIGUE))
            assertEquals(SkipReason.FATIGUE, skipped.skipReason)
            assertStillPlannedWithSetLogs(1)
            record(index = 1)
            val session = checkNotNull(db.sessionDao().session(world.session))
            assertEquals(SessionStatus.IN_PROGRESS, session.status)
            PlanFixtures.setSessionStatus(db.openHelper.writableDatabase, world.session, "completed")
            expectFailure<IllegalArgumentException> {
                record(index = 2, performance = SetPerformance(done = false, skipReason = SkipReason.TIME))
            }
        }
    }

    private suspend fun assertStillPlannedWithSetLogs(count: Int) {
        val session = checkNotNull(db.sessionDao().session(world.session))
        assertEquals(SessionStatus.PLANNED, session.status)
        assertNull(session.startedAt)
        assertEquals(count, db.sessionDao().setLogsOfSession(world.session).size)
        assertEquals(0L, db.auditDao().auditLogCount())
    }

    private suspend fun record(
        itemId: Long = world.snapshotItem,
        index: Int = 0,
        performance: SetPerformance = SetPerformance(),
    ) = recorder.record(world.session, itemId, index, performance, now)

    private suspend fun recordFromPlan(
        itemId: Long,
        performance: SetPerformance = SetPerformance(),
    ) = recorder.recordFromPlan(world.base.cycle, PlanFixtures.DAY2, itemId, 0, performance, now)

    private suspend fun assertStillPlanned() {
        val session = checkNotNull(db.sessionDao().session(world.session))
        assertEquals(SessionStatus.PLANNED, session.status)
        assertEquals(1, session.version)
        assertNull(session.startedAt)
        assertTrue(db.sessionDao().setLogsOfSession(world.session).isEmpty())
        assertTrue(db.auditDao().stateTransitionsFor(AuditEntity.SESSION, world.session).isEmpty())
        assertEquals(0L, db.auditDao().auditLogCount())
    }

    private inline fun <reified T : Exception> expectFailure(block: () -> Unit) {
        val failure = runCatching { block() }.exceptionOrNull()
        assertTrue("Expected ${T::class.simpleName}, got $failure", failure is T)
    }
}
