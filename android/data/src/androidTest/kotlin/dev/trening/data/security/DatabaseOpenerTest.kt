package dev.trening.data.security

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.trening.data.db.TreningDatabase
import net.zetetic.database.sqlcipher.SQLiteDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    private companion object {
        const val PAGE_SIZE = 4096L
    }
}
