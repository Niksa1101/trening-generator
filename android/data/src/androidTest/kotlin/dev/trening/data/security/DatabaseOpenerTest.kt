package dev.trening.data.security

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.trening.data.backup.BackupTableOrder
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.constraint.Constraint
import dev.trening.data.db.constraint.DbConstraints
import dev.trening.engine.model.SafetySymptom
import net.zetetic.database.sqlcipher.SQLiteDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** SQLCipher na uređaju (TECH 10.6): ključ, pogrešan ključ, rekey, PRAGMA na svakoj konekciji, oštećen fajl. */
@RunWith(AndroidJUnit4::class)
class DatabaseOpenerTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var name: String
    private lateinit var opener: DatabaseOpener
    private val opened = mutableListOf<TreningDatabase>()

    @Before
    fun setUp() {
        name = "test-${UUID.randomUUID()}.db"
        opener = DatabaseOpener(context, name)
    }

    @After
    fun tearDown() {
        opened.forEach { it.close() }
        context.deleteDatabase(name)
    }

    private fun key(seed: Int): ByteArray = ByteArray(DbKeyFile.DB_KEY_SIZE) { (seed * 31 + it).toByte() }

    private fun openOk(dbKey: ByteArray): TreningDatabase {
        val result = opener.open(dbKey)
        assertTrue("očekivan uspeh, a dobijeno $result", result is OpenResult.Success)
        return (result as OpenResult.Success).value.also { opened += it }
    }

    private fun closeAll() {
        opened.forEach { it.close() }
        opened.clear()
    }

    private fun SupportSQLiteDatabase.pragma(sql: String): Long =
        query(sql).use {
            it.moveToFirst()
            it.getLong(0)
        }

    @Test
    fun bazaSeOtvaraKljucemIFajlNijeCitljivSqlite() {
        val dbKey = key(1)
        val db = openOk(dbKey)
        assertTrue("ključ mora biti obrisan posle otvaranja", dbKey.isWiped())
        val rows = db.openHelper.writableDatabase.pragma("SELECT COUNT(*) FROM app_meta")
        assertEquals(1L, rows)
        closeAll()

        val header = ByteArray(16)
        RandomAccessFile(opener.databaseFile, "r").use { it.readFully(header) }
        assertFalse(String(header, Charsets.US_ASCII).startsWith("SQLite format 3"))

        // Ponovo otvaranje istim ključem vidi iste podatke.
        assertEquals(1L, openOk(key(1)).openHelper.writableDatabase.pragma("SELECT COUNT(*) FROM app_meta"))
    }

    @Test
    fun zamrznutaSemaIJsonProvereNaSqlCipheru() {
        val sql = openOk(key(1)).openHelper.writableDatabase
        val tables =
            sql.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
                buildSet {
                    while (cursor.moveToNext()) add(cursor.getString(0))
                }
            }
        val internal = setOf("android_metadata", "room_master_table", "sqlite_sequence")
        assertEquals(BackupTableOrder.export.toSet() + "app_meta", tables - internal)
        val expectedTriggers = DbConstraints.all.flatMap(Constraint::triggerNames).toSet()
        assertEquals(expectedTriggers, DbConstraints.installedTriggerNames(sql))
        sql.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
        sql.query("PRAGMA integrity_check").use {
            assertTrue(it.moveToFirst())
            assertEquals("ok", it.getString(0))
            assertFalse(it.moveToNext())
        }

        assertEquals(1L, sql.pragma("SELECT json_valid('{}')"))
        assertEquals(0L, sql.pragma("SELECT json_valid('{')"))
        sql.execSQL("INSERT INTO training_profile (id, created_at, updated_at) VALUES (1, 0, 0)")
        val badProfile =
            assertThrows(SQLiteConstraintException::class.java) {
                sql.execSQL("UPDATE training_profile SET rule_overrides_json = '{' WHERE id = 1")
            }
        assertTrue(badProfile.message.orEmpty().contains("chk_training_profile_rule_overrides_json"))

        val insert =
            "INSERT INTO safety_event (occurred_at, local_date, symptoms_json, action, advice_code) " +
                "VALUES (0, '2026-11-20', ?, 'stop_session', 'test')"
        val symptom = SafetySymptom.entries.first().code
        sql.execSQL(insert, arrayOf<Any>("[\"$symptom\"]"))
        for (invalid in listOf("{", "[]", "[null]", "[1]", "[\"unknown\"]")) {
            val badSymptoms =
                assertThrows(SQLiteConstraintException::class.java) { sql.execSQL(insert, arrayOf<Any>(invalid)) }
            assertTrue(badSymptoms.message.orEmpty().contains("chk_safety_event_symptoms"))
        }
    }

    @Test
    fun pogresanKljucDajeWrongKeyIFajlOstaje() {
        openOk(key(1))
        closeAll()
        val size = opener.databaseFile.length()

        val wrong = key(2)
        assertEquals(OpenResult.Failure(DbOpenFailure.WrongKey), opener.open(wrong))
        assertTrue(wrong.isWiped())
        assertEquals(size, opener.databaseFile.length())
        // Pravi ključ i dalje radi.
        openOk(key(1))
    }

    @Test
    fun rekeyMenjaKljuc() {
        openOk(key(1))
        closeAll()

        val oldKey = key(1)
        val newKey = key(3)
        assertEquals(OpenResult.Success(Unit), opener.rekey(oldKey, newKey))
        assertTrue(oldKey.isWiped())
        assertFalse("novi ključ ostaje pozivaocu", newKey.isWiped())

        assertEquals(OpenResult.Failure(DbOpenFailure.WrongKey), opener.open(key(1)))
        assertEquals(1L, openOk(newKey).openHelper.writableDatabase.pragma("SELECT COUNT(*) FROM app_meta"))
    }

    @Test
    fun rekeyPogresnimStarimKljucemDajeWrongKey() {
        openOk(key(1))
        closeAll()
        assertEquals(OpenResult.Failure(DbOpenFailure.WrongKey), opener.rekey(key(2), key(3)))
        openOk(key(1))
    }

    @Test
    fun ostecenaStranicaDajeDatabaseCorrupt() {
        openOk(key(1))
        closeAll()
        val file = opener.databaseFile
        assertTrue("baza mora imati više stranica", file.length() > PAGE_SIZE * 4)
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(PAGE_SIZE * 2 + 100)
            raf.write(ByteArray(64) { 0x5A })
        }
        assertEquals(OpenResult.Failure(DbOpenFailure.DatabaseCorrupt), opener.open(key(1)))
        assertTrue("oštećen fajl se ne briše", file.exists())
    }

    @Test
    fun izmenjenIdentityHashDajeSchemaMismatchIFajlOstaje() {
        openOk(key(1))
        closeAll()
        val size = opener.databaseFile.length()
        val original = identityHash()
        setIdentityHash("0123456789abcdef0123456789abcdef")

        val dbKey = key(1)
        val result = opener.open(dbKey)

        // Šema ne odgovara: ključ je ispravan, pa to nije WrongKey ni DatabaseCorrupt (nema "Počni od nule").
        assertEquals(OpenResult.Failure(DbOpenFailure.SchemaMismatch), result)
        assertFalse(DbOpenFailure.SchemaMismatch.needsRecovery)
        assertTrue(dbKey.isWiped())
        assertTrue("fajl baze se ne briše", opener.databaseFile.isFile)
        assertEquals(size, opener.databaseFile.length())

        // Vraćen hash: ista baza se otvara sa istim podacima.
        setIdentityHash(original)
        assertEquals(1L, openOk(key(1)).openHelper.writableDatabase.pragma("SELECT COUNT(*) FROM app_meta"))
    }

    @Test
    fun pragmeNaKonekcijiKojaPiseIKojaCita() {
        val db = openOk(key(1))
        val writer = db.openHelper.writableDatabase
        assertEquals(1L, writer.pragma("PRAGMA foreign_keys"))
        assertEquals(1L, writer.pragma("PRAGMA secure_delete"))

        // Čitanje sa druge niti (Room upiti idu sa pozadinskih niti).
        val executor = Executors.newSingleThreadExecutor()
        try {
            val reader = db.openHelper.readableDatabase
            val values =
                executor
                    .submit<Pair<Long, Long>> {
                        reader.pragma("SELECT * FROM pragma_foreign_keys") to
                            reader.pragma("SELECT * FROM pragma_secure_delete")
                    }.get(10, TimeUnit.SECONDS)
            assertEquals(1L to 1L, values)
        } finally {
            executor.shutdownNow()
        }
        closeAll()

        // Konekcija samo za čitanje, otvorena direktno istim hook-om, takođe dobija obe PRAGMA vrednosti.
        val passphrase = SqlCipherKey.passphrase(key(1))
        try {
            SQLiteDatabase
                .openDatabase(
                    opener.databaseFile.path,
                    passphrase,
                    null,
                    SQLiteDatabase.OPEN_READONLY,
                    null,
                    SecurePragmasHook,
                ).use { readOnly ->
                    assertEquals(1L, readOnly.pragma("PRAGMA foreign_keys"))
                    assertEquals(1L, readOnly.pragma("PRAGMA secure_delete"))
                }
        } finally {
            passphrase.wipe()
        }
    }

    @Test
    fun ceoTokKeyManagerIBaza() {
        val manager =
            KeyManager(
                DbKeyFileStore(
                    File(File(context.noBackupFilesDir, "test-flow-${UUID.randomUUID()}"), DbKeyFile.FILE_NAME),
                ),
                KekPolicy(
                    "trening.db.kek.flow.${UUID.randomUUID()}",
                    userAuthenticationRequired = false,
                    unlockedDeviceRequired = false,
                ),
            )
        try {
            manager.createKek()
            val dbKey = manager.generateDbKey()
            val encrypt = (manager.encryptCipher() as OpenResult.Success).value
            assertEquals(OpenResult.Success(Unit), manager.wrap(encrypt, dbKey))
            openOk(dbKey)
            closeAll()

            val decrypt = (manager.decryptCipher() as OpenResult.Success).value
            val unwrapped = (manager.unwrap(decrypt) as OpenResult.Success).value
            openOk(unwrapped)
            closeAll()

            // Simulirana invalidacija (TECH 10.6): obrisan alias → KeyInvalidated, bez pada, baza ostaje.
            manager.deleteKek()
            assertEquals(OpenResult.Failure(DbOpenFailure.KeyInvalidated), manager.decryptCipher())
            assertTrue(opener.databaseExists())
        } finally {
            manager.deleteKek()
            manager.deleteKeyFile()
        }
    }

    private fun withRawDatabase(block: (SQLiteDatabase) -> Unit) {
        val passphrase = SqlCipherKey.passphrase(key(1))
        try {
            SQLiteDatabase
                .openDatabase(
                    opener.databaseFile.path,
                    passphrase,
                    null,
                    SQLiteDatabase.OPEN_READWRITE,
                    null,
                    SecurePragmasHook,
                ).use(block)
        } finally {
            passphrase.wipe()
        }
    }

    private fun identityHash(): String {
        var hash = ""
        withRawDatabase { raw ->
            raw.rawQuery("SELECT identity_hash FROM room_master_table WHERE id = 42", emptyArray<String>()).use {
                assertTrue(it.moveToFirst())
                hash = it.getString(0)
            }
        }
        return hash
    }

    private fun setIdentityHash(hash: String) {
        withRawDatabase { it.execSQL("UPDATE room_master_table SET identity_hash = '$hash' WHERE id = 42") }
    }

    private companion object {
        const val PAGE_SIZE = 4096L
    }
}
