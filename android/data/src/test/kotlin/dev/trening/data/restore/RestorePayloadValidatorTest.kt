package dev.trening.data.restore

import dev.trening.data.backup.BackupPayload
import dev.trening.data.backup.BackupTableOrder
import dev.trening.data.restore.RestoreTestSupport.emptyPayload
import dev.trening.data.restore.RestoreTestSupport.genericRow
import dev.trening.data.restore.RestoreTestSupport.schemaV1
import dev.trening.data.restore.RestoreTestSupport.withRows
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RestoreSchemaTest {
    @Test
    fun `sema v1 iz Room izvoza ima sve tabele i identity hash`() {
        val schema = schemaV1()
        assertEquals(1, schema.version)
        assertTrue(schema.identityHash.isNotBlank())
        assertEquals(34, schema.tables.size)
        assertEquals(
            BackupTableOrder.export.toSet() + "app_meta",
            schema.tables.map { it.name }.toSet(),
        )
        assertTrue(schema.tables.none { it.createSql.contains("\${TABLE_NAME}") })
        assertTrue(schema.tables.all { it.createSql.startsWith("CREATE TABLE IF NOT EXISTS `${it.name}`") })
        assertTrue(schema.setupQueries.any { it.contains("room_master_table") && it.contains(schema.identityHash) })
        assertTrue(schema.tables.flatMap { it.indexSql }.all { it.startsWith("CREATE ") })
        assertTrue(schema.tables.flatMap { it.indexSql }.isNotEmpty())
    }

    @Test
    fun `kolone nose afinitet i NOT NULL`() {
        val meta = checkNotNull(schemaV1().table("app_meta"))
        assertEquals(
            listOf(
                SchemaColumn("id", "INTEGER", true),
                SchemaColumn("installation_id", "TEXT", true),
                SchemaColumn("created_at", "INTEGER", true),
                SchemaColumn("created_schema_version", "INTEGER", true),
                SchemaColumn("restored_at", "INTEGER", false),
                SchemaColumn("restored_from_schema_version", "INTEGER", false),
                SchemaColumn("restored_backup_created_at", "INTEGER", false),
            ),
            meta.columns,
        )
    }

    @Test
    fun `load vraca samo semu tražene verzije`() {
        val open = { _: String -> RestoreTestSupport.schemaFile.inputStream() }
        assertNotNull(RestoreSchema.load(1, open))
        assertNull(RestoreSchema.load(2, open), "fajl je verzije 1, a traži se 2")
        assertNull(RestoreSchema.load(1) { null })
        assertNull(RestoreSchema.parse("nije json"))
        assertNull(RestoreSchema.parse("{}"))
        assertEquals("schemas/3.json", RestoreSchema.assetPath(3))
    }
}

class RestorePayloadValidatorTest {
    private val schema = schemaV1()

    private fun validate(payload: BackupPayload) = RestorePayloadValidator.validate(payload, schema)

    private fun code(payload: BackupPayload): String =
        assertThrows(RestoreInvalidException::class.java) { validate(payload) }.code

    private fun table(name: String) = checkNotNull(schema.table(name))

    @Test
    fun `prazan payload prolazi i prati redosled iz DB 7_2 sa dva sloja plan_day`() {
        val steps = validate(emptyPayload(schema))
        assertEquals(BackupTableOrder.restore.map { it.tableName }, steps.map { it.table.name })
        assertEquals(BackupTableOrder.restore.size, steps.size)
        assertTrue(steps.none { it.table.name == "app_meta" })
    }

    @Test
    fun `plan_day se deli po sloju`() {
        val day = table("plan_day")
        val plan = genericRow(day, mapOf("id" to JsonPrimitive(1), "layer" to JsonPrimitive("plan")))
        val session = genericRow(day, mapOf("id" to JsonPrimitive(2), "layer" to JsonPrimitive("session")))
        val steps = validate(emptyPayload(schema).withRows("plan_day", listOf(session, plan)))
        val dayRows = steps.filter { it.table.name == "plan_day" }.map { it.rows.map { r -> r.getValue("id") } }
        assertEquals(listOf(listOf<JsonPrimitive>(JsonPrimitive(1)), listOf(JsonPrimitive(2))), dayRows)
    }

    @Test
    fun `nepoznat sloj plan_day je greska`() {
        val day = table("plan_day")
        val bad = genericRow(day, mapOf("layer" to JsonPrimitive("nesto")))
        assertEquals("plan_layer", code(emptyPayload(schema).withRows("plan_day", listOf(bad))))
    }

    @Test
    fun `nepoznata i nedostajuca tabela su greska`() {
        val base = emptyPayload(schema)
        assertEquals("unknown_table:tajna", code(base.copy(tables = base.tables + ("tajna" to emptyList()))))
        assertEquals("unknown_table:app_meta", code(base.copy(tables = base.tables + ("app_meta" to emptyList()))))
        assertEquals("missing_table:set_log", code(base.copy(tables = base.tables - "set_log")))
    }

    @Test
    fun `sema payload-a mora biti ista kao sema baze`() {
        assertEquals("schema_version", code(emptyPayload(schema).copy(schemaVersion = 2)))
    }

    @Test
    fun `kolone moraju biti tacno kolone tabele`() {
        val profile = table("equipment_item")
        val row = genericRow(profile)
        val base = emptyPayload(schema)
        assertEquals(
            "columns:equipment_item",
            code(base.withRows("equipment_item", listOf(row + ("visak" to JsonPrimitive(1))))),
        )
        assertEquals(
            "columns:equipment_item",
            code(base.withRows("equipment_item", listOf(row - row.keys.first()))),
        )
    }

    @Test
    fun `tipovi i NULL se proveravaju po afinitetu kolone`() {
        val item = table("equipment_item")
        val base = emptyPayload(schema)
        val integerColumn = item.columns.first { it.affinity == "INTEGER" && it.notNull }
        val textColumn = item.columns.first { it.affinity == "TEXT" && it.notNull }

        fun badWith(
            column: SchemaColumn,
            value: JsonPrimitive,
        ) = code(base.withRows("equipment_item", listOf(genericRow(item, mapOf(column.name to value)))))

        assertEquals("type:equipment_item.${integerColumn.name}", badWith(integerColumn, JsonPrimitive("tekst")))
        assertEquals("type:equipment_item.${integerColumn.name}", badWith(integerColumn, JsonPrimitive(1.5)))
        assertEquals("type:equipment_item.${integerColumn.name}", badWith(integerColumn, JsonPrimitive(true)))
        assertEquals("type:equipment_item.${textColumn.name}", badWith(textColumn, JsonPrimitive(7)))
        assertEquals("null:equipment_item.${integerColumn.name}", badWith(integerColumn, JsonNull))
    }

    @Test
    fun `json kolone moraju biti ispravan JSON, a poruka ne sadrzi vrednost`() {
        val profile = table("training_profile")
        val secret = "TAJNA-VREDNOST-bol-9"
        val bad = genericRow(profile, mapOf("schedule_json" to JsonPrimitive("{$secret")))
        val error =
            assertThrows(RestoreInvalidException::class.java) {
                validate(emptyPayload(schema).withRows("training_profile", listOf(bad)))
            }
        assertEquals("json:training_profile.schedule_json", error.code)
        assertFalse(error.message.orEmpty().contains(secret))

        val ok = genericRow(profile, mapOf("schedule_json" to JsonPrimitive("{ \"mon\": [\"upper\"] }")))
        validate(emptyPayload(schema).withRows("training_profile", listOf(ok)))
    }
}
