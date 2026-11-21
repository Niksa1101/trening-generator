package dev.trening.data.db

import android.database.sqlite.SQLiteConstraintException
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.trening.data.db.entity.ReadinessLogEntity
import dev.trening.data.db.entity.RehabLogEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.engine.model.DataSource
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.RehabKind
import dev.trening.engine.model.SessionEndReason
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SkipReason
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class SessionDaoTest {
    private lateinit var db: TreningDatabase
    private lateinit var sql: SupportSQLiteDatabase
    private lateinit var w: PlanFixtures.World

    private val sessions get() = db.sessionDao()
    private val t0 = PlanFixtures.NOW
    private val t1: Instant = t0.plusSeconds(60)

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        sql = db.openHelper.writableDatabase
        w = PlanFixtures.insertWorld(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun count(query: String): Long =
        sql.query(query).use {
            check(it.moveToFirst())
            it.getLong(0)
        }

    private fun set(
        itemId: Long = w.snapshotItem,
        index: Int = 0,
        reps: Int? = 5,
        at: Instant = t0,
    ) = SetLogEntity(
        planItemId = itemId,
        sessionId = w.session,
        setIndex = index,
        targetReps = 5,
        actualReps = reps,
        loggedAt = at,
        updatedAt = at,
    )

    @Test
    fun `upsert serije je idempotentan po plan_item_id i set_index`() =
        runBlocking {
            sessions.upsertSetLog(set())
            sessions.upsertSetLog(set())
            assertEquals(1L, count("SELECT COUNT(*) FROM set_log"))

            // Ispravka iste serije menja isti red, `logged_at` i cilj ostaju od prvog upisa.
            val correction = set(reps = 4, at = t1).copy(targetReps = 9, rir = 2, loadG = 2500, techniqueOk = true)
            sessions.upsertSetLog(correction)
            val row = checkNotNull(sessions.setLog(w.snapshotItem, 0))
            assertEquals(1L, count("SELECT COUNT(*) FROM set_log"))
            assertEquals(4, row.actualReps)
            assertEquals(2, row.rir)
            assertEquals(2500, row.loadG)
            assertEquals(true, row.techniqueOk)
            assertEquals(t0, row.loggedAt)
            assertEquals(t1, row.updatedAt)
            assertEquals(5, row.targetReps)

            sessions.upsertSetLog(set(index = 1))
            assertEquals(listOf(0, 1), sessions.setLogsOfItem(w.snapshotItem).map { it.setIndex })
            assertEquals(2, sessions.setLogsOfSession(w.session).size)
        }

    @Test
    fun `upsert serije odbija stavku plan sloja i tudju sesiju`() =
        runBlocking {
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking { sessions.upsertSetLog(set(itemId = w.item)) }
            }
            assertEquals(0L, count("SELECT COUNT(*) FROM set_log"))
        }

    @Test
    fun `preskocena serija trazi razlog`() =
        runBlocking {
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking { sessions.upsertSetLog(set().copy(done = false, actualReps = 0)) }
            }
            sessions.upsertSetLog(set().copy(done = false, actualReps = 0, skipReason = SkipReason.PAIN))
            assertEquals(SkipReason.PAIN, checkNotNull(sessions.setLog(w.snapshotItem, 0)).skipReason)
        }

    @Test
    fun `serija sa upisom blokira brisanje stavke (RESTRICT)`() =
        runBlocking {
            sessions.upsertSetLog(set())
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking { sessions.deleteSnapshot(w.session) }
            }
            Unit
        }

    @Test
    fun `check-in je jedan po danu i ispravka menja isti red`() =
        runBlocking {
            fun log(energy: Int?) =
                ReadinessLogEntity(
                    localDate = PlanFixtures.DAY1,
                    energy = energy,
                    status = ReadinessStatus.GREEN,
                    inputCompletenessPct = 60,
                    engineVersion = "1.1.0",
                    ruleConfigId = w.base.ruleConfig,
                    createdAt = t0,
                    updatedAt = t0,
                )

            val first = sessions.upsertReadinessLog(log(3))
            val second = sessions.upsertReadinessLog(log(5).copy(updatedAt = t1, sleepSource = DataSource.MANUAL))
            assertEquals(first, second)
            assertEquals(1L, count("SELECT COUNT(*) FROM readiness_log"))
            val row = checkNotNull(sessions.readinessOn(PlanFixtures.DAY1))
            assertEquals(5, row.energy)
            assertEquals(t0, row.createdAt)
            assertEquals(t1, row.updatedAt)
            assertNull(sessions.readinessOn(PlanFixtures.DAY2))
        }

    @Test
    fun `rehab je jedan po datumu i vrsti`() =
        runBlocking {
            fun log(
                kind: RehabKind,
                minutes: Int?,
            ) = RehabLogEntity(localDate = PlanFixtures.DAY1, kind = kind, minutes = minutes, createdAt = t0)

            val a = sessions.upsertRehabLog(log(RehabKind.REHAB, 10))
            assertEquals(a, sessions.upsertRehabLog(log(RehabKind.REHAB, 15)))
            val b = sessions.upsertRehabLog(log(RehabKind.PREHAB, null))
            assertEquals(2L, count("SELECT COUNT(*) FROM rehab_log"))
            assertEquals(15, checkNotNull(sessions.rehabLog(PlanFixtures.DAY1, RehabKind.REHAB)).minutes)
            assertEquals(listOf(b, a), sessions.rehabLogsOn(PlanFixtures.DAY1).map { it.id })
        }

    @Test
    fun `updateSession i upiti po opsegu`() =
        runBlocking {
            val session = checkNotNull(sessions.session(w.session))
            assertEquals(SessionStatus.PLANNED, session.status)
            assertEquals(
                1,
                sessions.updateSession(session.copy(status = SessionStatus.IN_PROGRESS, startedAt = t1, version = 2)),
            )
            assertEquals(SessionStatus.IN_PROGRESS, checkNotNull(sessions.sessionOn(PlanFixtures.DAY1)).status)
            assertEquals(
                listOf(w.session),
                sessions.sessionsInRange(w.base.cycle, PlanFixtures.DAY1, PlanFixtures.DAY2).map { it.id },
            )
        }

    @Test
    fun `prelaz sesije je uslovan po verziji i cuva postojeca polja`() =
        runBlocking {
            assertEquals(
                0,
                sessions.transitionSession(
                    w.session,
                    7,
                    SessionStatus.COMPLETED,
                    t1,
                    SessionEndReason.NORMAL,
                    null,
                    t1,
                ),
            )
            assertEquals(SessionStatus.PLANNED, checkNotNull(sessions.session(w.session)).status)
            assertEquals(
                1,
                sessions.transitionSession(w.session, 1, SessionStatus.SKIPPED, null, null, SkipReason.TIME, t1),
            )
            val skipped = checkNotNull(sessions.session(w.session))
            assertEquals(SessionStatus.SKIPPED, skipped.status)
            assertEquals(SkipReason.TIME, skipped.skipReason)
            assertEquals(2, skipped.version)
            assertNull(skipped.endedAt)
            assertEquals(t1, skipped.updatedAt)
        }
}
