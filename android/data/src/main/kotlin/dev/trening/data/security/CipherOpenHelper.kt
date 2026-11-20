package dev.trening.data.security

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import net.zetetic.database.sqlcipher.SQLiteConnection
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook

/**
 * `foreign_keys` i `secure_delete` (DB 1.7) na **svakoj** SQLCipher konekciji, odmah posle ključa
 * (review T090): `onOpen` vidi samo konekciju koja otvara bazu.
 */
object SecurePragmasHook : SQLiteDatabaseHook {
    override fun preKey(connection: SQLiteConnection) = Unit

    override fun postKey(connection: SQLiteConnection) {
        connection.execute("PRAGMA foreign_keys = ON", null, null)
        // secure_delete vraća red sa novom vrednošću, pa ide kroz executeForLong.
        connection.executeForLong("PRAGMA secure_delete = ON", null, null)
    }
}

/**
 * Omotač oko SQLCipher fabrike:
 * - `onConfigure` uključuje `setForeignKeyConstraintsEnabled(true)`, jer SQLCipher posle `postKey` postavlja
 *   `foreign_keys` po konfiguraciji konekcije (podrazumevano OFF) i poništio bi [SecurePragmasHook];
 * - `onCorruption` ne briše fajl baze (TECH 6.4: fajl ostaje dok korisnik ne izabere oporavak).
 */
class CipherOpenHelperFactory(
    private val delegate: SupportSQLiteOpenHelper.Factory,
    private val beforeUpgrade: (Int) -> Unit = {},
) : SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper =
        delegate.create(
            SupportSQLiteOpenHelper.Configuration
                .builder(configuration.context)
                .name(configuration.name)
                .callback(ConfiguringCallback(configuration.callback, beforeUpgrade))
                .noBackupDirectory(configuration.useNoBackupDirectory)
                .allowDataLossOnRecovery(configuration.allowDataLossOnRecovery)
                .build(),
        )

    private class ConfiguringCallback(
        private val delegate: SupportSQLiteOpenHelper.Callback,
        private val beforeUpgrade: (Int) -> Unit,
    ) : SupportSQLiteOpenHelper.Callback(delegate.version) {
        override fun onConfigure(db: SupportSQLiteDatabase) {
            db.setForeignKeyConstraintsEnabled(true)
            delegate.onConfigure(db)
        }

        override fun onCreate(db: SupportSQLiteDatabase) = delegate.onCreate(db)

        override fun onUpgrade(
            db: SupportSQLiteDatabase,
            oldVersion: Int,
            newVersion: Int,
        ) {
            beforeUpgrade(oldVersion)
            delegate.onUpgrade(db, oldVersion, newVersion)
        }

        override fun onDowngrade(
            db: SupportSQLiteDatabase,
            oldVersion: Int,
            newVersion: Int,
        ) = delegate.onDowngrade(db, oldVersion, newVersion)

        override fun onOpen(db: SupportSQLiteDatabase) = delegate.onOpen(db)

        override fun onCorruption(db: SupportSQLiteDatabase) = Unit
    }
}
