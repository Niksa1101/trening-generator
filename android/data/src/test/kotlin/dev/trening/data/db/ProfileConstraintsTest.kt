package dev.trening.data.db

import android.database.sqlite.SQLiteConstraintException
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.trening.data.db.constraint.DbConstraints
import dev.trening.data.db.constraint.ProfileConstraints
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Provere DB 3.1 i 3.10 (T030): kolone, lista triggera po `check:` iz DB-a, odbijanje nevažećih vrednosti i
 * nepromenljivost audita. JSON provere Robolectric ne izvršava (D117), pa se za njih proverava SQL.
 */
@RunWith(RobolectricTestRunner::class)
class ProfileConstraintsTest {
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

    @Test
    fun `svaka kolona iz DB 3_1 i 3_10 postoji`() {
        for ((table, expected) in COLUMNS) {
            val actual =
                buildSet { sql.query("PRAGMA table_info($table)").use { while (it.moveToNext()) add(it.getString(1)) } }
            assertEquals(table, expected.toSet(), actual)
        }
    }

    @Test
    fun `lista provera odgovara DB-u`() {
        val actual = ProfileConstraints.all.map { it.name }
        assertEquals("duplirana provera", actual.size, actual.toSet().size)
        assertEquals(EXPECTED_CHECKS.toSet(), actual.toSet())
        // Svaka provera pripada tabeli iz ove oblasti.
        assertTrue(ProfileConstraints.all.all { it.table in COLUMNS.keys })
    }

    @Test
    fun `svi triggeri iz liste su instalirani (JSON provere samo kroz SQL)`() {
        val installed = DbConstraints.installedTriggerNames(sql)
        for (constraint in ProfileConstraints.all) {
            if (constraint.usesJsonFunctions) {
                assertTrue(constraint.name, constraint.triggerNames().none { it in installed })
                assertTrue(
                    constraint.name,
                    constraint.createSql().all { "json_valid(NEW.${it.jsonColumn()}) = 0" in it },
                )
                assertTrue(constraint.createSql().all { "RAISE(ABORT, '${constraint.name}')" in it })
            } else {
                assertTrue(constraint.name, installed.containsAll(constraint.triggerNames()))
            }
        }
    }

    @Test
    fun `sve JSON kolone iz DB-a imaju json_valid proveru`() {
        val jsonChecks =
            ProfileConstraints.all
                .filter { it.usesJsonFunctions }
                .map { it.name }
                .toSet()
        assertEquals(
            setOf(
                "chk_training_profile_schedule_json",
                "chk_training_profile_rule_overrides_json",
                "chk_wizard_draft_payload_json",
                "chk_rule_config_overrides_json",
                "chk_rule_config_effective_json",
                "chk_state_transition_result_json",
                "chk_audit_log_details_json",
            ),
            jsonChecks,
        )
    }

    @Test
    fun `ispravni redovi prolaze`() {
        for ((table, row) in VALID) insert(table, row)
        for ((table, _) in VALID) assertTrue(table, count(table) >= 1)
        // Granične vrednosti.
        insert(
            "equipment_item",
            VALID.getValue("equipment_item") + mapOf("kind" to "dumbbell", "load_g" to 250, "quantity" to 10),
        )
        insert(
            "equipment_item",
            VALID.getValue("equipment_item") + mapOf("kind" to "dumbbell", "load_g" to 100_000, "height_cm" to 200),
        )
        insert("body_metric", VALID.getValue("body_metric") + mapOf("local_date" to "2026-02-28", "mass_g" to 30_000))
        insert("body_metric", VALID.getValue("body_metric") + mapOf("local_date" to "2028-02-29", "mass_g" to 250_000))
    }

    @Test
    fun `nevazeci redovi se odbijaju odgovarajucom proverom`() {
        val failures = mutableListOf<String>()
        for (case in CASES) {
            val row = VALID.getValue(case.table) + case.values
            val error =
                try {
                    insert(case.table, row)
                    failures += "${case.label}: nije odbijeno"
                    null
                } catch (e: SQLiteConstraintException) {
                    e
                }
            val message = error?.message.orEmpty()
            if (error != null && case.names.none { it in message }) failures += "${case.label}: poruka '$message'"
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun `UPDATE OF kolone takodje proverava`() {
        insert("training_profile", VALID.getValue("training_profile"))
        insert("equipment_item", VALID.getValue("equipment_item"))
        insert("tolerated_reference", VALID.getValue("tolerated_reference"))
        for ((statement, name) in listOf(
            "UPDATE training_profile SET default_horizon_weeks = 13" to "chk_training_profile_horizon",
            "UPDATE training_profile SET thyroid_status = 'x'" to "chk_training_profile_thyroid_status",
            "UPDATE training_profile SET priority_max_pct = 90" to "chk_training_profile_priority_sum",
            "UPDATE equipment_item SET load_g = 1000" to "chk_equipment_item_dumbbell_load",
            "UPDATE equipment_item SET kind = 'dumbbell'" to "chk_equipment_item_dumbbell_load",
            "UPDATE tolerated_reference SET current_marker = NULL" to "chk_tolerated_reference_superseded",
            "UPDATE tolerated_reference SET reps_per_set = NULL" to "chk_tolerated_reference_dose",
        )) {
            val error = assertThrows(statement, SQLiteConstraintException::class.java) { sql.execSQL(statement) }
            assertTrue("$statement: ${error.message}", error.message.orEmpty().contains(name))
        }
        // Zamena važećeg reda u jednom UPDATE-u (marker i `superseded_at` zajedno) prolazi.
        sql.execSQL("UPDATE tolerated_reference SET current_marker = NULL, superseded_at = 5")
    }

    @Test
    fun `singleton tabele odbijaju id razlicit od 1`() {
        for (table in listOf("app_meta", "training_profile", "wizard_draft")) {
            val row =
                when (table) {
                    "app_meta" ->
                        mapOf("id" to 2, "installation_id" to "x", "created_at" to 1, "created_schema_version" to 1)
                    else -> VALID.getValue(table) + mapOf("id" to 2)
                }
            val error = assertThrows(table, SQLiteConstraintException::class.java) { insert(table, row) }
            assertTrue(error.message.orEmpty().contains("chk_${table}_singleton"))
        }
    }

    @Test
    fun `rule_config, prelazi i audit se ne menjaju ni brisu`() {
        insert("rule_config", VALID.getValue("rule_config"))
        insert("state_transition", VALID.getValue("state_transition"))
        insert("audit_log", VALID.getValue("audit_log"))
        for ((statement, name) in listOf(
            "UPDATE rule_config SET engine_version = 'x'" to "imm_rule_config",
            "DELETE FROM rule_config" to "imm_rule_config",
            "UPDATE state_transition SET status = 'rejected_stale'" to "imm_state_transition",
            "UPDATE state_transition SET result_json = '{}'" to "imm_state_transition",
            "DELETE FROM state_transition" to "imm_state_transition",
            "UPDATE audit_log SET details_json = '{}'" to "imm_audit_log",
            "UPDATE audit_log SET entity_id = 99" to "imm_audit_log",
            "DELETE FROM audit_log" to "imm_audit_log",
        )) {
            val error = assertThrows(statement, SQLiteConstraintException::class.java) { sql.execSQL(statement) }
            assertTrue("$statement: ${error.message}", error.message.orEmpty().contains(name))
        }
        for (table in listOf("rule_config", "state_transition", "audit_log")) assertEquals(1L, count(table))
    }

    private fun insert(
        table: String,
        values: Map<String, Any?>,
    ) {
        val columns = values.keys.joinToString()
        val marks = values.keys.joinToString { "?" }
        sql.execSQL("INSERT INTO $table ($columns) VALUES ($marks)", values.values.toTypedArray())
    }

    private fun count(table: String): Long =
        sql.query("SELECT COUNT(*) FROM $table").use {
            it.moveToFirst()
            it.getLong(0)
        }

    private fun String.jsonColumn(): String =
        Regex("json_valid\\(NEW\\.(\\w+)\\)")
            .find(this)
            ?.groupValues
            ?.get(1)
            .orEmpty()

    private class Case(
        val table: String,
        val values: Map<String, Any?>,
        vararg val names: String,
    ) {
        val label: String get() = "$table $values -> ${names.toList()}"
    }

    private companion object {
        val COLUMNS: Map<String, List<String>> =
            mapOf(
                "app_meta" to
                    listOf(
                        "id",
                        "installation_id",
                        "created_at",
                        "created_schema_version",
                        "restored_at",
                        "restored_from_schema_version",
                        "restored_backup_created_at",
                    ),
                "training_profile" to
                    listOf(
                        "id",
                        "schedule_json",
                        "session_minutes_target",
                        "default_horizon_weeks",
                        "goal_answer_max",
                        "goal_answer_izdrzljivost",
                        "goal_answer_izgled",
                        "priority_max_pct",
                        "priority_izdrzljivost_pct",
                        "priority_izgled_pct",
                        "priority_tiebreak_goal",
                        "hashimoto",
                        "thyroid_status",
                        "medical_training_restriction",
                        "rehab_enabled",
                        "rehab_text",
                        "prehab_enabled",
                        "prehab_text",
                        "rule_overrides_json",
                        "timezone",
                        "created_at",
                        "updated_at",
                        "version",
                    ),
                "equipment_item" to
                    listOf(
                        "id",
                        "kind",
                        "label",
                        "load_g",
                        "quantity",
                        "height_cm",
                        "resistance_rank",
                        "available",
                        "added_at",
                        "retired_at",
                    ),
                "user_restriction" to
                    listOf(
                        "id",
                        "kind",
                        "target_code",
                        "limit_value",
                        "region",
                        "injury_state_id",
                        "active_from",
                        "active_to",
                        "note",
                        "created_at",
                    ),
                "tolerated_reference" to
                    listOf(
                        "id",
                        "exercise_code",
                        "variant_code",
                        "reps_per_set",
                        "total_per_session",
                        "source",
                        "source_session_id",
                        "injury_state_id",
                        "observed_on",
                        "context_note",
                        "current_marker",
                        "superseded_at",
                        "created_at",
                    ),
                "wizard_draft" to
                    listOf(
                        "id",
                        "step",
                        "payload_json",
                        "macrocycle_id",
                        "completion_key",
                        "started_at",
                        "updated_at",
                        "version",
                    ),
                "body_metric" to listOf("id", "local_date", "mass_g", "source", "created_at"),
                "rule_config" to
                    listOf(
                        "id",
                        "config_hash",
                        "engine_version",
                        "rule_config_version",
                        "overrides_json",
                        "effective_json",
                        "created_at",
                    ),
                "state_transition" to
                    listOf(
                        "id",
                        "idempotency_key",
                        "command",
                        "status",
                        "entity_type",
                        "entity_id",
                        "from_state",
                        "to_state",
                        "reason_code",
                        "source",
                        "result_json",
                        "occurred_at",
                    ),
                "audit_log" to
                    listOf(
                        "id",
                        "state_transition_id",
                        "entity_type",
                        "entity_id",
                        "event",
                        "from_state",
                        "to_state",
                        "reason_code",
                        "source",
                        "details_json",
                        "engine_version",
                        "occurred_at",
                        "local_date",
                    ),
            )

        /** Svaka `check:` iz DB 3.1 i 3.10 (plus `imm_*`), jedno ime po proveri. */
        val EXPECTED_CHECKS: List<String> =
            listOf(
                "chk_app_meta_singleton",
                // training_profile
                "chk_training_profile_singleton",
                "chk_training_profile_session_minutes",
                "chk_training_profile_horizon",
                "chk_training_profile_goal_answer_max",
                "chk_training_profile_goal_answer_izdrzljivost",
                "chk_training_profile_goal_answer_izgled",
                "chk_training_profile_priority_max_pct",
                "chk_training_profile_priority_izdrzljivost_pct",
                "chk_training_profile_priority_izgled_pct",
                "chk_training_profile_priority_sum",
                "chk_training_profile_priority_tiebreak_goal",
                "chk_training_profile_hashimoto",
                "chk_training_profile_medical_training_restriction",
                "chk_training_profile_rehab_enabled",
                "chk_training_profile_prehab_enabled",
                "chk_training_profile_thyroid_status",
                "chk_training_profile_rehab_text_length",
                "chk_training_profile_prehab_text_length",
                "chk_training_profile_schedule_json",
                "chk_training_profile_rule_overrides_json",
                // equipment_item
                "chk_equipment_item_kind",
                "chk_equipment_item_load_g",
                "chk_equipment_item_dumbbell_load",
                "chk_equipment_item_quantity",
                "chk_equipment_item_height_cm",
                "chk_equipment_item_resistance_rank",
                "chk_equipment_item_available",
                // user_restriction
                "chk_user_restriction_kind",
                "chk_user_restriction_region",
                "chk_user_restriction_limit_value",
                "chk_user_restriction_limit_min",
                "chk_user_restriction_hang_target",
                "chk_user_restriction_active_from",
                "chk_user_restriction_active_to",
                "chk_user_restriction_note_length",
                // tolerated_reference
                "chk_tolerated_reference_reps_per_set",
                "chk_tolerated_reference_total_per_session",
                "chk_tolerated_reference_dose",
                "chk_tolerated_reference_source",
                "chk_tolerated_reference_observed_on",
                "chk_tolerated_reference_context_note_length",
                "chk_tolerated_reference_codes",
                "chk_tolerated_reference_marker",
                "chk_tolerated_reference_superseded",
                // wizard_draft
                "chk_wizard_draft_singleton",
                "chk_wizard_draft_step",
                "chk_wizard_draft_payload_json",
                "chk_wizard_draft_completion_key_length",
                // body_metric
                "chk_body_metric_local_date",
                "chk_body_metric_mass_g",
                "chk_body_metric_source",
                // rule_config
                "chk_rule_config_overrides_json",
                "chk_rule_config_effective_json",
                "imm_rule_config",
                // state_transition
                "chk_state_transition_idempotency_key_length",
                "chk_state_transition_command_length",
                "chk_state_transition_status",
                "chk_state_transition_entity_type",
                "chk_state_transition_source",
                "chk_state_transition_reason_code",
                "chk_state_transition_result_json",
                "imm_state_transition",
                // audit_log
                "chk_audit_log_entity_type",
                "chk_audit_log_event",
                "chk_audit_log_reason_code",
                "chk_audit_log_source",
                "chk_audit_log_details_json",
                "chk_audit_log_details_json_length",
                "chk_audit_log_local_date",
                "imm_audit_log",
            )

        val VALID: Map<String, Map<String, Any?>> =
            mapOf(
                "training_profile" to mapOf("id" to 1, "created_at" to 1, "updated_at" to 1),
                "equipment_item" to mapOf("kind" to "pullup_bar", "added_at" to 1),
                "user_restriction" to mapOf("kind" to "forbid_hang", "active_from" to "2026-11-17", "created_at" to 1),
                "tolerated_reference" to
                    mapOf(
                        "exercise_code" to "sklek",
                        "source" to "user",
                        "observed_on" to "2026-11-17",
                        "reps_per_set" to 10,
                        "created_at" to 1,
                    ),
                "wizard_draft" to mapOf("id" to 1, "completion_key" to "k", "started_at" to 1, "updated_at" to 1),
                "body_metric" to mapOf("local_date" to "2026-11-17", "mass_g" to 80_000, "created_at" to 1),
                "rule_config" to
                    mapOf(
                        "config_hash" to "h",
                        "engine_version" to "2.0.0",
                        "rule_config_version" to "rules-2026.11-v1",
                        "effective_json" to "{}",
                        "created_at" to 1,
                    ),
                "state_transition" to
                    mapOf(
                        "idempotency_key" to "k",
                        "command" to "ConfirmPlanVersion",
                        "status" to "applied",
                        "entity_type" to "cycle",
                        "entity_id" to 1,
                        "source" to "user",
                        "occurred_at" to 1,
                    ),
                "audit_log" to
                    mapOf(
                        "entity_type" to "cycle",
                        "entity_id" to 1,
                        "event" to "cycle_status_changed",
                        "source" to "user",
                        "occurred_at" to 1,
                        "local_date" to "2026-11-17",
                    ),
            )

        private val over200 = "a".repeat(201)
        private val over100 = "a".repeat(101)
        private val over500 = "a".repeat(501)
        private val over2000 = "a".repeat(2001)

        private fun profileCase(
            vararg values: Pair<String, Any?>,
            names: List<String>,
        ) = Case("training_profile", mapOf(*values), *names.toTypedArray())

        val CASES: List<Case> =
            listOf(
                // training_profile
                profileCase("session_minutes_target" to 14, names = listOf("chk_training_profile_session_minutes")),
                profileCase("session_minutes_target" to 241, names = listOf("chk_training_profile_session_minutes")),
                profileCase("default_horizon_weeks" to 13, names = listOf("chk_training_profile_horizon")),
                profileCase("default_horizon_weeks" to 0, names = listOf("chk_training_profile_horizon")),
                profileCase("goal_answer_max" to 5, names = listOf("chk_training_profile_goal_answer_max")),
                profileCase("goal_answer_max" to -1, names = listOf("chk_training_profile_goal_answer_max")),
                profileCase(
                    "goal_answer_izdrzljivost" to 5,
                    names = listOf("chk_training_profile_goal_answer_izdrzljivost"),
                ),
                profileCase("goal_answer_izgled" to 5, names = listOf("chk_training_profile_goal_answer_izgled")),
                profileCase(
                    "priority_max_pct" to -1,
                    "priority_izdrzljivost_pct" to 50,
                    "priority_izgled_pct" to 51,
                    names = listOf("chk_training_profile_priority_max_pct"),
                ),
                profileCase(
                    "priority_max_pct" to 101,
                    "priority_izdrzljivost_pct" to 0,
                    "priority_izgled_pct" to -1,
                    names = listOf("chk_training_profile_priority_max_pct", "chk_training_profile_priority_izgled_pct"),
                ),
                profileCase(
                    "priority_max_pct" to 50,
                    "priority_izdrzljivost_pct" to -1,
                    "priority_izgled_pct" to 51,
                    names = listOf("chk_training_profile_priority_izdrzljivost_pct"),
                ),
                profileCase(
                    "priority_max_pct" to 50,
                    "priority_izdrzljivost_pct" to 51,
                    "priority_izgled_pct" to -1,
                    names = listOf("chk_training_profile_priority_izgled_pct"),
                ),
                profileCase(
                    "priority_max_pct" to 50,
                    "priority_izdrzljivost_pct" to 50,
                    "priority_izgled_pct" to 50,
                    names = listOf("chk_training_profile_priority_sum"),
                ),
                profileCase(
                    "priority_max_pct" to 0,
                    "priority_izdrzljivost_pct" to 0,
                    "priority_izgled_pct" to 0,
                    names = listOf("chk_training_profile_priority_sum"),
                ),
                profileCase(
                    "priority_tiebreak_goal" to "snaga",
                    names = listOf("chk_training_profile_priority_tiebreak_goal"),
                ),
                profileCase("hashimoto" to 2, names = listOf("chk_training_profile_hashimoto")),
                profileCase(
                    "medical_training_restriction" to 2,
                    names = listOf("chk_training_profile_medical_training_restriction"),
                ),
                profileCase("rehab_enabled" to 2, names = listOf("chk_training_profile_rehab_enabled")),
                profileCase("prehab_enabled" to -1, names = listOf("chk_training_profile_prehab_enabled")),
                profileCase("thyroid_status" to "bad", names = listOf("chk_training_profile_thyroid_status")),
                profileCase("rehab_text" to "", names = listOf("chk_training_profile_rehab_text_length")),
                profileCase("rehab_text" to over200, names = listOf("chk_training_profile_rehab_text_length")),
                profileCase("prehab_text" to "", names = listOf("chk_training_profile_prehab_text_length")),
                profileCase("prehab_text" to over200, names = listOf("chk_training_profile_prehab_text_length")),
                // equipment_item
                Case("equipment_item", mapOf("kind" to "bad"), "chk_equipment_item_kind"),
                Case("equipment_item", mapOf("kind" to "dumbbell", "load_g" to 249), "chk_equipment_item_load_g"),
                Case("equipment_item", mapOf("kind" to "dumbbell", "load_g" to 100_001), "chk_equipment_item_load_g"),
                Case("equipment_item", mapOf("kind" to "dumbbell"), "chk_equipment_item_dumbbell_load"),
                Case("equipment_item", mapOf("kind" to "band", "load_g" to 5_000), "chk_equipment_item_dumbbell_load"),
                Case("equipment_item", mapOf("quantity" to 0), "chk_equipment_item_quantity"),
                Case("equipment_item", mapOf("quantity" to 11), "chk_equipment_item_quantity"),
                Case("equipment_item", mapOf("kind" to "support", "height_cm" to 4), "chk_equipment_item_height_cm"),
                Case("equipment_item", mapOf("kind" to "low_bar", "height_cm" to 201), "chk_equipment_item_height_cm"),
                Case(
                    "equipment_item",
                    mapOf("kind" to "band", "resistance_rank" to 0),
                    "chk_equipment_item_resistance_rank",
                ),
                Case(
                    "equipment_item",
                    mapOf("kind" to "band", "resistance_rank" to 11),
                    "chk_equipment_item_resistance_rank",
                ),
                Case("equipment_item", mapOf("available" to 2), "chk_equipment_item_available"),
                // user_restriction
                Case("user_restriction", mapOf("kind" to "bad"), "chk_user_restriction_kind"),
                Case("user_restriction", mapOf("region" to "neck"), "chk_user_restriction_region"),
                Case(
                    "user_restriction",
                    mapOf("kind" to "limit_reps_per_set", "target_code" to "sklek"),
                    "chk_user_restriction_limit_value",
                ),
                Case(
                    "user_restriction",
                    mapOf("kind" to "forbid_family", "target_code" to "zgib", "limit_value" to 5),
                    "chk_user_restriction_limit_value",
                ),
                Case(
                    "user_restriction",
                    mapOf("kind" to "limit_total_per_session", "target_code" to "sklek", "limit_value" to -1),
                    "chk_user_restriction_limit_min",
                ),
                Case(
                    "user_restriction",
                    mapOf("kind" to "forbid_hang", "target_code" to "zgib"),
                    "chk_user_restriction_hang_target",
                ),
                Case("user_restriction", mapOf("active_from" to "2026-02-31"), "chk_user_restriction_active_from"),
                Case("user_restriction", mapOf("active_from" to "2026-1-1"), "chk_user_restriction_active_from"),
                Case("user_restriction", mapOf("active_to" to "17.11.2026"), "chk_user_restriction_active_to"),
                Case("user_restriction", mapOf("note" to over500), "chk_user_restriction_note_length"),
                // tolerated_reference
                Case("tolerated_reference", mapOf("reps_per_set" to 0), "chk_tolerated_reference_reps_per_set"),
                Case("tolerated_reference", mapOf("reps_per_set" to 201), "chk_tolerated_reference_reps_per_set"),
                Case(
                    "tolerated_reference",
                    mapOf("total_per_session" to 0),
                    "chk_tolerated_reference_total_per_session",
                ),
                Case(
                    "tolerated_reference",
                    mapOf("total_per_session" to 2001),
                    "chk_tolerated_reference_total_per_session",
                ),
                Case("tolerated_reference", mapOf("reps_per_set" to null), "chk_tolerated_reference_dose"),
                Case("tolerated_reference", mapOf("source" to "bad"), "chk_tolerated_reference_source"),
                Case(
                    "tolerated_reference",
                    mapOf("observed_on" to "2026-13-01"),
                    "chk_tolerated_reference_observed_on",
                ),
                Case(
                    "tolerated_reference",
                    mapOf("context_note" to over2000),
                    "chk_tolerated_reference_context_note_length",
                ),
                Case("tolerated_reference", mapOf("exercise_code" to ""), "chk_tolerated_reference_codes"),
                Case("tolerated_reference", mapOf("variant_code" to ""), "chk_tolerated_reference_codes"),
                Case("tolerated_reference", mapOf("current_marker" to 2), "chk_tolerated_reference_marker"),
                Case("tolerated_reference", mapOf("current_marker" to null), "chk_tolerated_reference_superseded"),
                Case(
                    "tolerated_reference",
                    mapOf("current_marker" to 1, "superseded_at" to 5),
                    "chk_tolerated_reference_superseded",
                ),
                // wizard_draft
                Case("wizard_draft", mapOf("step" to "confirm"), "chk_wizard_draft_step"),
                Case("wizard_draft", mapOf("step" to "bad"), "chk_wizard_draft_step"),
                Case("wizard_draft", mapOf("completion_key" to ""), "chk_wizard_draft_completion_key_length"),
                Case("wizard_draft", mapOf("completion_key" to over100), "chk_wizard_draft_completion_key_length"),
                // body_metric
                Case("body_metric", mapOf("local_date" to "2026-02-30"), "chk_body_metric_local_date"),
                Case("body_metric", mapOf("mass_g" to 29_999), "chk_body_metric_mass_g"),
                Case("body_metric", mapOf("mass_g" to 250_001), "chk_body_metric_mass_g"),
                Case("body_metric", mapOf("source" to "scale"), "chk_body_metric_source"),
                // state_transition
                Case("state_transition", mapOf("idempotency_key" to ""), "chk_state_transition_idempotency_key_length"),
                Case(
                    "state_transition",
                    mapOf("idempotency_key" to over200),
                    "chk_state_transition_idempotency_key_length",
                ),
                Case("state_transition", mapOf("command" to ""), "chk_state_transition_command_length"),
                Case("state_transition", mapOf("command" to over100), "chk_state_transition_command_length"),
                Case("state_transition", mapOf("status" to "done"), "chk_state_transition_status"),
                Case("state_transition", mapOf("entity_type" to "plan"), "chk_state_transition_entity_type"),
                Case("state_transition", mapOf("source" to "bot"), "chk_state_transition_source"),
                Case("state_transition", mapOf("reason_code" to "Bad"), "chk_state_transition_reason_code"),
                Case("state_transition", mapOf("reason_code" to "1bad"), "chk_state_transition_reason_code"),
                Case("state_transition", mapOf("reason_code" to "bad-code"), "chk_state_transition_reason_code"),
                // audit_log
                Case("audit_log", mapOf("entity_type" to "plan"), "chk_audit_log_entity_type"),
                Case("audit_log", mapOf("event" to "Cycle Changed"), "chk_audit_log_event"),
                Case("audit_log", mapOf("event" to "_cycle_changed"), "chk_audit_log_event"),
                Case("audit_log", mapOf("reason_code" to "bad code"), "chk_audit_log_reason_code"),
                Case("audit_log", mapOf("source" to "bot"), "chk_audit_log_source"),
                Case("audit_log", mapOf("details_json" to "x"), "chk_audit_log_details_json_length"),
                Case("audit_log", mapOf("details_json" to over2000), "chk_audit_log_details_json_length"),
                Case("audit_log", mapOf("local_date" to "2026-11-31"), "chk_audit_log_local_date"),
            )
    }
}
