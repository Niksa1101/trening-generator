package dev.trening.data.db

import android.database.sqlite.SQLiteConstraintException
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.trening.engine.model.ChangeSource
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** `imm_*`: potvrđena revizija i započet snapshot sesije su nepromenljivi (D91), osim izričitih izuzetaka. */
@RunWith(RobolectricTestRunner::class)
class PlanImmutabilityTest {
    private lateinit var db: TreningDatabase
    private lateinit var sql: SupportSQLiteDatabase
    private lateinit var w: PlanFixtures.World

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

    private fun assertAborts(
        check: String,
        statement: String,
    ) {
        val error = assertThrows(statement, SQLiteConstraintException::class.java) { sql.execSQL(statement) }
        assertTrue("$statement: ${error.message}", error.message.orEmpty().contains(check))
    }

    private fun count(query: String): Long =
        sql.query(query).use {
            check(it.moveToFirst())
            it.getLong(0)
        }

    @Test
    fun `neodradjen snapshot se slobodno menja i regenerise`() {
        for (status in listOf("planned", "ready", "adjusted")) {
            PlanFixtures.setSessionStatus(sql, w.session, status)
            sql.execSQL("UPDATE plan_item SET reps = 6 WHERE id = ${w.snapshotItem}")
            sql.execSQL("UPDATE plan_block SET label = 'x' WHERE id = ${w.snapshotBlock}")
            sql.execSQL("UPDATE plan_day SET title = 'x' WHERE id = ${w.snapshotDay}")
        }
        runBlocking { assertEquals(1, db.sessionDao().deleteSnapshot(w.session)) }
        assertEquals(0L, count("SELECT COUNT(*) FROM plan_item WHERE id = ${w.snapshotItem}"))
    }

    @Test
    fun `zapocet snapshot je nepromenljiv osim bezbednosnog prekida serija`() {
        for (status in listOf("in_progress", "completed", "partial", "skipped")) {
            PlanFixtures.setSessionStatus(sql, w.session, status)
            assertAborts("imm_plan_item_session_started", "UPDATE plan_item SET reps = 9 WHERE id = ${w.snapshotItem}")
            assertAborts(
                "imm_plan_item_session_started",
                "UPDATE plan_item SET note = 'x' WHERE id = ${w.snapshotItem}",
            )
            assertAborts(
                "imm_plan_block_session_started",
                "UPDATE plan_block SET sets = 4 WHERE id = ${w.snapshotBlock}",
            )
            assertAborts("imm_plan_day_session_started", "UPDATE plan_day SET title = 'x' WHERE id = ${w.snapshotDay}")
            // Brisanje (regeneracija) započetog snapshot-a nije dozvoljeno.
            assertAborts("imm_plan_item_session_started_delete", "DELETE FROM plan_item WHERE id = ${w.snapshotItem}")
            assertAborts(
                "imm_plan_block_session_started_delete",
                "DELETE FROM plan_block WHERE id = ${w.snapshotBlock}",
            )
            assertAborts("imm_plan_day_session_started_delete", "DELETE FROM plan_day WHERE id = ${w.snapshotDay}")
            // Izuzetak: bezbednosni prekid budućih serija.
            sql.execSQL(
                "UPDATE plan_item SET cancelled_from_set = 2, cancel_reason_code = 'safety_stop' WHERE id = ${w.snapshotItem}",
            )
            sql.execSQL(
                "UPDATE plan_item SET cancelled_from_set = NULL, cancel_reason_code = NULL WHERE id = ${w.snapshotItem}",
            )
            // Plan sloj (odobren dan) nije snapshot: svoja pravila.
            sql.execSQL("UPDATE plan_item SET reps = 7 WHERE id = ${w.item}")
        }
        assertEquals(1L, count("SELECT COUNT(*) FROM plan_item WHERE id = ${w.snapshotItem} AND reps = 5"))
    }

    @Test
    fun `zapocet snapshot prima nove izmene doze (insert nije izmena snapshot-a)`() {
        PlanFixtures.setSessionStatus(sql, w.session, "in_progress")
        sql.execSQL(
            "INSERT INTO plan_adjustment (session_id, plan_item_id, scope, action, reason_code, source, created_at) " +
                "VALUES (${w.session}, ${w.snapshotItem}, 'item', 'stop_remaining', 'safety_stop', 'safety', 1)",
        )
        assertEquals(1L, count("SELECT COUNT(*) FROM plan_adjustment"))
    }

    @Test
    fun `potvrdjena revizija menja samo pruned_at`() =
        runBlocking {
            val plan = db.planDao()
            plan.activateDaysOfVersion(w.version)
            assertEquals(1, plan.confirmPlanVersion(w.version, 1, PlanFixtures.NOW, ChangeSource.ENGINE))

            assertAborts(
                "imm_plan_version_confirmed",
                "UPDATE plan_version SET explanation = 'x' WHERE id = ${w.version}",
            )
            assertAborts(
                "imm_plan_version_confirmed",
                "UPDATE plan_version SET status = 'obsolete' WHERE id = ${w.version}",
            )
            assertAborts("imm_plan_version_confirmed", "UPDATE plan_version SET version = 9 WHERE id = ${w.version}")
            sql.execSQL("UPDATE plan_version SET pruned_at = 5 WHERE id = ${w.version}")

            // Dan plan sloja: samo current_marker i superseded_*.
            assertAborts("imm_plan_day_plan_layer", "UPDATE plan_day SET title = 'x' WHERE id = ${w.day}")
            assertAborts("imm_plan_day_plan_layer", "UPDATE plan_day SET notes = 'x' WHERE id = ${w.day}")
            sql.execSQL("UPDATE plan_day SET superseded_at = 5, current_marker = NULL WHERE id = ${w.day}")
            sql.execSQL("UPDATE plan_day SET current_marker = 1, superseded_at = NULL WHERE id = ${w.day}")
        }

    @Test
    fun `predlog se slobodno menja do potvrde`() {
        sql.execSQL("UPDATE plan_version SET explanation = 'x' WHERE id = ${w.version}")
        sql.execSQL("UPDATE plan_day SET title = 'x' WHERE id = ${w.day}")
    }
}
