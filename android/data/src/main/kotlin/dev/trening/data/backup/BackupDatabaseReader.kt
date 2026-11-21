package dev.trening.data.backup

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.trening.data.db.TreningDatabase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/** Sadržaj baze za izvoz: sve tabele u redosledu DB 7.2 (jedan ključ po tabeli) i id instalacije. */
class BackupDatabaseSnapshot(
    val installationId: String,
    val tables: Map<String, List<BackupRow>>,
)

/**
 * Čita sve tabele u **jednoj** transakciji (konzistentan snapshot, DB 7.2, TECH 7.4), kao sirove vrednosti
 * (INTEGER, TEXT, NULL; `*_json` ostaju stringovi), redom po primarnom ključu. Ne koristi DAO-e ni entitete, pa
 * ništa ne prolazi kroz konvertere i `*_json` kolone ostaju bajt-identične.
 *
 * Baza ima jednu konekciju (D128): druge niti čekaju dok čitanje traje, pa se Argon2id i upis fajla rade
 * **posle** čitanja, nad već pročitanim redovima. Jedan snapshot živi u memoriji koliko traje izvoz (godina
 * podataka je reda desetina MB, DB 8).
 */
class BackupDatabaseReader(
    private val database: TreningDatabase,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val tableNames: List<String> = BackupTableOrder.export,
) {
    suspend fun read(): BackupDatabaseSnapshot = withContext(io) { readBlocking() }

    private fun readBlocking(): BackupDatabaseSnapshot {
        val db = database.openHelper.readableDatabase
        // Jedna nit od početka do kraja (nema suspend tačaka): transakcija je vezana za nit.
        db.beginTransactionNonExclusive()
        try {
            val installationId =
                db.query("SELECT installation_id FROM app_meta WHERE id = 1").use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else ""
                }
            val tables = LinkedHashMap<String, List<BackupRow>>()
            for (table in tableNames) {
                tables[table] = readTable(db, table)
            }
            db.setTransactionSuccessful()
            return BackupDatabaseSnapshot(installationId, tables)
        } finally {
            db.endTransaction()
        }
    }

    private fun readTable(
        db: SupportSQLiteDatabase,
        table: String,
    ): List<BackupRow> {
        require(SAFE_NAME.matches(table)) { "Neispravno ime tabele" }
        val order = primaryKeyColumns(db, table).joinToString(", ") { "\"$it\"" }
        val rows = ArrayList<BackupRow>()
        db.query("SELECT * FROM \"$table\" ORDER BY $order").use { cursor ->
            val names = cursor.columnNames
            while (cursor.moveToNext()) {
                val row = LinkedHashMap<String, JsonPrimitive>(names.size * 2)
                for (i in names.indices) {
                    row[names[i]] = rawValue(cursor, i)
                }
                rows += row
            }
        }
        return rows
    }

    /** Kolone primarnog ključa po redosledu (`PRAGMA table_info`); bez ključa se ide po `rowid`. */
    private fun primaryKeyColumns(
        db: SupportSQLiteDatabase,
        table: String,
    ): List<String> {
        val columns = ArrayList<Pair<Int, String>>()
        db.query("PRAGMA table_info(\"$table\")").use { cursor ->
            val nameIndex = cursor.getColumnIndexOrThrow("name")
            val pkIndex = cursor.getColumnIndexOrThrow("pk")
            while (cursor.moveToNext()) {
                val position = cursor.getInt(pkIndex)
                if (position > 0) columns += position to cursor.getString(nameIndex)
            }
        }
        return columns.sortedBy { it.first }.map { it.second }.ifEmpty { listOf("rowid") }
    }

    private fun rawValue(
        cursor: Cursor,
        index: Int,
    ): JsonPrimitive =
        when (cursor.getType(index)) {
            Cursor.FIELD_TYPE_NULL -> JsonNull
            Cursor.FIELD_TYPE_INTEGER -> JsonPrimitive(cursor.getLong(index))
            Cursor.FIELD_TYPE_FLOAT -> JsonPrimitive(cursor.getDouble(index))
            Cursor.FIELD_TYPE_STRING -> JsonPrimitive(cursor.getString(index))
            // Šema nema BLOB kolone (DB 3); sirov bajt bez prikaza bi tiho promenio podatak.
            else -> error("Kolona ${cursor.getColumnName(index)} ima nepodržan tip")
        }

    private companion object {
        val SAFE_NAME = Regex("[a-z][a-z0-9_]*")
    }
}
