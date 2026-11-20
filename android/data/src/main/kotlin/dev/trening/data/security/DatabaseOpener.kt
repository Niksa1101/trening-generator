package dev.trening.data.security

import android.content.Context
import android.database.sqlite.SQLiteDatabaseCorruptException
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.TreningDatabaseCallback
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File

/**
 * Otvara [TreningDatabase] kao SQLCipher bazu sa raw ključem (TECH 6.3, D86).
 *
 * - Ključ je `x'<64 hex>'` ([SqlCipherKey]), bez PBKDF2, kroz `SupportOpenHelperFactory`.
 * - Baza ima **jednu** konekciju (journal `TRUNCATE`, bez WAL-a): SQLCipher čuva passphrase da bi ključao
 *   svaku novu konekciju, pa se ključ može obrisati odmah posle otvaranja samo ako nove konekcije nema.
 *   Zato su u `:data` zabranjeni `setAutoCloseTimeout` (zatvara i ponovo otvara bazu, a ključ je već obrisan),
 *   WAL i `enableWriteAheadLogging` (konekcije za čitanje); proverava `DataHygieneTest`. Svaka buduća potreba
 *   za novom konekcijom traži novu odluku (ključ bi morao ponovo da se odmota uz potvrdu).
 * - `foreign_keys` i `secure_delete` se postavljaju na svakoj konekciji ([SecurePragmasHook],
 *   [CipherOpenHelperFactory]), a `TreningDatabaseCallback.onOpen` ih ponavlja.
 * - Greške su [DbOpenFailure]; fajl baze se nikad ne briše ovde.
 */
class DatabaseOpener(
    context: Context,
    private val name: String = TreningDatabase.FILE_NAME,
    private val callback: RoomDatabase.Callback = TreningDatabaseCallback(),
) {
    private val appContext: Context = context.applicationContext

    val databaseFile: File get() = appContext.getDatabasePath(name)

    fun databaseExists(): Boolean = databaseFile.isFile

    /**
     * Otvara (ili pravi) bazu ključem [dbKey]. **Preuzima** [dbKey]: niz je obrisan kad se funkcija vrati,
     * kao i passphrase koji je dobio SQLCipher. Uspeh znači da je ključ prihvaćen, šema proverena
     * (Room identity) i `quick_check` prošao.
     */
    @Synchronized
    fun open(dbKey: ByteArray): OpenResult<TreningDatabase> {
        loadSqlCipher()
        val passphrase =
            try {
                SqlCipherKey.passphrase(dbKey)
            } finally {
                dbKey.wipe()
            }
        val migrationBackup = MigrationBackup(databaseFile)
        var database: TreningDatabase? = null
        return try {
            migrationBackup.open(closeDatabase = { database?.close() }) {
                val room =
                    TreningDatabase
                        .builder(appContext, name, callback)
                        .openHelperFactory(
                            CipherOpenHelperFactory(
                                SupportOpenHelperFactory(passphrase, SecurePragmasHook, false),
                                migrationBackup::beforeUpgrade,
                            ),
                        ).setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                        .build()
                database = room
                val db = room.openHelper.writableDatabase
                if (!quickCheckOk(db)) throw SQLiteDatabaseCorruptException("Database quick check failed")
                room
            }
        } finally {
            passphrase.wipe()
        }
    }

    /**
     * Menja ključ zatvorene baze (`PRAGMA rekey`, TECH 6.3; npr. posle restore-a, T061). Briše [oldKey];
     * [newKey] ostaje pozivaocu, jer ga posle treba umotati ([KeyManager.wrap]).
     */
    @Synchronized
    fun rekey(
        oldKey: ByteArray,
        newKey: ByteArray,
    ): OpenResult<Unit> {
        loadSqlCipher()
        if (!databaseExists()) {
            oldKey.wipe()
            return OpenResult.Failure(DbOpenFailure.DatabaseCorrupt)
        }
        val oldPassphrase =
            try {
                SqlCipherKey.passphrase(oldKey)
            } finally {
                oldKey.wipe()
            }
        val newPassphrase = SqlCipherKey.passphrase(newKey)
        return try {
            SQLiteDatabase
                .openDatabase(
                    databaseFile.path,
                    oldPassphrase,
                    null,
                    SQLiteDatabase.OPEN_READWRITE,
                    null,
                    SecurePragmasHook,
                ).use { it.changePassword(newPassphrase) }
            OpenResult.Success(Unit)
        } catch (e: RuntimeException) {
            OpenResult.Failure(DbOpenFailures.fromDatabase(e))
        } finally {
            oldPassphrase.wipe()
            newPassphrase.wipe()
        }
    }

    private fun quickCheckOk(db: SupportSQLiteDatabase): Boolean =
        db.query("PRAGMA quick_check").use { cursor ->
            cursor.moveToFirst() && cursor.getString(0) == "ok" && cursor.count == 1
        }

    companion object {
        @Volatile private var loaded = false

        /** SQLCipher je native biblioteka; mora da se učita pre prve upotrebe. */
        fun loadSqlCipher() {
            if (!loaded) {
                synchronized(this) {
                    if (!loaded) {
                        System.loadLibrary("sqlcipher")
                        loaded = true
                    }
                }
            }
        }
    }
}
