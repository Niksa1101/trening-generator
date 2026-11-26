package dev.trening.app.feature.podesavanja

import android.database.sqlite.SQLiteException
import android.net.Uri
import dev.trening.app.feature.plan.PlanScreenFixture
import dev.trening.app.feature.podesavanja.export.ExportJsonUseCase
import dev.trening.app.feature.podesavanja.export.JsonExportDestination
import dev.trening.app.feature.podesavanja.export.JsonExportFailure
import dev.trening.app.feature.podesavanja.export.JsonExportFileName
import dev.trening.app.feature.podesavanja.export.JsonExportResult
import dev.trening.app.feature.podesavanja.export.JsonExportSnapshot
import dev.trening.app.feature.podesavanja.export.JsonExportSource
import dev.trening.app.time.FakeAppClock
import dev.trening.data.backup.BackupDatabaseReader
import dev.trening.data.backup.BackupTableOrder
import dev.trening.data.db.TreningDatabase
import dev.trening.data.prefs.LockTimeout
import dev.trening.data.prefs.ReminderSettings
import dev.trening.data.prefs.ReminderTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId

/** JSON izvoz (T056, PRD F10): svi redovi svih tabela, tek posle potvrde, bez šifrovanja i bez tihih grešaka. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class JsonExportTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var database: TreningDatabase
    private lateinit var fixture: PodesavanjaFixture
    private val dispatcher = UnconfinedTestDispatcher()
    private val clock = FakeAppClock(Instant.parse("2026-11-16T08:30:00Z"))
    private val target: Uri = Uri.parse("content://test/trening-podaci.json")

    private class RecordingDestination : JsonExportDestination {
        val opened = mutableListOf<Uri>()
        val discarded = mutableListOf<Uri>()
        val output = ByteArrayOutputStream()
        var failOnOpen = false
        var failAfterBytes: Int? = null

        override fun open(target: Uri): OutputStream {
            opened += target
            if (failOnOpen) throw IOException("nema mesta")
            val limit = failAfterBytes ?: return output
            return object : OutputStream() {
                private var written = 0

                override fun write(b: Int) {
                    if (++written > limit) throw IOException("disk pun")
                    output.write(b)
                }
            }
        }

        override fun discard(target: Uri) {
            discarded += target
        }

        fun text(): String = output.toString(Charsets.UTF_8)
    }

    @Before
    fun prepare() {
        Dispatchers.setMain(dispatcher)
        fixture = PodesavanjaFixture(folder.newFolder())
        database = TreningDatabase.inMemoryBuilder(fixture.context).build()
        kotlinx.coroutines.runBlocking { PlanScreenFixture.insert(database) }
    }

    @After
    fun cleanUp() {
        database.close()
        fixture.close()
        Dispatchers.resetMain()
    }

    private fun realSource(): JsonExportSource =
        JsonExportSource {
            val raw = BackupDatabaseReader(database, dispatcher).read()
            JsonExportSnapshot(raw.installationId, fixture.preferences.backedUpSnapshot(), raw.tables)
        }

    private fun useCase(
        source: JsonExportSource,
        destination: JsonExportDestination,
    ) = ExportJsonUseCase(source, destination, clock, "0.1.0 (100)", "2.0.0", io = dispatcher)

    private fun rowCount(table: String): Int =
        database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM \"$table\"").use {
            it.moveToFirst()
            it.getInt(0)
        }

    @Test
    fun izvozSadrziSveTabeleURedosleduIzDb72() =
        runTest(dispatcher) {
            val destination = RecordingDestination()
            val result = useCase(realSource(), destination).export(target)
            assertEquals(JsonExportResult.Success, result)

            val root = Json.parseToJsonElement(destination.text()).jsonObject
            assertEquals("trening-backup", root.getValue("format").jsonPrimitive.content)
            assertEquals(
                TreningDatabase.VERSION,
                root
                    .getValue("schema_version")
                    .jsonPrimitive.content
                    .toInt(),
            )
            assertEquals("0.1.0 (100)", root.getValue("app_version").jsonPrimitive.content)
            assertEquals("2.0.0", root.getValue("engine_version").jsonPrimitive.content)
            assertEquals(
                clock.now().toEpochMilli(),
                root
                    .getValue("created_at")
                    .jsonPrimitive.content
                    .toLong(),
            )
            val tables = root.getValue("tables").jsonObject
            assertEquals(BackupTableOrder.export, tables.keys.toList())
            for (table in BackupTableOrder.export) {
                assertEquals("broj redova $table", rowCount(table), tables.getValue(table).jsonArray.size)
            }
            assertTrue("fixture ima redove u planu", tables.getValue("plan_item").jsonArray.isNotEmpty())
            assertTrue("izvoz nije šifrovan: čitljiv JSON", destination.text().startsWith("{"))
            assertEquals(listOf(target), destination.opened)
            assertTrue(destination.discarded.isEmpty())
        }

    @Test
    fun jsonKoloneOstajuStringoviBajtIdenticniBazi() =
        runTest(dispatcher) {
            val destination = RecordingDestination()
            useCase(realSource(), destination).export(target)
            val tables =
                Json
                    .parseToJsonElement(destination.text())
                    .jsonObject
                    .getValue("tables")
                    .jsonObject
            var checked = 0
            for (table in BackupTableOrder.export) {
                val rows: JsonArray = tables.getValue(table).jsonArray
                val jsonColumns =
                    rows
                        .firstOrNull()
                        ?.jsonObject
                        ?.keys
                        .orEmpty()
                        .filter { it.endsWith("_json") }
                for (column in jsonColumns) {
                    val expected =
                        database.openHelper.readableDatabase
                            .query("SELECT \"$column\" FROM \"$table\" ORDER BY id")
                            .use { cursor ->
                                buildList {
                                    while (cursor.moveToNext()) {
                                        add(
                                            if (cursor.isNull(0)) null else cursor.getString(0),
                                        )
                                    }
                                }
                            }
                    val actual =
                        rows.map { row ->
                            val value = row.jsonObject.getValue(column).jsonPrimitive
                            if (value is kotlinx.serialization.json.JsonNull) {
                                null
                            } else {
                                value
                                    .also {
                                        assertTrue(
                                            it.isString,
                                        )
                                    }.content
                            }
                        }
                    assertEquals("$table.$column", expected, actual)
                    checked++
                }
            }
            assertTrue("fixture ima bar jednu *_json kolonu sa podacima", checked > 0)
        }

    @Test
    fun podesavanjaUIzvozuImajuImenaKljuceva() =
        runTest(dispatcher) {
            fixture.preferences.setLockTimeout(LockTimeout.FIFTEEN_MINUTES)
            fixture.preferences.setSoundEnabled(false)
            val reminders =
                ReminderSettings(
                    checkIn = ReminderTime(enabled = false, minuteOfDay = 19 * 60),
                    backupEnabled = false,
                )
            fixture.preferences.updateReminderSettings { reminders }
            val snapshot = fixture.preferences.backedUpSnapshot()
            assertEquals(
                setOf(
                    "lock_timeout_min",
                    "sound_enabled",
                    "vibration_enabled",
                    "keep_screen_on",
                    "reminder_plan_json",
                    "reminder_settings_json",
                    "sound_usage_alarm",
                ),
                snapshot.keys,
            )
            assertEquals(15, (snapshot.getValue("lock_timeout_min") as JsonPrimitive).content.toInt())
            assertEquals(false, (snapshot.getValue("sound_enabled") as JsonPrimitive).booleanOrNull)
            assertTrue((snapshot.getValue("reminder_plan_json") as JsonPrimitive).isString)
            val reminderJson = snapshot.getValue("reminder_settings_json").jsonPrimitive.content
            assertEquals(reminders, Json.decodeFromString<ReminderSettings>(reminderJson))
            assertEquals(true, (snapshot.getValue("sound_usage_alarm") as JsonPrimitive).booleanOrNull)
        }

    @Test
    fun zakljucanaAplikacijaNeUpisujeNista() =
        runTest(dispatcher) {
            val destination = RecordingDestination()
            val result = useCase({ null }, destination).export(target)
            assertEquals(JsonExportResult.Failure(JsonExportFailure.LOCKED), result)
            assertTrue(destination.opened.isEmpty())
            assertEquals(listOf(target), destination.discarded)
        }

    @Test
    fun zakljucavanjeTokomCitanjaUklanjaPrazanFajl() =
        runTest(dispatcher) {
            val destination = RecordingDestination()
            val source = JsonExportSource { throw CancellationException("Aplikacija je zaključana") }
            val result = useCase(source, destination).export(target)
            assertEquals(JsonExportResult.Failure(JsonExportFailure.LOCKED), result)
            assertTrue(destination.opened.isEmpty())
            assertEquals(listOf(target), destination.discarded)
        }

    @Test
    fun greskeCitanjaUklanjajuPrazanFajl() =
        runTest(dispatcher) {
            for (error in listOf(SQLiteException("greška baze"), IllegalStateException("baza je zatvorena"))) {
                val destination = RecordingDestination()
                val result = useCase({ throw error }, destination).export(target)
                assertEquals(JsonExportResult.Failure(JsonExportFailure.READ_FAILED), result)
                assertTrue(destination.opened.isEmpty())
                assertEquals(listOf(target), destination.discarded)
            }
        }

    @Test
    fun neuspehOtvaranjaIPrekidUpisaBrisuNepotpunFajl() =
        runTest(dispatcher) {
            val noOpen = RecordingDestination().apply { failOnOpen = true }
            assertEquals(
                JsonExportResult.Failure(JsonExportFailure.WRITE_FAILED),
                useCase(realSource(), noOpen).export(target),
            )
            assertEquals(listOf(target), noOpen.discarded)

            val partial = RecordingDestination().apply { failAfterBytes = 200 }
            assertEquals(
                JsonExportResult.Failure(JsonExportFailure.WRITE_FAILED),
                useCase(realSource(), partial).export(target),
            )
            assertEquals(listOf(target), partial.discarded)
        }

    @Test
    fun imeFajlaImaDatumIVremeULokalnojZoni() {
        val name = JsonExportFileName.generate(Instant.parse("2026-11-16T08:30:00Z"), ZoneId.of("Europe/Belgrade"))
        assertEquals("trening-podaci-20261116-0930.json", name)
        assertFalse(name.contains(" "))
    }
}
