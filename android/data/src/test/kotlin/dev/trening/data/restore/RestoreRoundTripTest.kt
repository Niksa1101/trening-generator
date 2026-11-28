package dev.trening.data.restore

import android.content.Context
import android.database.SQLException
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import dev.trening.data.backup.BackupContainer
import dev.trening.data.backup.BackupDatabaseReader
import dev.trening.data.backup.BackupPayload
import dev.trening.data.backup.BackupRow
import dev.trening.data.backup.BackupTableOrder
import dev.trening.data.backup.FAST_KDF
import dev.trening.data.backup.TEST_PASSWORD
import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.PlanFixtures
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.TreningDatabaseCallback
import dev.trening.data.db.constraint.DbConstraints
import dev.trening.data.db.entity.AuditLogEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.restore.RestoreTestSupport.schemaV1
import dev.trening.data.security.DbOpenFailures
import dev.trening.data.security.OpenResult
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** SQLite bez SQLCipher-a i bez JSON provera (Robolectric): isti tok kao produkcija, druga fabrika baze. */
internal class FrameworkRestoreDatabases(
    private val context: Context,
    private val files: RestoreFiles,
) : RestoreDatabases {
    override fun build(
        dbKey: ByteArray,
        schema: RestoreSchema,
        steps: List<RestoreStep>,
        installationId: String,
        nowEpochMs: Long,
    ) = RestoreTemp.build(
        FrameworkSQLiteOpenHelperFactory(),
        SupportSQLiteOpenHelper.Configuration.builder(context).name(files.temp.name),
        schema,
        steps,
        installationId,
        nowEpochMs,
        constraintsFor = { DbConstraints.withoutJson },
    )

    override fun openMigrated(dbKey: ByteArray): OpenResult<TreningDatabase> =
        try {
            val room =
                TreningDatabase
                    .builder(
                        context,
                        files.temp.name,
                        TreningDatabaseCallback(TestDatabases.FIXED_CLOCK, DbConstraints.withoutJson),
                    ).allowMainThreadQueries()
                    .build()
            room.openHelper.writableDatabase
            OpenResult.Success(room)
        } catch (e: RuntimeException) {
            OpenResult.Failure(DbOpenFailures.fromDatabase(e))
        }
}

/** AT29 na nivou podataka: izvoz, `.tgbak`, restore u novu bazu, identične tabele sa id-jevima (T061). */
@RunWith(RobolectricTestRunner::class)
class RestoreRoundTripTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var source: TreningDatabase
    private lateinit var files: RestoreFiles
    private lateinit var staging: RestoreStaging
    private val opened = mutableListOf<TreningDatabase>()
    private val dbKey = ByteArray(32) { it.toByte() }

    @Before
    fun setUp() {
        source = TestDatabases.inMemory()
        val dir = File(context.noBackupFilesDir, "keys").also { it.mkdirs() }
        files = RestoreFiles(context.getDatabasePath("trening.db"), File(dir, "db_key.bin"))
        files.database.parentFile?.mkdirs()
        staging =
            RestoreStaging(
                databases = FrameworkRestoreDatabases(context, files),
                schemas = { context.assets.open(it) },
                newInstallationId = { NEW_INSTALLATION },
            )
        populateSource()
    }

    @After
    fun tearDown() {
        opened.forEach { it.close() }
        source.close()
        RestoreSwap(files).discardPrepared()
    }

    private fun populateSource() {
        val world = PlanFixtures.insertWorld(source)
        val sql = source.openHelper.writableDatabase
        sql.execSQL("INSERT INTO equipment_item (id, kind, load_g, added_at) VALUES (9, 'dumbbell', 3000, 5)")
        sql.execSQL("INSERT INTO equipment_item (id, kind, resistance_rank, added_at) VALUES (7, 'band', 3, 6)")
        sql.execSQL("INSERT INTO training_profile (id, created_at, updated_at) VALUES (1, 100, 200)")
        sql.execSQL(
            "INSERT INTO injury_state (id, activation_source, activated_on, activated_at, created_at, updated_at) " +
                "VALUES (11, 'wizard', '2026-11-20', 0, 0, 0)",
        )
        sql.execSQL(
            "INSERT INTO user_restriction (kind, injury_state_id, active_from, created_at) " +
                "VALUES ('forbid_hang', 11, '2026-11-20', 0)",
        )
        sql.execSQL(
            "UPDATE training_profile SET schedule_json = ? WHERE id = 1",
            arrayOf<Any>("{ \"mon\" :[ \"upper\" ],\n\t\"note\":\"šđčćž 💪\" }  "),
        )
        runBlocking {
            source.sessionDao().upsertSetLog(
                SetLogEntity(
                    planItemId = world.snapshotItem,
                    sessionId = world.session,
                    setIndex = 0,
                    targetReps = 5,
                    actualReps = 5,
                    loggedAt = PlanFixtures.NOW,
                    updatedAt = PlanFixtures.NOW,
                ),
            )
            source.auditDao().insertAuditLog(
                AuditLogEntity(
                    entityType = AuditEntity.APP,
                    entityId = 1,
                    event = "backup_exported",
                    source = ChangeSource.USER,
                    occurredAt = PlanFixtures.NOW,
                    localDate = PlanFixtures.DAY1,
                ),
            )
        }
        PlanFixtures.setSessionStatus(sql, world.session, "completed")
    }

    private fun exportPayload(): BackupPayload {
        val snapshot = runBlocking { BackupDatabaseReader(source, Dispatchers.Unconfined).read() }
        return BackupPayload(
            schemaVersion = TreningDatabase.VERSION,
            appVersion = "0.1.0 (1)",
            engineVersion = "2.0.0",
            createdAtEpochMs = BACKUP_CREATED_AT.toEpochMilli(),
            sourceInstallationId = snapshot.installationId,
            preferences = emptyMap(),
            tables = snapshot.tables,
        )
    }

    private fun restoredTables(): Map<String, List<BackupRow>> {
        val room = (FrameworkRestoreDatabases(context, files).openMigrated(dbKey) as OpenResult.Success).value
        opened += room
        return runBlocking { BackupDatabaseReader(room, Dispatchers.Unconfined).read() }.tables
    }

    private fun throughFile(payload: BackupPayload): BackupPayload {
        val bytes = BackupContainer.write(payload, TEST_PASSWORD, FAST_KDF)
        val back = BackupContainer.readFrom(ByteArrayInputStream(bytes), TEST_PASSWORD, TreningDatabase.VERSION)
        assertEquals(payload, back)
        return back
    }

    @Test
    fun `AT29 tabele su identicne ukljucujuci id-jeve i pregled je tacan`() {
        val exported = exportPayload()
        val payload = throughFile(exported)

        val preview = staging.stage(payload, dbKey, NOW.toEpochMilli())

        assertEquals(BACKUP_CREATED_AT, preview.backupCreatedAt)
        assertEquals(1, preview.schemaVersion)
        assertEquals(1, preview.cycleCount)
        assertEquals(PlanFixtures.DAY1, preview.lastTrainingDate)

        val restored = restoredTables()
        assertEquals(BackupTableOrder.export, restored.keys.toList())
        for (table in BackupTableOrder.export) {
            assertEquals("tabela $table", exported.tables.getValue(table), restored.getValue(table))
        }
        // Neprazno: ceo lanac plana, oba sloja i dnevnici.
        for (table in listOf(
            "plan_version",
            "plan_day",
            "plan_block",
            "plan_item",
            "session",
            "set_log",
            "audit_log",
        )) {
            assertTrue("$table nije prazna", restored.getValue(table).isNotEmpty())
        }
        val layers = restored.getValue("plan_day").groupBy { (it.getValue("layer") as JsonPrimitive).content }
        assertEquals(setOf("plan", "session"), layers.keys)
        assertEquals(listOf(2, 1), listOf(layers.getValue("plan").size, layers.getValue("session").size))
        // `*_json` bajt-identično.
        assertEquals(
            exported.tables
                .getValue("training_profile")
                .single()
                .getValue("schedule_json"),
            restored.getValue("training_profile").single().getValue("schedule_json"),
        )
    }

    @Test
    fun `AT29 vraca zakljucane rezultate i ponovo stiti bateriju od novih unosa`() {
        val battery =
            runBlocking {
                val tests = source.testDao()
                val macrocycle = source.macrocycleDao().allMacrocycles().single()
                val cycle = source.cycleDao().cyclesOf(macrocycle.id).single()
                val id = tests.insertTestBattery(MacrocycleFixtures.battery(cycle.id))
                tests.insertTestObservation(MacrocycleFixtures.observation(id))
                check(tests.updateBatteryState(id, 1, TestBatteryStatus.LOCKED, PlanFixtures.NOW) == 1)
                id
            }
        val payload = throughFile(exportPayload())
        staging.stage(payload, dbKey, NOW.toEpochMilli())
        assertEquals(payload.tables, restoredTables())
        val restored = opened.single()
        assertThrows(SQLException::class.java) {
            runBlocking {
                restored.testDao().insertTestObservation(MacrocycleFixtures.observation(battery, testCode = TestCode.S))
            }
        }
    }

    @Test
    fun `app_meta je nov na cilju, a finalize upisuje restored i audit`() {
        val payload = throughFile(exportPayload())
        staging.stage(payload, dbKey, NOW.toEpochMilli())

        val before = restoredTables()
        runBlocking { staging.finalize(dbKey, 1, BACKUP_CREATED_AT, RESTORED_AT, ZoneOffset.UTC) }

        val room = (FrameworkRestoreDatabases(context, files).openMigrated(dbKey) as OpenResult.Success).value
        opened += room
        val meta = checkNotNull(runBlocking { room.profileDao().appMeta() })
        assertEquals(NEW_INSTALLATION, meta.installationId)
        assertEquals(NOW, meta.createdAt)
        assertEquals(1, meta.createdSchemaVersion)
        assertEquals(RESTORED_AT, meta.restoredAt)
        assertEquals(1, meta.restoredFromSchemaVersion)
        assertEquals(BACKUP_CREATED_AT, meta.restoredBackupCreatedAt)

        val audit = runBlocking { room.auditDao().auditLogByEvent("backup_restored", 10) }
        val entry = audit.single()
        assertEquals(ChangeSource.RESTORE, entry.source)
        assertEquals(AuditEntity.APP, entry.entityType)
        assertEquals(LocalDate.parse("2026-11-21"), entry.localDate)
        assertEquals("""{"source_schema":"v1"}""", entry.detailsJson)

        // Sve ostalo je isto, osim jednog audit reda.
        val after = restoredTables()
        for (table in BackupTableOrder.export - "audit_log") {
            assertEquals("tabela $table", before.getValue(table), after.getValue(table))
        }
        assertEquals(before.getValue("audit_log").size + 1, after.getValue("audit_log").size)
        assertEquals(before.getValue("audit_log"), after.getValue("audit_log").dropLast(1))
    }

    @Test
    fun `veza koja ne postoji je InvalidData foreign_key i baza ostaje spremna za brisanje`() {
        val exported = exportPayload()
        val restriction =
            exported.tables
                .getValue("user_restriction")
                .single()
                .toMutableMap()
        restriction["injury_state_id"] = JsonPrimitive(9_999)
        val broken = exported.copy(tables = exported.tables + ("user_restriction" to listOf(restriction)))
        val payload = throughFile(broken)

        val failure = assertThrows(RestoreException::class.java) { staging.stage(payload, dbKey, 1L) }
        assertEquals(RestoreFailure.InvalidData("foreign_key"), failure.failure)
        // Žive baze nema u ovom testu; temp fajl se briše istim putem kao posle svake greške.
        RestoreSwap(files).discardPrepared()
        assertFalse(files.temp.exists())
    }

    @Test
    fun `nepoznata enum vrednost odbija trigger i nista ne ostaje`() {
        val exported = exportPayload()
        val items = exported.tables.getValue("equipment_item").map { it.toMutableMap() }
        items.first()["kind"] = JsonPrimitive("bogus")
        val broken = exported.copy(tables = exported.tables + ("equipment_item" to items))
        val payload = throughFile(broken)

        val failure = assertThrows(RestoreException::class.java) { staging.stage(payload, dbKey, 1L) }
        assertEquals(RestoreFailure.InvalidData("row_rejected"), failure.failure)
    }

    @Test
    fun `ponovljen id u istoj tabeli odbija restore`() {
        val exported = exportPayload()
        val items = exported.tables.getValue("equipment_item")
        val broken = exported.copy(tables = exported.tables + ("equipment_item" to (items + items.first())))
        val payload = throughFile(broken)

        val failure = assertThrows(RestoreException::class.java) { staging.stage(payload, dbKey, 1L) }
        assertEquals(RestoreFailure.InvalidData("row_rejected"), failure.failure)
    }

    @Test
    fun `sema koju APK nema je UnknownSchema`() {
        val exported = exportPayload()
        val broken = exported.copy(schemaVersion = 1)
        val payload = throughFile(broken)
        val noSchemas = RestoreStaging(FrameworkRestoreDatabases(context, files), { null }, { NEW_INSTALLATION })

        val failure = assertThrows(RestoreException::class.java) { noSchemas.stage(payload, dbKey, 1L) }
        assertEquals(RestoreFailure.UnknownSchema(1), failure.failure)
    }

    @Test
    fun `payload koji ne odgovara semi se odbija pre bilo kakvog upisa`() {
        val exported = exportPayload()
        val broken = exported.copy(tables = exported.tables + ("tajna_tabela" to emptyList<BackupRow>()))
        val payload = throughFile(broken)

        val failure = assertThrows(RestoreException::class.java) { staging.stage(payload, dbKey, 1L) }
        assertEquals(RestoreFailure.InvalidData("unknown_table:tajna_tabela"), failure.failure)
        assertFalse("privremena baza se ne pravi", files.temp.exists())
    }

    @Test
    fun `prazan backup se vraca u praznu bazu bez ciklusa i treninga`() {
        val empty =
            RestoreTestSupport
                .emptyPayload(
                    schemaV1(),
                ).copy(createdAtEpochMs = BACKUP_CREATED_AT.toEpochMilli())
        val payload = throughFile(empty)

        val preview = staging.stage(payload, dbKey, NOW.toEpochMilli())

        assertEquals(0, preview.cycleCount)
        assertNull(preview.lastTrainingDate)
        assertTrue(restoredTables().values.all { it.isEmpty() })
    }

    @Test
    fun `restore ne dira kolonu sa NULL vrednoscu`() {
        val exported = exportPayload()
        val payload = throughFile(exported)
        staging.stage(payload, dbKey, 1L)
        val profile = restoredTables().getValue("training_profile").single()
        assertTrue(profile.values.any { it == JsonNull })
    }

    private companion object {
        val NOW: Instant = TestDatabases.FIXED_INSTANT
        val BACKUP_CREATED_AT: Instant = Instant.parse("2026-11-14T08:26:40Z")
        val RESTORED_AT: Instant = Instant.parse("2026-11-21T09:00:00Z")
        const val NEW_INSTALLATION = "nova-instalacija"
    }
}
