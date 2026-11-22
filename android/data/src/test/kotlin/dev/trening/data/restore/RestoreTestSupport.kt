package dev.trening.data.restore

import dev.trening.data.backup.BackupPayload
import dev.trening.data.backup.BackupRow
import dev.trening.data.db.TreningDatabase
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

/** Zajednički pomoćnici testova restore-a: šema v1 iz Room izvoza i generički redovi po tipu kolone. */
internal object RestoreTestSupport {
    val schemaFile = File("schemas/${TreningDatabase::class.java.name}/1.json")

    fun schemaV1(): RestoreSchema = checkNotNull(RestoreSchema.parse(schemaFile.readText())) { "šema v1" }

    fun emptyPayload(schema: RestoreSchema = schemaV1()): BackupPayload =
        BackupPayload(
            schemaVersion = schema.version,
            appVersion = "0.1.0 (1)",
            engineVersion = "2.0.0",
            createdAtEpochMs = 1_763_100_000_000L,
            sourceInstallationId = "izvor",
            preferences = emptyMap(),
            tables =
                schema.tables
                    .map { it.name }
                    .filterNot { it == "app_meta" }
                    .associateWith { emptyList() },
        )

    /** Red koji prolazi proveru tipova (ne i triggere): brojevi, tekst i `NULL` gde je dozvoljen. */
    fun genericRow(
        table: SchemaTable,
        overrides: Map<String, JsonPrimitive> = emptyMap(),
    ): BackupRow =
        table.columns.associate { column ->
            column.name to
                (
                    overrides[column.name]
                        ?: when {
                            !column.notNull -> JsonNull
                            column.affinity == "INTEGER" -> JsonPrimitive(1)
                            column.affinity == "REAL" -> JsonPrimitive(1.5)
                            column.name.endsWith("_json") -> JsonPrimitive("{}")
                            else -> JsonPrimitive("x")
                        }
                )
        }

    fun BackupPayload.withRows(
        table: String,
        rows: List<BackupRow>,
    ): BackupPayload = copy(tables = tables + (table to rows))
}
