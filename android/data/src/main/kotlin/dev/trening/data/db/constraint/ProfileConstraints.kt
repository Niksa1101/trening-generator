package dev.trening.data.db.constraint

import dev.trening.data.db.converter.CommonCodecs
import dev.trening.data.db.converter.ProfileCodecs

/**
 * Provere za DB 3.1 i 3.10: profil, oprema, ograničenja, tolerisane doze, wizard, telesna masa, `rule_config`
 * i audit (`imm_*` za append-only `state_transition` i `audit_log`). Svaka `check:` linija iz DB-a je jedan
 * `Constraint`; kodovi enum-a dolaze iz kodeka, nikad ručno. Provere sa `json_valid` Robolectric ne izvršava
 * (D117), pa ih test proverava preko `createSql()`.
 */
object ProfileConstraints {
    /** Najveća dužina `audit_log.details_json` (znakova). */
    const val MAX_AUDIT_DETAILS: Int = 2000

    private const val SINGLETON = "NEW.id <> 1"

    private val goals: List<String> = CommonCodecs.goal.codes

    private val appMeta: List<Constraint> =
        listOf(Constraint("app_meta", "chk_app_meta_singleton", SINGLETON))

    private val profile: List<Constraint> =
        buildList {
            add(Constraint("training_profile", "chk_training_profile_singleton", SINGLETON))
            add(range("training_profile", "session_minutes_target", 15, 240, "chk_training_profile_session_minutes"))
            add(
                Constraint(
                    "training_profile",
                    "chk_training_profile_horizon",
                    "NEW.default_horizon_weeks IS NOT NULL AND NEW.default_horizon_weeks NOT IN (12, 26, 52)",
                    listOf("default_horizon_weeks"),
                ),
            )
            for (goal in goals) {
                add(range("training_profile", "goal_answer_$goal", 0, 4))
                add(range("training_profile", "priority_${goal}_pct", 0, 100))
            }
            add(
                Constraint(
                    "training_profile",
                    "chk_training_profile_priority_sum",
                    "NEW.priority_max_pct + NEW.priority_izdrzljivost_pct + NEW.priority_izgled_pct <> 100",
                    goals.map { "priority_${it}_pct" },
                ),
            )
            add(enumCheck("training_profile", "priority_tiebreak_goal", goals))
            for (flag in listOf("hashimoto", "medical_training_restriction", "rehab_enabled", "prehab_enabled")) {
                add(boolCheck("training_profile", flag))
            }
            add(enumCheck("training_profile", "thyroid_status", ProfileCodecs.thyroidStatus.codes))
            add(lengthCheck("training_profile", "rehab_text", 1, 200))
            add(lengthCheck("training_profile", "prehab_text", 1, 200))
            add(jsonCheck("training_profile", "schedule_json"))
            add(jsonCheck("training_profile", "rule_overrides_json"))
        }

    private val equipment: List<Constraint> =
        listOf(
            enumCheck("equipment_item", "kind", ProfileCodecs.equipmentKind.codes),
            range("equipment_item", "load_g", 250, 100_000),
            // Samo bučica ima masu (DB 3.1): `kind = 'dumbbell'` je istinito tačno kad `load_g` postoji.
            Constraint(
                "equipment_item",
                "chk_equipment_item_dumbbell_load",
                "(NEW.kind = 'dumbbell') <> (NEW.load_g IS NOT NULL)",
                listOf("kind", "load_g"),
            ),
            range("equipment_item", "quantity", 1, 10),
            range("equipment_item", "height_cm", 5, 200),
            range("equipment_item", "resistance_rank", 1, 10),
            boolCheck("equipment_item", "available"),
        )

    private val restriction: List<Constraint> =
        listOf(
            enumCheck("user_restriction", "kind", ProfileCodecs.restrictionKind.codes),
            enumCheck("user_restriction", "region", CommonCodecs.bodyRegion.codes),
            // `limit_*` vrste imaju `limit_value`, ostale nemaju (DB 3.1).
            Constraint(
                "user_restriction",
                "chk_user_restriction_limit_value",
                "(NEW.kind IN ('limit_reps_per_set', 'limit_total_per_session')) <> (NEW.limit_value IS NOT NULL)",
                listOf("kind", "limit_value"),
            ),
            Constraint(
                "user_restriction",
                "chk_user_restriction_limit_min",
                "NEW.limit_value IS NOT NULL AND NEW.limit_value < 0",
                listOf("limit_value"),
            ),
            Constraint(
                "user_restriction",
                "chk_user_restriction_hang_target",
                "NEW.kind = 'forbid_hang' AND NEW.target_code IS NOT NULL",
                listOf("kind", "target_code"),
            ),
            dateCheck("user_restriction", "active_from"),
            dateCheck("user_restriction", "active_to"),
            lengthCheck("user_restriction", "note", 0, 500),
        )

    private val tolerated: List<Constraint> =
        listOf(
            range("tolerated_reference", "reps_per_set", 1, 200),
            range("tolerated_reference", "total_per_session", 1, 2000),
            Constraint(
                "tolerated_reference",
                "chk_tolerated_reference_dose",
                "NEW.reps_per_set IS NULL AND NEW.total_per_session IS NULL",
                listOf("reps_per_set", "total_per_session"),
            ),
            enumCheck("tolerated_reference", "source", ProfileCodecs.toleratedSource.codes),
            dateCheck("tolerated_reference", "observed_on"),
            lengthCheck("tolerated_reference", "context_note", 0, 2000),
            Constraint(
                "tolerated_reference",
                "chk_tolerated_reference_codes",
                "length(NEW.exercise_code) < 1 OR length(NEW.variant_code) < 1",
                listOf("exercise_code", "variant_code"),
            ),
            Constraint(
                "tolerated_reference",
                "chk_tolerated_reference_marker",
                ConstraintSql.badMarker("current_marker"),
                listOf("current_marker"),
            ),
            // Marker 1 = važeći red; NULL = zamenjen, i tada je `superseded_at` upisan (DB 1.6, 3.1).
            Constraint(
                "tolerated_reference",
                "chk_tolerated_reference_superseded",
                "(NEW.current_marker IS NULL) = (NEW.superseded_at IS NULL)",
                listOf("current_marker", "superseded_at"),
            ),
        )

    private val wizard: List<Constraint> =
        listOf(
            Constraint("wizard_draft", "chk_wizard_draft_singleton", SINGLETON),
            enumCheck("wizard_draft", "step", ProfileCodecs.wizardStep.codes),
            jsonCheck("wizard_draft", "payload_json"),
            lengthCheck("wizard_draft", "completion_key", 1, 100),
        )

    private val bodyMetric: List<Constraint> =
        listOf(
            dateCheck("body_metric", "local_date"),
            range("body_metric", "mass_g", 30_000, 250_000),
            enumCheck("body_metric", "source", CommonCodecs.dataSource.codes),
        )

    /** `rule_config` je adresiran sadržajem: red se ne menja i ne briše (DB 3.1, 7.1). */
    private val ruleConfig: List<Constraint> =
        listOf(
            jsonCheck("rule_config", "overrides_json"),
            jsonCheck("rule_config", "effective_json"),
            appendOnly("rule_config"),
        )

    private val stateTransition: List<Constraint> =
        listOf(
            lengthCheck("state_transition", "idempotency_key", 1, 200),
            lengthCheck("state_transition", "command", 1, 100),
            enumCheck("state_transition", "status", ProfileCodecs.commandStatus.codes),
            enumCheck("state_transition", "entity_type", ProfileCodecs.auditEntity.codes),
            enumCheck("state_transition", "source", CommonCodecs.changeSource.codes),
            codeCheck("state_transition", "reason_code"),
            jsonCheck("state_transition", "result_json"),
            appendOnly("state_transition"),
        )

    private val auditLog: List<Constraint> =
        listOf(
            enumCheck("audit_log", "entity_type", ProfileCodecs.auditEntity.codes),
            codeCheck("audit_log", "event"),
            codeCheck("audit_log", "reason_code"),
            enumCheck("audit_log", "source", CommonCodecs.changeSource.codes),
            jsonCheck("audit_log", "details_json"),
            // Audit nije mesto za slobodan tekst: samo id-jevi i kodovi, pa je nekoliko KB sasvim dovoljno.
            lengthCheck("audit_log", "details_json", 2, MAX_AUDIT_DETAILS),
            dateCheck("audit_log", "local_date"),
            appendOnly("audit_log"),
        )

    val all: List<Constraint> =
        appMeta + profile + equipment + restriction + tolerated + wizard + bodyMetric + ruleConfig +
            stateTransition + auditLog

    private fun range(
        table: String,
        column: String,
        min: Int,
        max: Int,
        name: String = "chk_${table}_$column",
    ) = Constraint(table, name, ConstraintSql.notBetween(column, min.toLong(), max.toLong()), listOf(column))

    private fun enumCheck(
        table: String,
        column: String,
        codes: List<String>,
    ) = Constraint(table, "chk_${table}_$column", ConstraintSql.notIn(column, codes), listOf(column))

    private fun boolCheck(
        table: String,
        column: String,
    ) = Constraint(table, "chk_${table}_$column", ConstraintSql.notBool(column), listOf(column))

    private fun lengthCheck(
        table: String,
        column: String,
        min: Int,
        max: Int,
    ) = Constraint(table, "chk_${table}_${column}_length", ConstraintSql.badLength(column, min, max), listOf(column))

    private fun jsonCheck(
        table: String,
        column: String,
    ) = Constraint(table, "chk_${table}_$column", ConstraintSql.badJson(column), listOf(column))

    private fun dateCheck(
        table: String,
        column: String,
    ) = Constraint(table, "chk_${table}_$column", ConstraintSql.badDate(column), listOf(column))

    private fun codeCheck(
        table: String,
        column: String,
    ) = Constraint(table, "chk_${table}_$column", ConstraintSql.badCode(column), listOf(column))

    private fun appendOnly(table: String) =
        Constraint(table, "imm_$table", "1", events = setOf(ConstraintEvent.UPDATE, ConstraintEvent.DELETE))
}
