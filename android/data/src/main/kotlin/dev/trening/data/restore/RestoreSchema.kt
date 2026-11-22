package dev.trening.data.restore

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.io.InputStream

/** Kolona tabele iz Room izvoza: ime, afinitet (`INTEGER`, `TEXT`, `REAL`, `BLOB`) i da li sme `NULL`. */
data class SchemaColumn(
    val name: String,
    val affinity: String,
    val notNull: Boolean,
)

/** Tabela iz Room izvoza: [createSql] je već sa imenom tabele, [indexSql] su `CREATE INDEX` naredbe. */
data class SchemaTable(
    val name: String,
    val createSql: String,
    val columns: List<SchemaColumn>,
    val indexSql: List<String>,
) {
    val columnNames: Set<String> = columns.mapTo(linkedSetOf()) { it.name }
}

/**
 * Šema baze verzije [version] iz Room izvoza (`assets/schemas/<N>.json`, D167): jedini izvor za privremenu bazu
 * restore-a u šemi backupa (TECH 7.6.4, DB 7.2). Sadrži samo ono što restore treba: tabele sa kolonama i
 * indeksima i `setupQueries` (`room_master_table` sa Room identity hash-om).
 */
class RestoreSchema(
    val version: Int,
    val identityHash: String,
    val tables: List<SchemaTable>,
    val setupQueries: List<String>,
) {
    private val byName: Map<String, SchemaTable> = tables.associateBy { it.name }

    fun table(name: String): SchemaTable? = byName[name]

    companion object {
        private const val TABLE_PLACEHOLDER = "\${TABLE_NAME}"
        private val json = Json { ignoreUnknownKeys = true }

        /** Asset za verziju [version]; `null` kad ga APK nema ([RestoreFailure.UnknownSchema]). */
        fun assetPath(version: Int): String = "schemas/$version.json"

        /**
         * Učitava šemu verzije [version] kroz [open] (u aplikaciji `assets.open`); `null` ako fajla nema ili
         * nije ispravan Room izvoz te verzije.
         */
        fun load(
            version: Int,
            open: (String) -> InputStream?,
        ): RestoreSchema? {
            val text =
                try {
                    open(assetPath(version))?.use { it.readBytes().toString(Charsets.UTF_8) }
                } catch (_: IOException) {
                    null
                } ?: return null
            val schema = parse(text) ?: return null
            return schema.takeIf { it.version == version }
        }

        /** Parsira Room izvoz; `null` ako nije u očekivanom obliku. */
        fun parse(text: String): RestoreSchema? =
            try {
                val database =
                    json
                        .parseToJsonElement(text)
                        .jsonObject
                        .getValue("database")
                        .jsonObject
                RestoreSchema(
                    version = database.getValue("version").jsonPrimitive.int,
                    identityHash = database.getValue("identityHash").jsonPrimitive.content,
                    tables = database.getValue("entities").jsonArray.map { table(it.jsonObject) },
                    setupQueries = database.getValue("setupQueries").jsonArray.map { it.jsonPrimitive.content },
                )
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: NoSuchElementException) {
                null
            } catch (_: IllegalStateException) {
                null
            }

        private fun table(entity: JsonObject): SchemaTable {
            val name = entity.getValue("tableName").jsonPrimitive.content

            fun sql(raw: String) = raw.replace(TABLE_PLACEHOLDER, name)
            val indices = (entity["indices"] as? JsonArray).orEmpty()
            return SchemaTable(
                name = name,
                createSql = sql(entity.getValue("createSql").jsonPrimitive.content),
                columns =
                    entity.getValue("fields").jsonArray.map { field ->
                        val f = field.jsonObject
                        SchemaColumn(
                            name = f.getValue("columnName").jsonPrimitive.content,
                            affinity = f.getValue("affinity").jsonPrimitive.content,
                            notNull = f["notNull"]?.jsonPrimitive?.boolean ?: false,
                        )
                    },
                indexSql =
                    indices.map {
                        sql(
                            it.jsonObject
                                .getValue("createSql")
                                .jsonPrimitive.content,
                        )
                    },
            )
        }
    }
}
