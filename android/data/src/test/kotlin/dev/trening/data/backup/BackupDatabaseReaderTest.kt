package dev.trening.data.backup

import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Izvoz iz fixture baze (T053, DB 7.2): sve tabele po redosledu, sirove vrednosti, `*_json` bajt-identično. */
@RunWith(RobolectricTestRunner::class)
class BackupDatabaseReaderTest {
    private lateinit var db: TreningDatabase

    private val awkwardJson =
        "{ \"mon\" :[ \"upper\" ],\n\t\"tue\":\"legs\"  , \"note\":\"šđčćž \\u00e9 \\\" \\\\ 💪\" }  "

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        val sql = db.openHelper.writableDatabase
        sql.execSQL("INSERT INTO training_profile (id, created_at, updated_at) VALUES (1, 100, 200)")
        sql.execSQL(
            "UPDATE training_profile SET schedule_json = ?, session_minutes_target = 45",
            arrayOf<Any>(awkwardJson),
        )
        sql.execSQL("INSERT INTO equipment_item (id, kind, load_g, added_at) VALUES (9, 'dumbbell', 3000, 5)")
        sql.execSQL("INSERT INTO equipment_item (id, kind, resistance_rank, added_at) VALUES (7, 'band', 3, 6)")
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun read(tableNames: List<String> = BackupTableOrder.export): BackupDatabaseSnapshot =
        runBlocking { BackupDatabaseReader(db, Dispatchers.Unconfined, tableNames).read() }

    @Test
    fun `payload ima svih 33 tabele (bez app_meta) po redosledu iz DB 7_2`() {
        val snapshot = read()
        assertEquals(BackupTableOrder.export, snapshot.tables.keys.toList())
        assertEquals(33, snapshot.tables.size)
        // plan_day je jedan ključ; oba sloja stoje u njemu (D114, D167).
        assertEquals(1, snapshot.tables.keys.count { it == "plan_day" })
        val order = snapshot.tables.keys.toList()
        assertTrue(order.indexOf("rule_config") < order.indexOf("training_profile"))
        assertTrue(order.indexOf("plan_version") < order.indexOf("plan_week"))
        assertTrue(order.indexOf("session") < order.indexOf("set_log"))
        assertEquals("audit_log", order.last())
        // room_master_table, sqlite_sequence i app_meta nisu u izvozu (DB 7.2).
        assertTrue(order.none { it in setOf("room_master_table", "sqlite_sequence", "app_meta", "android_metadata") })
    }

    @Test
    fun `redovi su sirove vrednosti po id-u`() {
        val tables = read().tables
        val equipment = tables.getValue("equipment_item")
        assertEquals(listOf(7L, 9L), equipment.map { (it.getValue("id") as JsonPrimitive).longOrNull })
        assertEquals("band", (equipment.first().getValue("kind") as JsonPrimitive).content)
        assertEquals(3L, (equipment.first().getValue("resistance_rank") as JsonPrimitive).longOrNull)
        assertEquals(JsonNull, equipment.first().getValue("load_g"))
        val profile = tables.getValue("training_profile").single()
        assertEquals(100L, (profile.getValue("created_at") as JsonPrimitive).longOrNull)
        assertEquals(45L, (profile.getValue("session_minutes_target") as JsonPrimitive).longOrNull)
        assertTrue(tables.getValue("rule_config").isEmpty())
    }

    @Test
    fun `json kolone su stringovi bajt-identicni upisanim`() {
        val profile = read().tables.getValue("training_profile").single()
        val schedule = profile.getValue("schedule_json") as JsonPrimitive
        assertTrue(schedule.isString)
        assertEquals(awkwardJson, schedule.content)
    }

    @Test
    fun `NULL kolone postaju JsonNull`() {
        val profile = read().tables.getValue("training_profile").single()
        assertTrue(profile.values.any { it == JsonNull })
        assertTrue(profile.values.any { it != JsonNull })
    }

    @Test
    fun `id instalacije dolazi iz app_meta`() {
        assertEquals(TestDatabases.TEST_INSTALLATION_ID, read().installationId)
    }

    @Test
    fun `slozen primarni kljuc i tabela bez kljuca se citaju po redosledu`() {
        val sql = db.openHelper.writableDatabase
        sql.execSQL("CREATE TABLE t_comp (a INTEGER NOT NULL, b TEXT NOT NULL, v TEXT, PRIMARY KEY (b, a))")
        sql.execSQL("INSERT INTO t_comp VALUES (2, 'b', 'x'), (1, 'b', 'y'), (9, 'a', 'z')")
        sql.execSQL("CREATE TABLE t_plain (v TEXT)")
        sql.execSQL("INSERT INTO t_plain VALUES ('prvi'), ('drugi')")
        val tables = read(listOf("t_comp", "t_plain")).tables
        assertEquals(
            listOf("z", "y", "x"),
            tables.getValue("t_comp").map { (it.getValue("v") as JsonPrimitive).content },
        )
        assertEquals(
            listOf("prvi", "drugi"),
            tables.getValue("t_plain").map { (it.getValue("v") as JsonPrimitive).content },
        )
    }

    @Test
    fun `izvoz ide u jednoj transakciji, a posle nje baza je slobodna`() {
        read()
        val sql = db.openHelper.writableDatabase
        assertTrue(!sql.inTransaction())
        sql.execSQL("INSERT INTO equipment_item (id, kind, resistance_rank, added_at) VALUES (11, 'band', 4, 7)")
        assertEquals(3, read().tables.getValue("equipment_item").size)
    }

    @Test
    fun `payload se pravi i vraca kroz kontejner`() {
        val snapshot = read()
        val payload =
            BackupPayload(
                schemaVersion = TreningDatabase.VERSION,
                appVersion = "0.1.0 (1)",
                engineVersion = "2.0.0",
                createdAtEpochMs = TestDatabases.FIXED_INSTANT.toEpochMilli(),
                sourceInstallationId = snapshot.installationId,
                preferences = emptyMap(),
                tables = snapshot.tables,
            )
        val bytes = BackupContainer.write(payload, "tačna konjska baterija", FAST_KDF)
        val back = BackupContainer.read(bytes, "tačna konjska baterija", TreningDatabase.VERSION)
        assertEquals(
            awkwardJson,
            (
                back.tables
                    .getValue("training_profile")
                    .single()
                    .getValue("schedule_json") as JsonPrimitive
            ).content,
        )
        assertEquals(snapshot.tables, back.tables)
    }
}
