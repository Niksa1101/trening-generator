package dev.trening.data.db

import android.database.sqlite.SQLiteConstraintException
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.trening.data.db.constraint.DbConstraints
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.entity.PlanBlockEntity
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.PlanVersionEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.entity.RuleConfigEntity
import dev.trening.data.db.entity.TrainingProfileEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class TreningDatabaseTest {
    private lateinit var db: TreningDatabase
    private lateinit var sql: SupportSQLiteDatabase

    private val now = TestDatabases.FIXED_INSTANT

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        sql = db.openHelper.writableDatabase
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `sve DB 3 tabele su registrovane u verziji 1`() {
        val tables =
            queryStrings("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ")
                .filterNot { it == "room_master_table" || it == "android_metadata" }
                .toSet()
        assertEquals(DB_TABLES, tables)
        assertEquals(34, tables.size)
        assertEquals(1, TreningDatabase.VERSION)
    }

    @Test
    fun `sveza baza ima app_meta red sa id 1`() {
        val meta = runBlocking { db.profileDao().appMeta() }
        checkNotNull(meta)
        assertEquals(1L, meta.id)
        assertEquals(TestDatabases.TEST_INSTALLATION_ID, meta.installationId)
        assertEquals(now, meta.createdAt)
        assertEquals(TreningDatabase.VERSION, meta.createdSchemaVersion)
        assertEquals(1L, queryLong("SELECT COUNT(*) FROM app_meta"))
    }

    @Test
    fun `foreign_keys i secure_delete su ukljuceni`() {
        assertEquals(1L, queryLong("PRAGMA foreign_keys"))
        assertEquals(1L, queryLong("PRAGMA secure_delete"))
    }

    @Test
    fun `triggeri iz koda su instalirani posle onCreate`() {
        // Robolectric SQLite nema JSON funkcije (D117), pa su provere sa `json_valid` izostavljene.
        val expected = DbConstraints.withoutJson.flatMap { it.triggerNames() }.toSet()
        assertTrue(expected.isNotEmpty())
        assertEquals(expected, DbConstraints.installedTriggerNames(sql))
    }

    @Test
    fun `chk trigger odbija nevazeci upis kroz DAO`() {
        val error =
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking {
                    db.profileDao().insertTrainingProfile(
                        TrainingProfileEntity(id = 2, createdAt = now, updatedAt = now),
                    )
                }
            }
        assertTrue(error.message.orEmpty().contains("chk_training_profile_singleton"))
        // Singleton sa id = 1 prolazi.
        runBlocking { db.profileDao().insertTrainingProfile(TrainingProfileEntity(createdAt = now, updatedAt = now)) }
    }

    @Test
    fun `RESTRICT roditelj sa detetom se ne brise`() {
        val ids = insertChain()
        for ((table, id) in listOf(
            "rule_config" to ids.ruleConfig,
            "macrocycle" to ids.macrocycle,
            "cycle" to ids.cycle,
        )) {
            assertThrows("brisanje $table", SQLiteConstraintException::class.java) {
                sql.execSQL("DELETE FROM $table WHERE id = ?", arrayOf<Any>(id))
            }
        }
        assertEquals(1L, queryLong("SELECT COUNT(*) FROM cycle"))
    }

    @Test
    fun `brisanje plan_version kaskadno brise nedelje dane blokove i stavke`() {
        val ids = insertChain()
        for (table in listOf("plan_week", "plan_day", "plan_block", "plan_item")) {
            assertEquals(table, 1L, queryLong("SELECT COUNT(*) FROM $table"))
        }
        sql.execSQL("DELETE FROM plan_version WHERE id = ?", arrayOf<Any>(ids.planVersion))
        for (table in listOf("plan_version", "plan_week", "plan_day", "plan_block", "plan_item")) {
            assertEquals(table, 0L, queryLong("SELECT COUNT(*) FROM $table"))
        }
        // Ciklus (RESTRICT roditelj) ostaje.
        assertEquals(1L, queryLong("SELECT COUNT(*) FROM cycle"))
    }

    @Test
    fun `marker kolona dozvoljava samo jedan aktivan makrociklus`() {
        runBlocking {
            db.macrocycleDao().insertMacrocycle(MacrocycleEntity(createdAt = now))
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking { db.macrocycleDao().insertMacrocycle(MacrocycleEntity(createdAt = now)) }
            }
            db.macrocycleDao().insertMacrocycle(MacrocycleEntity(activeMarker = null, createdAt = now))
        }
        assertEquals(2L, queryLong("SELECT COUNT(*) FROM macrocycle"))
    }

    private data class Chain(
        val ruleConfig: Long,
        val macrocycle: Long,
        val cycle: Long,
        val planVersion: Long,
    )

    /** rule_config -> macrocycle -> revizija -> cycle -> plan_version -> nedelja -> dan -> blok -> stavka. */
    private fun insertChain(): Chain =
        runBlocking {
            val ruleConfig = db.profileDao().insertRuleConfig(RuleConfigEntity(configHash = "hash-1", createdAt = now))
            val macrocycle = db.macrocycleDao().insertMacrocycle(MacrocycleEntity(createdAt = now))
            val revision =
                db.macrocycleDao().insertMacrocycleRevision(
                    MacrocycleRevisionEntity(macrocycleId = macrocycle, revisionNo = 1, ruleConfigId = ruleConfig),
                )
            val cycle =
                db.cycleDao().insertCycle(
                    CycleEntity(
                        macrocycleId = macrocycle,
                        macrocycleRevisionId = revision,
                        sequenceNo = 1,
                        createdAt = now,
                    ),
                )
            val planVersion =
                db.planDao().insertPlanVersion(
                    PlanVersionEntity(cycleId = cycle, revisionNo = 1, ruleConfigId = ruleConfig),
                )
            val week =
                db.planDao().insertPlanWeek(
                    PlanWeekEntity(planVersionId = planVersion, cycleId = cycle, weekIndex = 0),
                )
            val day =
                db.planDao().insertPlanDay(
                    PlanDayEntity(
                        cycleId = cycle,
                        planVersionId = planVersion,
                        planWeekId = week,
                        date = LocalDate.parse("2026-11-16"),
                        currentMarker = 1,
                    ),
                )
            val block = db.planDao().insertPlanBlock(PlanBlockEntity(planDayId = day, position = 0))
            db.planDao().insertPlanItem(PlanItemEntity(planBlockId = block, position = 0))
            Chain(ruleConfig, macrocycle, cycle, planVersion)
        }

    private fun queryLong(query: String): Long =
        sql.query(query).use {
            check(it.moveToFirst()) { "Nema reda za: $query" }
            it.getLong(0)
        }

    private fun queryStrings(query: String): List<String> =
        sql.query(query).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.getString(0))
            }
        }

    private companion object {
        /** DB 3: svih 34 tabele. */
        val DB_TABLES =
            setOf(
                "app_meta",
                "training_profile",
                "equipment_item",
                "user_restriction",
                "tolerated_reference",
                "wizard_draft",
                "body_metric",
                "rule_config",
                "macrocycle",
                "macrocycle_revision",
                "cycle",
                "test_battery",
                "test_observation",
                "training_max_revision",
                "plan_version",
                "plan_version_training_max",
                "plan_week",
                "plan_day",
                "plan_block",
                "plan_item",
                "session",
                "set_log",
                "plan_adjustment",
                "readiness_log",
                "rehab_log",
                "injury_state",
                "phase_decision",
                "pain_log",
                "safety_event",
                "recovery_phase",
                "specialization_target",
                "accessory_progress",
                "state_transition",
                "audit_log",
            )
    }
}
