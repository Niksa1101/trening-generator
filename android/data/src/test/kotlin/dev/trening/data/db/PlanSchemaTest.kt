package dev.trening.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import dev.trening.data.db.constraint.DbConstraints
import dev.trening.data.db.constraint.PlanConstraints
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Kolone, tipovi, `NOT NULL`, podrazumevane vrednosti, indeksi i `check:` provere DB 3.5-3.6. */
@RunWith(RobolectricTestRunner::class)
class PlanSchemaTest {
    private lateinit var db: TreningDatabase
    private lateinit var sql: SupportSQLiteDatabase

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        sql = db.openHelper.writableDatabase
    }

    @After
    fun tearDown() {
        db.close()
    }

    /** Kolona kao u DB: ime, SQLite tip, `NOT NULL` i podrazumevana vrednost (tekst kako je SQLite prijavljuje). */
    private data class Col(
        val name: String,
        val type: String,
        val notNull: Boolean,
        val default: String? = null,
    )

    private fun text(
        name: String,
        notNull: Boolean = true,
        default: String? = null,
    ) = Col(name, "TEXT", notNull, default)

    private fun int(
        name: String,
        notNull: Boolean = true,
        default: String? = null,
    ) = Col(name, "INTEGER", notNull, default)

    private fun nullableText(name: String) = text(name, notNull = false)

    private fun nullableInt(name: String) = int(name, notNull = false)

    private val id = int("id")

    private fun actualColumns(table: String): List<Col> =
        sql.query("PRAGMA table_info($table)").use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(Col(c.getString(1), c.getString(2), c.getInt(3) == 1, c.getString(4)))
                }
            }
        }

    private val expected: Map<String, List<Col>> =
        mapOf(
            "plan_version" to
                listOf(
                    id,
                    int("cycle_id"),
                    int("revision_no"),
                    text("kind"),
                    text("status", default = "'proposed'"),
                    text("scope", default = "'cycle'"),
                    nullableInt("parent_version_id"),
                    text("effective_from"),
                    nullableText("effective_to"),
                    text("reason_code"),
                    text("source"),
                    nullableText("explanation"),
                    text("diff_summary_json", default = "'{}'"),
                    text("engine_version"),
                    text("template_version"),
                    int("rule_config_id"),
                    text("inputs_json"),
                    text("inputs_hash"),
                    text("output_hash"),
                    int("based_on_version"),
                    int("open_marker", notNull = false, default = "1"),
                    int("proposed_at"),
                    nullableInt("decided_at"),
                    nullableText("decided_by"),
                    nullableInt("pruned_at"),
                    int("version", default = "1"),
                ),
            "plan_version_training_max" to
                listOf(int("plan_version_id"), text("base_code"), int("training_max_revision_id")),
            "plan_week" to
                listOf(
                    id,
                    int("plan_version_id"),
                    int("cycle_id"),
                    int("week_index"),
                    text("week_kind"),
                    nullableInt("template_week"),
                    text("start_date"),
                    text("end_date"),
                    nullableInt("recovery_phase_id"),
                    text("omitted_json", default = "'[]'"),
                ),
            "plan_day" to
                listOf(
                    id,
                    int("cycle_id"),
                    int("plan_version_id"),
                    int("plan_week_id"),
                    text("layer", default = "'plan'"),
                    nullableInt("session_id"),
                    nullableInt("source_plan_day_id"),
                    text("date"),
                    int("week_index"),
                    text("day_type"),
                    text("day_role"),
                    text("title"),
                    nullableInt("template_week"),
                    nullableInt("template_day"),
                    nullableText("elbow_phase"),
                    nullableText("dips_phase"),
                    nullableText("notes"),
                    text("provenance_json", default = "'[]'"),
                    nullableInt("current_marker"),
                    nullableInt("superseded_at"),
                    nullableInt("superseded_by_version_id"),
                ),
            "plan_block" to
                listOf(
                    id,
                    int("plan_day_id"),
                    int("position"),
                    text("kind"),
                    nullableText("label"),
                    nullableInt("sets"),
                    text("rest_kind"),
                    nullableInt("rest_sec"),
                    nullableInt("rest_per_rep_sec"),
                    nullableInt("emom_interval_sec"),
                    nullableText("text"),
                    text("meta_json", default = "'{}'"),
                    text("provenance_json", default = "'[]'"),
                    nullableInt("source_block_id"),
                ),
            "plan_item" to
                listOf(
                    id,
                    int("plan_block_id"),
                    int("position"),
                    text("exercise_code"),
                    text("variant_code", default = "'std'"),
                    text("role", default = "'main'"),
                    nullableText("base_code"),
                    nullableInt("base_value"),
                    nullableInt("training_max_revision_id"),
                    nullableInt("pct_bp"),
                    nullableInt("planned_pct_bp"),
                    nullableInt("reps"),
                    nullableText("reps_scheme_json"),
                    nullableInt("duration_sec"),
                    int("per_leg", default = "0"),
                    int("unilateral", default = "0"),
                    nullableText("band_label"),
                    nullableInt("load_g"),
                    nullableInt("support_height_cm"),
                    nullableText("tempo"),
                    nullableInt("target_rir"),
                    nullableInt("rep_range_min"),
                    nullableInt("rep_range_max"),
                    nullableText("substituted_from"),
                    int("rehab_substitution", default = "0"),
                    nullableText("note"),
                    text("provenance_json", default = "'[]'"),
                    nullableInt("source_item_id"),
                    nullableInt("cancelled_from_set"),
                    nullableText("cancel_reason_code"),
                ),
            "session" to
                listOf(
                    id,
                    int("cycle_id"),
                    text("local_date"),
                    int("plan_day_id"),
                    text("status", default = "'planned'"),
                    nullableInt("readiness_log_id"),
                    nullableText("readiness_status"),
                    text("readiness_reasons_json", default = "'[]'"),
                    nullableText("engine_version"),
                    nullableInt("rule_config_id"),
                    nullableInt("started_at"),
                    nullableInt("ended_at"),
                    nullableInt("duration_min"),
                    nullableInt("session_rpe"),
                    nullableText("end_reason"),
                    nullableText("skip_reason"),
                    nullableText("note"),
                    int("created_at"),
                    int("updated_at"),
                    int("version", default = "1"),
                ),
            "set_log" to
                listOf(
                    id,
                    int("plan_item_id"),
                    int("session_id"),
                    int("set_index"),
                    nullableInt("target_reps"),
                    nullableInt("target_duration_sec"),
                    nullableInt("actual_reps"),
                    nullableInt("actual_duration_sec"),
                    int("done", default = "1"),
                    nullableText("skip_reason"),
                    nullableInt("rir"),
                    int("is_rir_reference", default = "0"),
                    nullableInt("technique_ok"),
                    nullableInt("load_g"),
                    nullableInt("support_height_cm"),
                    nullableText("band_label"),
                    int("logged_at"),
                    int("updated_at"),
                ),
            "plan_adjustment" to
                listOf(
                    id,
                    nullableInt("session_id"),
                    nullableInt("plan_version_id"),
                    text("scope"),
                    text("action"),
                    nullableInt("plan_day_id"),
                    nullableInt("plan_block_id"),
                    nullableInt("plan_item_id"),
                    nullableInt("set_index"),
                    text("reason_code"),
                    text("source"),
                    nullableText("before_json"),
                    nullableText("after_json"),
                    nullableText("explanation"),
                    int("created_at"),
                ),
            "readiness_log" to
                listOf(
                    id,
                    text("local_date"),
                    nullableInt("sleep_min"),
                    nullableInt("sleep_quality"),
                    text("sleep_source", default = "'manual'"),
                    nullableInt("energy"),
                    nullableInt("fatigue"),
                    nullableInt("stress"),
                    nullableInt("new_symptoms"),
                    nullableText("symptoms_note"),
                    nullableInt("morning_hr_bpm"),
                    nullableText("hr_source"),
                    nullableText("extended_json"),
                    text("status"),
                    text("status_reasons_json", default = "'[]'"),
                    int("input_completeness_pct"),
                    text("engine_version"),
                    int("rule_config_id"),
                    int("created_at"),
                    int("updated_at"),
                ),
            "rehab_log" to
                listOf(
                    id,
                    text("local_date"),
                    text("kind"),
                    int("done", default = "1"),
                    nullableInt("minutes"),
                    nullableText("dose_note"),
                    int("created_at"),
                ),
        )

    @Test
    fun `svaka kolona iz DB 3_5-3_6 postoji sa tipom, NOT NULL i podrazumevanom vrednoscu`() {
        assertEquals(11, expected.size)
        for ((table, columns) in expected) {
            assertEquals("kolone $table", columns.sortedBy(Col::name), actualColumns(table).sortedBy(Col::name))
        }
    }

    @Test
    fun `kolone imm provera su jednake stvarnim kolonama tabele`() {
        fun names(table: String) = actualColumns(table).map(Col::name).filterNot { it == "id" }.toSet()
        assertEquals(names("plan_version"), PlanConstraints.PLAN_VERSION_COLUMNS.toSet())
        assertEquals(names("plan_day"), PlanConstraints.PLAN_DAY_COLUMNS.toSet())
        assertEquals(names("plan_block"), PlanConstraints.PLAN_BLOCK_COLUMNS.toSet())
        assertEquals(names("plan_item"), PlanConstraints.PLAN_ITEM_COLUMNS.toSet())
    }

    @Test
    fun `svaki unique indeks iz DB je u semi`() {
        val unique =
            listOf(
                "plan_version" to listOf("cycle_id", "revision_no"),
                "plan_version" to listOf("cycle_id", "open_marker"),
                "plan_week" to listOf("plan_version_id", "week_index"),
                "plan_day" to listOf("cycle_id", "date", "current_marker"),
                "plan_day" to listOf("session_id"),
                "plan_block" to listOf("plan_day_id", "position"),
                "plan_item" to listOf("plan_block_id", "position"),
                "session" to listOf("local_date"),
                "set_log" to listOf("plan_item_id", "set_index"),
                "readiness_log" to listOf("local_date"),
                "rehab_log" to listOf("local_date", "kind"),
            )
        for ((table, columns) in unique) {
            assertTrue("unique $table $columns", uniqueIndexes(table).contains(columns))
        }
    }

    @Test
    fun `svaka FK kolona ima indeks (DB 1_8)`() {
        for (table in expected.keys) {
            val fkColumns =
                sql.query("PRAGMA foreign_key_list($table)").use { c ->
                    buildList { while (c.moveToNext()) add(c.getString(3)) }
                }
            val indexed = allIndexes(table).map { it.first() }.toSet()
            for (column in fkColumns) {
                // Složeni PK `plan_version_training_max` pokriva `plan_version_id`.
                val coveredByPk = table == "plan_version_training_max" && column == "plan_version_id"
                assertTrue("$table.$column nema indeks", column in indexed || coveredByPk)
            }
        }
    }

    @Test
    fun `svaka provera iz DB je instalirana kao trigger`() {
        val installed = DbConstraints.installedTriggerNames(sql)
        val planTriggers = PlanConstraints.all.flatMap { it.triggerNames() }
        // JSON provere izostaju iz Robolectric baze (D117), sve ostale su instalirane.
        val withoutJson = PlanConstraints.all.filterNot { it.usesJsonFunctions }.flatMap { it.triggerNames() }
        assertTrue(installed.containsAll(withoutJson))
        assertEquals(planTriggers.size, planTriggers.toSet().size)
        assertTrue(planTriggers.size > 150)
    }

    @Test
    fun `svaka JSON kolona ima json_valid proveru, osim sirovog inputs_json u imm listi`() {
        val jsonColumns =
            expected.flatMap { (table, columns) ->
                columns.filter { it.name.endsWith("_json") }.map { table to it.name }
            }
        assertTrue(jsonColumns.isNotEmpty())
        for ((table, column) in jsonColumns) {
            val check = PlanConstraints.all.firstOrNull { it.table == table && it.name == "chk_${table}_$column" }
            requireNotNull(check) { "Nema json_valid provere za $table.$column" }
            assertTrue(check.usesJsonFunctions)
            assertEquals(
                "CREATE TRIGGER chk_${table}_${column}_u BEFORE UPDATE OF $column ON $table " +
                    "WHEN NEW.$column IS NOT NULL AND json_valid(NEW.$column) = 0 " +
                    "BEGIN SELECT RAISE(ABORT, 'chk_${table}_$column'); END",
                check.createSql().last(),
            )
        }
    }

    private fun allIndexes(table: String): List<List<String>> =
        sql
            .query("PRAGMA index_list($table)")
            .use { c ->
                buildList {
                    while (c.moveToNext()) add(c.getString(1))
                }
            }.map { indexColumns(it) } + pkColumns(table)

    private fun uniqueIndexes(table: String): List<List<String>> =
        sql
            .query("PRAGMA index_list($table)")
            .use { c ->
                buildList {
                    while (c.moveToNext()) if (c.getInt(2) == 1) add(c.getString(1))
                }
            }.map { indexColumns(it) }

    private fun indexColumns(index: String): List<String> =
        sql.query("PRAGMA index_info($index)").use { c ->
            buildList { while (c.moveToNext()) add(c.getString(2)) }
        }

    private fun pkColumns(table: String): List<List<String>> {
        val pk =
            sql
                .query("PRAGMA table_info($table)")
                .use { c ->
                    buildList { while (c.moveToNext()) if (c.getInt(5) > 0) add(c.getString(1) to c.getInt(5)) }
                }.sortedBy { it.second }
                .map { it.first }
        return if (pk.size > 1) listOf(pk) else emptyList()
    }
}
