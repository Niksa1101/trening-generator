package dev.trening.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import dev.trening.data.backup.BackupTableOrder
import dev.trening.data.db.constraint.Constraint
import dev.trening.data.db.constraint.DbConstraints
import dev.trening.data.db.migration.Migrations
import dev.trening.engine.model.PlanLayer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class SchemaBaselineTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private val migrationFactory =
        SupportSQLiteOpenHelper.Factory { config ->
            val helper = FrameworkSQLiteOpenHelperFactory().create(config)
            // SupportSQLiteDriver poredi ime sa apsolutnom putanjom, ali prepoznaje samo '/' kao separator.
            object : SupportSQLiteOpenHelper by helper {
                override val databaseName: String?
                    get() = helper.databaseName?.let { config.context.getDatabasePath(it).absolutePath }
            }
        }

    @get:Rule
    val migrations = MigrationTestHelper(instrumentation, TreningDatabase::class.java, emptyList(), migrationFactory)

    @After
    fun tearDown() {
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun `v1 iz Room izvoza prolazi validaciju i cuva reprezentativne redove`() {
        migrations.createDatabase(DB_NAME, 1).use { sql ->
            DbConstraints.reinstall(sql, DbConstraints.withoutJson)
            sql.execSQL(
                "INSERT INTO app_meta (id, installation_id, created_at, created_schema_version) " +
                    "VALUES (1, 'test', 0, 1)",
            )
            sql.execSQL("INSERT INTO training_profile (id, created_at, updated_at) VALUES (1, 0, 0)")
            sql.execSQL("INSERT INTO equipment_item (id, kind, load_g, added_at) VALUES (7, 'dumbbell', 3000, 0)")
            sql.execSQL(
                "INSERT INTO injury_state (id, activation_source, activated_on, activated_at, created_at, updated_at)" +
                    " VALUES (11, 'wizard', '2026-11-20', 0, 0, 0)",
            )
            sql.execSQL(
                "INSERT INTO user_restriction (kind, injury_state_id, active_from, created_at) " +
                    "VALUES ('forbid_hang', 11, '2026-11-20', 0)",
            )
        }

        migrations.runMigrationsAndValidate(DB_NAME, TreningDatabase.VERSION, true, *Migrations.ALL).use { sql ->
            val expectedTriggers = DbConstraints.withoutJson.flatMap(Constraint::triggerNames).toSet()
            assertEquals(expectedTriggers, DbConstraints.installedTriggerNames(sql))
            sql.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
            assertEquals(listOf("ok"), sql.strings("PRAGMA integrity_check"))

            // Bez identiteta iz JSON-a, Room pri otvaranju proverava stvarne tabele i indekse.
            sql.execSQL("DROP TABLE room_master_table")
        }

        val callback = TreningDatabaseCallback(TestDatabases.FIXED_CLOCK, DbConstraints.withoutJson)
        val room = TreningDatabase.builder(context, DB_NAME, callback).allowMainThreadQueries().build()
        try {
            val meta = runBlocking { room.profileDao().appMeta() }
            assertEquals("test", meta?.installationId)
            val sql = room.openHelper.writableDatabase
            assertEquals(listOf("3000"), sql.strings("SELECT load_g FROM equipment_item WHERE id = 7"))
            assertEquals(listOf("26"), sql.strings("SELECT default_horizon_weeks FROM training_profile WHERE id = 1"))
            assertEquals(listOf("11"), sql.strings("SELECT injury_state_id FROM user_restriction"))
        } finally {
            room.close()
        }
    }

    @Test
    fun `asset za restore je identican Room izvozu`() {
        val exported = File("schemas/${TreningDatabase::class.java.name}/1.json").readBytes()
        val packaged = context.assets.open("schemas/1.json").use { it.readBytes() }
        assertArrayEquals(exported, packaged)
    }

    @Test
    fun `backup prati DB redosled i pokriva svaku tabelu osim izuzetaka`() {
        val documented =
            File("../../DB.md")
                .useLines { lines -> lines.single { it.startsWith("- **Redosled tabela**") } }
                .substringAfter("): ")
                .substringBefore(". Ciklične")
        val expected =
            Regex("""`([a-z_]+)`(?: \(`(plan|session)` sloj\))?""")
                .findAll(documented)
                .map { match -> match.groupValues[1] to match.groups[2]?.value }
                .toList()
        assertTrue(expected.isNotEmpty())
        assertEquals(expected, BackupTableOrder.restore.map { it.tableName to it.planLayer?.code })
        assertEquals(
            listOf(PlanLayer.PLAN, PlanLayer.SESSION),
            BackupTableOrder.restore.filter { it.tableName == "plan_day" }.map { it.planLayer },
        )
        assertEquals(expected.map { it.first }.distinct(), BackupTableOrder.export)

        migrations.createDatabase(DB_NAME, TreningDatabase.VERSION).use { sql ->
            val actualTables = sql.strings("SELECT name FROM sqlite_master WHERE type = 'table'").toSet()
            val excluded = setOf("android_metadata", "app_meta", "room_master_table", "sqlite_sequence")
            assertEquals(actualTables - excluded, BackupTableOrder.export.toSet())
        }
    }

    private fun SupportSQLiteDatabase.strings(query: String): List<String> =
        query(query).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.getString(0))
            }
        }

    private companion object {
        const val DB_NAME = "schema-baseline-test.db"
    }
}
