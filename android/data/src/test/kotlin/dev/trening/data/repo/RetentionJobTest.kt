package dev.trening.data.repo

import dev.trening.data.db.PlanFixtures
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.PlanVersionEntity
import dev.trening.engine.model.DecisionStatus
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
import java.time.Duration
import java.time.Instant

/** Nedeljna retencija (DB 7.1, T069): briše samo dane odbijenih, isteklih i zastarelih revizija starijih od 30 dana. */
@RunWith(RobolectricTestRunner::class)
class RetentionJobTest {
    private lateinit var db: TreningDatabase
    private lateinit var base: PlanFixtures.Cycle
    private val now: Instant = Instant.parse("2026-12-20T10:00:00Z")
    private val plan get() = db.planDao()

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        base = PlanFixtures.insertCycle(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    /** Revizija sa jednim danom, blokom i stavkom; [decidedDaysAgo] `null` znači da odluka nije upisana. */
    private fun version(
        revisionNo: Int,
        status: DecisionStatus,
        decidedDaysAgo: Long?,
    ): Long =
        runBlocking {
            val entity: PlanVersionEntity =
                PlanFixtures.newVersion(base, revisionNo = revisionNo, status = status).copy(
                    proposedAt = now.minus(Duration.ofDays(100)),
                    decidedAt = decidedDaysAgo?.let { now.minus(Duration.ofDays(it)) },
                )
            val id = plan.insertPlanVersion(entity)
            val week = plan.insertPlanWeek(PlanFixtures.newWeek(id, base.cycle))
            val day = plan.insertPlanDay(PlanFixtures.newDay(id, week, base.cycle))
            val block = plan.insertPlanBlock(PlanFixtures.newBlock(day))
            plan.insertPlanItem(PlanFixtures.newItem(block))
            id
        }

    private fun rows(table: String): Int =
        db.openHelper.writableDatabase.query("SELECT COUNT(*) FROM $table").use {
            check(it.moveToFirst())
            it.getInt(0)
        }

    @Test
    fun `brise samo odbijene, istekle i zastarele revizije starije od 30 dana`() =
        runBlocking {
            val baseline = version(1, DecisionStatus.CONFIRMED, 90)
            val rejectedOld = version(2, DecisionStatus.REJECTED, 31)
            val expiredOld = version(3, DecisionStatus.EXPIRED, 45)
            val obsoleteOld = version(4, DecisionStatus.OBSOLETE, 60)
            val rejectedRecent = version(5, DecisionStatus.REJECTED, 29)
            val proposed = version(6, DecisionStatus.PROPOSED, null)
            val dayRowsBefore = rows("plan_day")
            assertEquals(6, dayRowsBefore)

            val result = RetentionJob(db).pruneRevisions(now)

            assertEquals(RetentionResult(versionsPruned = 3, daysDeleted = 3), result)
            // Obrisani su dani, blokovi, stavke i nedelje samo tri revizije.
            assertEquals(3, rows("plan_day"))
            assertEquals(3, rows("plan_block"))
            assertEquals(3, rows("plan_item"))
            assertEquals(3, rows("plan_week"))
            for (id in listOf(rejectedOld, expiredOld, obsoleteOld)) {
                assertTrue(plan.daysOfVersion(id).isEmpty())
                assertEquals(now, checkNotNull(plan.planVersion(id)).prunedAt)
            }
            for (id in listOf(baseline, rejectedRecent, proposed)) {
                assertEquals(1, plan.daysOfVersion(id).size)
                assertNull(checkNotNull(plan.planVersion(id)).prunedAt)
            }
        }

    @Test
    fun `zaglavlje sa inputs_json ostaje posle retencije`() =
        runBlocking {
            val id = version(2, DecisionStatus.REJECTED, 40)
            val before = checkNotNull(plan.planVersion(id))

            RetentionJob(db).pruneRevisions(now)

            val after = checkNotNull(plan.planVersion(id))
            assertEquals(before.inputsJson, after.inputsJson)
            assertEquals(before.inputsHash, after.inputsHash)
            assertEquals(before.outputHash, after.outputHash)
            assertEquals(before.status, after.status)
            assertNotNull(after.prunedAt)
        }

    @Test
    fun `drugi prolaz ne radi nista i ne pomera pruned_at`() =
        runBlocking {
            val id = version(2, DecisionStatus.REJECTED, 40)
            val job = RetentionJob(db)
            job.pruneRevisions(now)

            val second = job.pruneRevisions(now.plus(Duration.ofDays(7)))

            assertEquals(RetentionResult(0, 0), second)
            assertEquals(now, checkNotNull(plan.planVersion(id)).prunedAt)
        }

    @Test
    fun `bez upisane odluke važi vreme predloga`() =
        runBlocking {
            val id = version(2, DecisionStatus.EXPIRED, null)

            val result = RetentionJob(db).pruneRevisions(now)

            assertEquals(1, result.versionsPruned)
            assertNotNull(checkNotNull(plan.planVersion(id)).prunedAt)
        }

    @Test
    fun `potvrdjena revizija se nikad ne brise, ma koliko stara`() =
        runBlocking {
            val id = version(1, DecisionStatus.CONFIRMED, 400)

            val result = RetentionJob(db).pruneRevisions(now)

            assertEquals(RetentionResult(0, 0), result)
            assertEquals(1, plan.daysOfVersion(id).size)
        }

    @Test
    fun `vacuum prolazi na praznoj bazi`() {
        assertTrue(RetentionJob(db).vacuum())
    }
}
