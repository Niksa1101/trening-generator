package dev.trening.data.restore

import dev.trening.data.backup.BackupPayload
import dev.trening.data.backup.BackupRow
import dev.trening.data.backup.BackupTableOrder
import dev.trening.engine.model.EngineStorageJson
import dev.trening.engine.model.PlanLayer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** Payload ne odgovara šemi ili nije ispravan. [code] je kratak kod (tabela, kolona), nikad vrednost iz reda. */
class RestoreInvalidException(
    val code: String,
) : Exception(code)

/** Jedan korak umetanja: [rows] jedne tabele (kod `plan_day` samo jedan sloj), u redosledu iz fajla. */
class RestoreStep(
    val table: SchemaTable,
    val rows: List<BackupRow>,
)

/**
 * Provera payload-a pre ijednog upisa (TECH 7.6.3, DB 7.2): poznate tabele, tačan skup kolona, tipovi i
 * `NULL`, sloj `plan_day` i da su `*_json` kolone ispravan JSON (čita se kroz `EngineStorageJson`, D121).
 * Enum vrednosti i opsege proveravaju `chk_*` triggeri pri umetanju (DB 1.5), jer ista pravila ne treba pisati
 * dvaput. Nikad ne prosleđuje sadržaj reda dalje, ni u poruci izuzetka.
 */
object RestorePayloadValidator {
    /** Tabele koje payload ne nosi i koje se prave na cilju (`app_meta`, DB 7.2). */
    private val NOT_EXPORTED = setOf("app_meta")

    /**
     * Pravi korake umetanja po [BackupTableOrder.restore] za tabele iz [schema]. Baca [RestoreInvalidException]
     * za nepoznatu ili nedostajuću tabelu, pogrešne kolone i tipove, nepoznat sloj i loš JSON.
     */
    fun validate(
        payload: BackupPayload,
        schema: RestoreSchema,
    ): List<RestoreStep> {
        if (payload.schemaVersion != schema.version) throw RestoreInvalidException("schema_version")
        val expected = schema.tables.map { it.name }.filterNot { it in NOT_EXPORTED }
        val unknown = payload.tables.keys.filterNot { it in expected }
        if (unknown.isNotEmpty()) throw RestoreInvalidException("unknown_table:${unknown.first()}")
        for (name in expected) {
            if (name !in payload.tables) throw RestoreInvalidException("missing_table:$name")
        }
        val steps =
            BackupTableOrder.restore
                .filter { step -> schema.table(step.tableName) != null && step.tableName !in NOT_EXPORTED }
                .map { step ->
                    val table =
                        schema.table(step.tableName) ?: throw RestoreInvalidException("schema:${step.tableName}")
                    val rows =
                        payload.tables.getValue(step.tableName).let { all ->
                            selectLayer(table, all, step.planLayer)
                        }
                    RestoreStep(table, rows)
                }
        // Tabela iz šeme koja nije u redosledu iz DB 7.2 se ne bi umetnula: greška koda, ne korisnika.
        val covered = steps.mapTo(hashSetOf()) { it.table.name }
        expected.firstOrNull { it !in covered }?.let { throw RestoreInvalidException("unordered_table:$it") }
        steps.forEach { validateRows(it.table, it.rows) }
        return steps
    }

    private fun selectLayer(
        table: SchemaTable,
        rows: List<BackupRow>,
        layer: PlanLayer?,
    ): List<BackupRow> {
        if (table.name != PLAN_DAY) return rows
        val codes = PlanLayer.entries.map { it.code }.toSet()
        if (rows.any { (it[LAYER] as? JsonPrimitive)?.takeIf { v -> v.isString }?.content !in codes }) {
            throw RestoreInvalidException("plan_layer")
        }
        return rows.filter { (it.getValue(LAYER) as JsonPrimitive).content == layer?.code }
    }

    private fun validateRows(
        table: SchemaTable,
        rows: List<BackupRow>,
    ) {
        for (row in rows) {
            if (row.keys != table.columnNames) throw RestoreInvalidException("columns:${table.name}")
            for (column in table.columns) {
                validateValue(table.name, column, row.getValue(column.name))
            }
        }
    }

    private fun validateValue(
        table: String,
        column: SchemaColumn,
        value: JsonPrimitive,
    ) {
        if (value is JsonNull) {
            if (column.notNull) throw RestoreInvalidException("null:$table.${column.name}")
            return
        }
        val ok =
            when (column.affinity) {
                "INTEGER" -> !value.isString && value.longOrNull != null
                "REAL" -> !value.isString && value.doubleOrNull != null
                "TEXT" -> value.isString
                else -> false
            }
        if (!ok) throw RestoreInvalidException("type:$table.${column.name}")
        if (column.name.endsWith(JSON_SUFFIX) && column.affinity == "TEXT") {
            try {
                EngineStorageJson.parseToJsonElement(value.content)
            } catch (_: SerializationException) {
                throw RestoreInvalidException("json:$table.${column.name}")
            } catch (_: IllegalArgumentException) {
                throw RestoreInvalidException("json:$table.${column.name}")
            }
        }
    }

    private const val PLAN_DAY = "plan_day"
    private const val LAYER = "layer"
    private const val JSON_SUFFIX = "_json"
}
