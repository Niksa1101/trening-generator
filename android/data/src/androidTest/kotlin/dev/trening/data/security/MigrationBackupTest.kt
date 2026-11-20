package dev.trening.data.security

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class MigrationBackupTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "migration-${UUID.randomUUID()}.db"
    private val databaseFile = context.getDatabasePath(name)
    private val backupFile = File(databaseFile.parentFile, "$name.pre-v1")

    @Before
    fun createVersionOne() {
        DatabaseOpener.loadSqlCipher()
        val passphrase = testPassphrase()
        try {
            helper(1, passphrase).use { opening ->
                opening.writableDatabase.execSQL("INSERT INTO example VALUES (19)")
            }
        } finally {
            passphrase.wipe()
        }
    }

    @After
    fun cleanUp() {
        context.deleteDatabase(name)
        backupFile.delete()
    }

    @Test
    fun neuspešnaMigracijaVraćaStaruŠifrovanuBazu() {
        assertRestored(failAfterCommit = false)
    }

    @Test
    fun greškaPosleUpisaNoveVerzijeVraćaKopiju() {
        assertRestored(failAfterCommit = true)
    }

    private fun assertRestored(failAfterCommit: Boolean) {
        val original = databaseFile.readBytes()
        val checkpoint = MigrationBackup(databaseFile)
        val passphrase = testPassphrase()
        try {
            val upgrading =
                helper(
                    version = 2,
                    passphrase = passphrase,
                    beforeUpgrade = checkpoint::beforeUpgrade,
                    upgrade = { db ->
                        assertArrayEquals(original, backupFile.readBytes())
                        db.execSQL("UPDATE example SET value = 42")
                        if (!failAfterCommit) error("Simulirana greška migracije")
                    },
                    onOpen = {
                        if (failAfterCommit) error("Simulirana greška otvaranja posle migracije")
                    },
                )
            assertEquals(
                OpenResult.Failure(DbOpenFailure.SchemaMismatch),
                checkpoint.open(upgrading::close) { upgrading.writableDatabase },
            )
            assertArrayEquals(original, databaseFile.readBytes())
            assertArrayEquals(original, backupFile.readBytes())

            helper(1, passphrase).use { opening ->
                val restored = opening.writableDatabase
                assertEquals(1, restored.version)
                restored.query("SELECT value FROM example").use { rows ->
                    assertTrue(rows.moveToFirst())
                    assertEquals(19, rows.getInt(0))
                }
            }
        } finally {
            passphrase.wipe()
        }
    }

    private fun helper(
        version: Int,
        passphrase: ByteArray,
        beforeUpgrade: (Int) -> Unit = {},
        upgrade: (SupportSQLiteDatabase) -> Unit = {},
        onOpen: () -> Unit = {},
    ): SupportSQLiteOpenHelper {
        val callback =
            object : SupportSQLiteOpenHelper.Callback(version) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE example (value INTEGER NOT NULL)")
                }

                override fun onUpgrade(
                    db: SupportSQLiteDatabase,
                    oldVersion: Int,
                    newVersion: Int,
                ) = upgrade(db)

                override fun onOpen(db: SupportSQLiteDatabase) = onOpen()
            }
        val configuration =
            SupportSQLiteOpenHelper.Configuration
                .builder(context)
                .name(name)
                .callback(callback)
                .build()
        return CipherOpenHelperFactory(SupportOpenHelperFactory(passphrase, SecurePragmasHook, false), beforeUpgrade)
            .create(configuration)
    }

    private fun testPassphrase(): ByteArray = SqlCipherKey.passphrase(ByteArray(DbKeyFile.DB_KEY_SIZE) { it.toByte() })
}
