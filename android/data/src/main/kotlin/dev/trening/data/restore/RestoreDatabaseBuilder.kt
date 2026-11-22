package dev.trening.data.restore

import android.database.SQLException
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.SupportSQLiteStatement
import dev.trening.data.db.constraint.Constraint
import dev.trening.data.db.constraint.DbConstraints
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Pravi privremenu bazu u šemi backupa (TECH 7.6.4, DB 7.2) preko [SupportSQLiteOpenHelper.Factory]: u
 * produkciji SQLCipher sa novim `dbKey`, u JVM testovima običan SQLite. Koraci:
 * 1. [createSchema] (u `onCreate`): tabele i indeksi iz Room izvoza, `room_master_table` sa identity hash-om,
 *    pa `chk_*`/`imm_*` triggeri ([DbConstraints.reinstall]);
 * 2. [insertRows]: jedna transakcija sa `PRAGMA defer_foreign_keys = ON`, svaki red sa originalnim id-jem po
 *    redosledu iz DB 7.2 (triggeri proveravaju svaki red);
 * 3. [verify]: `foreign_key_check` i `integrity_check` moraju biti čisti.
 * Greške su [RestoreInvalidException]; bazu zatvara i briše pozivalac.
 */
object RestoreDatabaseBuilder {
    /**
     * Otvara (pravi) bazu sa šemom [schema] i verzijom `user_version = schema.version`. Constraint-i su
     * funkcija verzije ([constraintsFor]): kad šema postane starija od koda, svaka verzija nosi svoje provere
     * (DB 7.2.2); do T088 postoji samo verzija 1 i važe sve provere iz koda.
     */
    fun open(
        factory: SupportSQLiteOpenHelper.Factory,
        configuration: SupportSQLiteOpenHelper.Configuration.Builder,
        schema: RestoreSchema,
        constraintsFor: (Int) -> List<Constraint> = { DbConstraints.all },
    ): SupportSQLiteOpenHelper {
        val callback =
            object : SupportSQLiteOpenHelper.Callback(schema.version) {
                override fun onConfigure(db: SupportSQLiteDatabase) {
                    db.setForeignKeyConstraintsEnabled(true)
                }

                override fun onCreate(db: SupportSQLiteDatabase) =
                    createSchema(db, schema, constraintsFor(schema.version))

                override fun onUpgrade(
                    db: SupportSQLiteDatabase,
                    oldVersion: Int,
                    newVersion: Int,
                ) = Unit
            }
        return factory.create(configuration.callback(callback).build())
    }

    fun createSchema(
        db: SupportSQLiteDatabase,
        schema: RestoreSchema,
        constraints: List<Constraint>,
    ) {
        schema.tables.forEach { table ->
            db.execSQL(table.createSql)
            table.indexSql.forEach(db::execSQL)
        }
        schema.setupQueries.forEach(db::execSQL)
        DbConstraints.reinstall(db, constraints)
    }

    /** Umeće sve korake u jednoj transakciji; svaka greška baze je [RestoreInvalidException] (ništa se ne upisuje). */
    fun insertRows(
        db: SupportSQLiteDatabase,
        steps: List<RestoreStep>,
    ) {
        db.beginTransaction()
        try {
            db.query("PRAGMA defer_foreign_keys = ON").use { it.moveToFirst() }
            for (step in steps) {
                if (step.rows.isEmpty()) continue
                insertTable(db, step)
            }
            db.setTransactionSuccessful()
        } catch (_: SQLException) {
            throw RestoreInvalidException("row_rejected")
        } finally {
            try {
                db.endTransaction()
            } catch (_: SQLException) {
                // Odložena FK provera pada pri commit-u: baza je ostala bez upisa, a razlog je dole.
                throw RestoreInvalidException("foreign_key")
            }
        }
    }

    /** `foreign_key_check` i `integrity_check` moraju biti čisti (TECH 7.6.4). */
    fun verify(db: SupportSQLiteDatabase) {
        db.query("PRAGMA foreign_key_check").use { if (it.moveToFirst()) throw RestoreInvalidException("foreign_key") }
        db.query("PRAGMA integrity_check").use { cursor ->
            val ok = cursor.moveToFirst() && cursor.getString(0) == "ok" && cursor.count == 1
            if (!ok) throw RestoreInvalidException("integrity")
        }
    }

    /**
     * `app_meta` se pravi nov na cilju (DB 7.2): samo osnovne kolone, bez `restored_*` (njih postavlja
     * [markRestored] na bazi u tekućoj šemi, pa raniji backup ne zavisi od kolona koje u njegovoj šemi ne postoje).
     */
    fun insertAppMeta(
        db: SupportSQLiteDatabase,
        installationId: String,
        createdAtEpochMs: Long,
        createdSchemaVersion: Int,
    ) {
        db.execSQL(
            "INSERT INTO app_meta (id, installation_id, created_at, created_schema_version) VALUES (1, ?, ?, ?)",
            arrayOf<Any>(installationId, createdAtEpochMs, createdSchemaVersion),
        )
    }

    /** `app_meta.restored_*` (DB 7.2, korak 6). */
    fun markRestored(
        db: SupportSQLiteDatabase,
        restoredAtEpochMs: Long,
        fromSchemaVersion: Int,
        backupCreatedAtEpochMs: Long,
    ) {
        db.execSQL(
            "UPDATE app_meta SET restored_at = ?, restored_from_schema_version = ?, " +
                "restored_backup_created_at = ? WHERE id = 1",
            arrayOf<Any>(restoredAtEpochMs, fromSchemaVersion, backupCreatedAtEpochMs),
        )
    }

    private fun insertTable(
        db: SupportSQLiteDatabase,
        step: RestoreStep,
    ) {
        val columns = step.table.columns.map { it.name }
        val sql =
            "INSERT INTO \"${step.table.name}\" (${columns.joinToString(", ") { "\"$it\"" }}) " +
                "VALUES (${columns.joinToString(", ") { "?" }})"
        val statement = db.compileStatement(sql)
        try {
            for (row in step.rows) {
                statement.clearBindings()
                columns.forEachIndexed { index, name -> statement.bind(index + 1, row.getValue(name)) }
                statement.executeInsert()
            }
        } finally {
            statement.close()
        }
    }

    private fun SupportSQLiteStatement.bind(
        index: Int,
        value: JsonPrimitive,
    ) {
        when {
            value is JsonNull -> bindNull(index)
            value.isString -> bindString(index, value.content)
            else -> {
                val whole = value.longOrNull
                if (whole != null) bindLong(index, whole) else bindDouble(index, value.content.toDouble())
            }
        }
    }
}
