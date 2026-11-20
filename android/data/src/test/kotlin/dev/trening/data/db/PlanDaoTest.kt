package dev.trening.data.db

import android.database.sqlite.SQLiteConstraintException
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.trening.data.db.entity.PlanAdjustmentEntity
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.AdjustmentScope
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.PlanLayer
import dev.trening.engine.model.ReasonCode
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

/** DAO upiti plana (DB 3.5, 5.4) i kompozicija: kaskada, marker kolone, unique ključevi. */
@RunWith(RobolectricTestRunner::class)
class PlanDaoTest {
    private lateinit var db: TreningDatabase
    private lateinit var sql: SupportSQLiteDatabase
    private lateinit var w: PlanFixtures.World

    private val now = PlanFixtures.NOW
    private val plan get() = db.planDao()
    private val sessions get() = db.sessionDao()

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

    @Test
    fun `currentPlanDay vraca dan plan sloja sa current_marker 1 za datum`() =
        runBlocking {
            assertNull(plan.currentPlanDay(w.base.cycle, PlanFixtures.DAY1))
            assertEquals(0, plan.activateDaysOfVersion(w.version) - 2)

            val day = checkNotNull(plan.currentPlanDay(w.base.cycle, PlanFixtures.DAY1))
            assertEquals(w.day, day.id)
            assertEquals(PlanLayer.PLAN, day.layer)
            assertEquals(1, day.currentMarker)
            // Snapshot sesije nikad nije "važeći dan".
            assertEquals(w.day, checkNotNull(plan.currentPlanDayOn(PlanFixtures.DAY1)).id)
            assertNull(plan.currentPlanDay(w.base.cycle, PlanFixtures.DAY1.plusDays(5)))
            val tree = checkNotNull(plan.currentPlanDayTree(w.base.cycle, PlanFixtures.DAY1))
            assertEquals(1, tree.blocks.size)
            assertEquals(
                1,
                tree.blocks
                    .single()
                    .items.size,
            )
            assertEquals(
                listOf(
                    w.day,
                    w.day2,
                ),
                plan.currentPlanDays(w.base.cycle, PlanFixtures.DAY1, PlanFixtures.DAY2).map {
                    it.id
                },
            )
        }

    @Test
    fun `nedelja ciklusa i njeni vazeci dani`() =
        runBlocking {
            assertNull(plan.currentPlanWeek(w.base.cycle, 0))
            plan.activateDaysOfVersion(w.version)
            assertEquals(w.week, checkNotNull(plan.currentPlanWeek(w.base.cycle, 0)).id)
            assertEquals(listOf(w.day, w.day2), plan.currentWeekDays(w.base.cycle, 0).map { it.id })
            assertTrue(plan.currentWeekDays(w.base.cycle, 1).isEmpty())
            assertEquals(listOf(w.week), plan.planWeeks(w.version).map { it.id })
            assertEquals(listOf(w.day, w.day2), plan.daysOfVersion(w.version).map { it.id })
        }

    @Test
    fun `potvrda revizije od drugog dana zamenjuje samo dane od effective_from (DB 5_4)`() =
        runBlocking {
            // Korak 4-6 za baseline.
            plan.activateDaysOfVersion(w.version)
            assertEquals(1, plan.confirmPlanVersion(w.version, 1, now, ChangeSource.ENGINE))
            // Zastarela verzija: 0 redova (rejected_stale).
            assertEquals(0, plan.confirmPlanVersion(w.version, 1, now, ChangeSource.ENGINE))
            val confirmed = checkNotNull(plan.planVersion(w.version))
            assertEquals(DecisionStatus.CONFIRMED, confirmed.status)
            assertNull(confirmed.openMarker)
            assertEquals(2, confirmed.version)

            // Revizija 2 od DAY2; jedan otvoren predlog po ciklusu.
            val v2 =
                plan.insertPlanVersion(
                    PlanFixtures.newVersion(w.base, revisionNo = 2, effectiveFrom = PlanFixtures.DAY2),
                )
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking { plan.insertPlanVersion(PlanFixtures.newVersion(w.base, revisionNo = 3)) }
            }
            assertEquals(v2, checkNotNull(plan.openProposal(w.base.cycle)).id)
            val week2 = plan.insertPlanWeek(PlanFixtures.newWeek(v2, w.base.cycle))
            val day2v2 = plan.insertPlanDay(PlanFixtures.newDay(v2, week2, w.base.cycle, date = PlanFixtures.DAY2))

            assertEquals(1, plan.supersedeCurrentDays(w.base.cycle, PlanFixtures.DAY2, now, v2))
            assertEquals(1, plan.activateDaysOfVersion(v2))
            assertEquals(1, plan.confirmPlanVersion(v2, 1, now, ChangeSource.USER))

            assertEquals(w.day, checkNotNull(plan.currentPlanDay(w.base.cycle, PlanFixtures.DAY1)).id)
            assertEquals(day2v2, checkNotNull(plan.currentPlanDay(w.base.cycle, PlanFixtures.DAY2)).id)
            val replaced = checkNotNull(plan.planDay(w.day2))
            assertNull(replaced.currentMarker)
            assertEquals(v2, replaced.supersededByVersionId)
            assertEquals(now, replaced.supersededAt)
            // Zamenjen dan ostaje u istoriji.
            assertEquals(listOf(w.day, w.day2), plan.daysOfVersion(w.version).map { it.id })
            assertNull(plan.openProposal(w.base.cycle))
            // Nedelja: red najnovije verzije sa važećim danom.
            assertEquals(week2, checkNotNull(plan.currentPlanWeek(w.base.cycle, 0)).id)
            assertEquals(listOf(w.day, day2v2), plan.currentWeekDays(w.base.cycle, 0).map { it.id })
            assertEquals(listOf(w.version, v2), plan.planVersionsOfCycle(w.base.cycle).map { it.id })
            assertEquals(w.version, checkNotNull(plan.baseline(w.base.cycle)).id)
        }

    @Test
    fun `snapshot sesije se cita kao dan sa blokovima i stavkama`() =
        runBlocking {
            val snapshot = checkNotNull(sessions.snapshotOfSession(w.session))
            assertEquals(w.snapshotDay, snapshot.day.id)
            assertEquals(PlanLayer.SESSION, snapshot.day.layer)
            assertEquals(w.session, snapshot.day.sessionId)
            assertEquals(w.day, snapshot.day.sourcePlanDayId)
            assertEquals(
                listOf(w.snapshotItem),
                snapshot.blocks
                    .single()
                    .items
                    .map { it.id },
            )
            assertEquals(listOf(w.snapshotItem), sessions.snapshotItems(w.session).map { it.id })
            assertEquals(w.snapshotDay, checkNotNull(sessions.snapshotDay(w.session)).id)
            // Plan sloj nema snapshot niti "snapshot sesije" za drugi dan.
            assertNull(sessions.snapshotDay(w.session + 100))
            assertEquals(w.session, checkNotNull(sessions.sessionOn(PlanFixtures.DAY1)).id)
            assertNull(sessions.sessionOn(PlanFixtures.DAY2))
        }

    @Test
    fun `izmene jednog dana obuhvataju dan blokove stavke i izmene sesije`() =
        runBlocking {
            fun adj(
                sessionId: Long? = null,
                versionId: Long? = null,
                dayId: Long? = null,
                blockId: Long? = null,
                itemId: Long? = null,
            ) = PlanAdjustmentEntity(
                sessionId = sessionId,
                planVersionId = versionId,
                scope = AdjustmentScope.ITEM,
                action = AdjustmentAction.REDUCE_SETS,
                planDayId = dayId,
                planBlockId = blockId,
                planItemId = itemId,
                reasonCode = ReasonCode.USER_REDUCE,
                source = ChangeSource.USER,
                createdAt = now,
            )
            val onItem = sessions.insertPlanAdjustment(adj(sessionId = w.session, itemId = w.snapshotItem))
            val onBlock = sessions.insertPlanAdjustment(adj(sessionId = w.session, blockId = w.snapshotBlock))
            val onSession = sessions.insertPlanAdjustment(adj(sessionId = w.session))
            val onPlanDay = sessions.insertPlanAdjustment(adj(versionId = w.version, dayId = w.day))
            val onOtherDay = sessions.insertPlanAdjustment(adj(versionId = w.version, dayId = w.day2))

            assertEquals(
                listOf(onItem, onBlock, onSession),
                sessions.adjustmentsOfDay(w.snapshotDay).map { it.id },
            )
            assertEquals(listOf(onPlanDay), sessions.adjustmentsOfDay(w.day).map { it.id })
            assertEquals(listOf(onOtherDay), sessions.adjustmentsOfDay(w.day2).map { it.id })
            assertEquals(listOf(onItem, onBlock, onSession), sessions.adjustmentsOfSession(w.session).map { it.id })
            assertEquals(listOf(onPlanDay, onOtherDay), sessions.adjustmentsOfVersion(w.version).map { it.id })
        }

    @Test
    fun `regeneracija neodradjenog snapshot-a brise dan blokove stavke i izmene`() =
        runBlocking {
            sessions.insertPlanAdjustment(
                PlanAdjustmentEntity(
                    sessionId = w.session,
                    scope = AdjustmentScope.ITEM,
                    action = AdjustmentAction.REDUCE_SETS,
                    planItemId = w.snapshotItem,
                    reasonCode = ReasonCode.USER_REDUCE,
                    source = ChangeSource.USER,
                    createdAt = now,
                ),
            )
            assertEquals(1, sessions.deleteSnapshot(w.session))
            assertEquals(0L, count("SELECT COUNT(*) FROM plan_day WHERE layer = 'session'"))
            // Blok i stavka snapshot-a su otišli kaskadno; plan sloj (izvor) je netaknut.
            assertEquals(1L, count("SELECT COUNT(*) FROM plan_block"))
            assertEquals(1L, count("SELECT COUNT(*) FROM plan_item"))
            assertEquals(0L, count("SELECT COUNT(*) FROM plan_adjustment WHERE plan_item_id IS NOT NULL"))
            assertEquals(1L, count("SELECT COUNT(*) FROM session"))
        }

    @Test
    fun `kaskada verzije brise nedelje dane blokove stavke i izmene, a sesija je RESTRICT`() =
        runBlocking {
            // Verzija sa sesijom se ne briše (session -> plan_day RESTRICT, DB 1.7).
            assertThrows(SQLiteConstraintException::class.java) {
                sql.execSQL("DELETE FROM plan_version WHERE id = ${w.version}")
            }
            // Odbačen predlog bez izvršenja nestaje sa celom kompozicijom.
            val v2 =
                plan.insertPlanVersion(
                    PlanFixtures.newVersion(w.base, revisionNo = 2, status = DecisionStatus.REJECTED),
                )
            val week = plan.insertPlanWeek(PlanFixtures.newWeek(v2, w.base.cycle))
            val day = plan.insertPlanDay(PlanFixtures.newDay(v2, week, w.base.cycle))
            val block = plan.insertPlanBlock(PlanFixtures.newBlock(day))
            plan.insertPlanItem(PlanFixtures.newItem(block))
            sessions.insertPlanAdjustment(
                PlanAdjustmentEntity(
                    planVersionId = v2,
                    scope = AdjustmentScope.WEEK,
                    action = AdjustmentAction.REDUCE_SETS,
                    planDayId = day,
                    reasonCode = ReasonCode.USER_REDUCE,
                    source = ChangeSource.USER,
                    createdAt = now,
                ),
            )
            val before = count("SELECT COUNT(*) FROM plan_item")
            sql.execSQL("DELETE FROM plan_version WHERE id = $v2")
            assertEquals(before - 1, count("SELECT COUNT(*) FROM plan_item"))
            assertEquals(0L, count("SELECT COUNT(*) FROM plan_week WHERE plan_version_id = $v2"))
            assertEquals(0L, count("SELECT COUNT(*) FROM plan_day WHERE plan_version_id = $v2"))
            assertEquals(0L, count("SELECT COUNT(*) FROM plan_adjustment WHERE plan_version_id = $v2"))
            assertEquals(1L, count("SELECT COUNT(*) FROM cycle"))
        }

    @Test
    fun `retencija brise dane odbijene revizije, zaglavlje ostaje sa pruned_at`() =
        runBlocking {
            val v2 =
                plan.insertPlanVersion(
                    PlanFixtures.newVersion(w.base, revisionNo = 2, status = DecisionStatus.REJECTED),
                )
            val week = plan.insertPlanWeek(PlanFixtures.newWeek(v2, w.base.cycle))
            val day = plan.insertPlanDay(PlanFixtures.newDay(v2, week, w.base.cycle))
            plan.insertPlanBlock(PlanFixtures.newBlock(day))
            assertEquals(1, plan.deleteDaysOfVersion(v2))
            assertEquals(1, plan.markPlanVersionPruned(v2, now))
            assertEquals(now, checkNotNull(plan.planVersion(v2)).prunedAt)
            assertTrue(plan.daysOfVersion(v2).isEmpty())
            assertNotNull(plan.planVersion(v2))
        }

    @Test
    fun `current_marker je jedinstven po ciklusu i datumu`() =
        runBlocking {
            sql.execSQL("UPDATE plan_day SET current_marker = 1 WHERE id = ${w.day}")
            val v2 =
                plan.insertPlanVersion(
                    PlanFixtures.newVersion(w.base, revisionNo = 2, status = DecisionStatus.REJECTED),
                )
            val week = plan.insertPlanWeek(PlanFixtures.newWeek(v2, w.base.cycle))
            // Drugi dan za isti datum bez markera je dozvoljen (NULL se u unique indeksu razlikuju).
            plan.insertPlanDay(PlanFixtures.newDay(v2, week, w.base.cycle))
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking { plan.insertPlanDay(PlanFixtures.newDay(v2, week, w.base.cycle, marker = 1)) }
            }
            // Drugi datum može da ima svoj važeći dan.
            plan.insertPlanDay(PlanFixtures.newDay(v2, week, w.base.cycle, date = PlanFixtures.DAY2, marker = 1))
            Unit
        }

    @Test
    fun `jedan trening dnevno i jedan check-in po danu`() =
        runBlocking {
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking { sessions.insertSession(PlanFixtures.newSession(w.base, w.day2, PlanFixtures.DAY1)) }
            }
            sessions.insertSession(PlanFixtures.newSession(w.base, w.day2, PlanFixtures.DAY2))
            // `readiness_log` i `rehab_log` su unique po prirodnom ključu (idempotentan upsert, SessionDaoTest).
            val unique = { table: String ->
                count(
                    "SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND tbl_name = '$table' AND sql LIKE 'CREATE UNIQUE%'",
                )
            }
            assertTrue(unique("readiness_log") >= 1)
            assertTrue(unique("rehab_log") >= 1)
        }
}
