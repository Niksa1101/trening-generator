package dev.trening.data.db.constraint

import dev.trening.data.db.converter.CommonCodecs
import dev.trening.data.db.converter.InjuryCodecs
import dev.trening.data.db.converter.PlanCodecs
import dev.trening.engine.model.AdjustmentScope

// T032: provere za DB 3.5-3.6 (plan, sesija). Svaki `check:` iz DB je `chk_<tabela>_<kolona>` trigger (vrednosti iz
// Kotlin enum-a), a nepromenljivost (`imm_*`) čuva potvrđene revizije i započete snapshot-e sesija (D91).
// Provere sa `json_valid` ne rade u Robolectric-u (D117); njihov SQL proverava `PlanConstraintsTest`.
object PlanConstraints {
    private const val MAX = Int.MAX_VALUE.toLong()

    /** Statusi sesije posle kojih je snapshot započet i nepromenljiv (osim bezbednosnog prekida). */
    private const val STARTED = "'in_progress','completed','partial','skipped'"

    // Sve kolone tabela koje imaju `imm_*` proveru; `PlanConstraintsTest` ih poredi sa stvarnom šemom.
    internal val PLAN_VERSION_COLUMNS =
        columns(
            "cycle_id revision_no kind status scope parent_version_id effective_from effective_to reason_code " +
                "source explanation diff_summary_json engine_version template_version rule_config_id inputs_json " +
                "inputs_hash output_hash based_on_version open_marker proposed_at decided_at decided_by pruned_at " +
                "version",
        )

    internal val PLAN_DAY_COLUMNS =
        columns(
            "cycle_id plan_version_id plan_week_id layer session_id source_plan_day_id date week_index day_type " +
                "day_role title template_week template_day elbow_phase dips_phase notes provenance_json " +
                "current_marker superseded_at superseded_by_version_id",
        )

    internal val PLAN_BLOCK_COLUMNS =
        columns(
            "plan_day_id position kind label sets rest_kind rest_sec rest_per_rep_sec emom_interval_sec text " +
                "meta_json provenance_json source_block_id",
        )

    internal val PLAN_ITEM_COLUMNS =
        columns(
            "plan_block_id position exercise_code variant_code role base_code base_value " +
                "training_max_revision_id pct_bp planned_pct_bp reps reps_scheme_json duration_sec per_leg " +
                "unilateral band_label load_g support_height_cm tempo target_rir rep_range_min rep_range_max " +
                "substituted_from rehab_substitution note provenance_json source_item_id cancelled_from_set " +
                "cancel_reason_code",
        )

    /** Kolone `plan_day` plan sloja potvrđene revizije koje smeju da se menjaju (zamena dana, DB 5.4). */
    private val PLAN_DAY_MUTABLE = setOf("current_marker", "superseded_at", "superseded_by_version_id")

    /** Kolone `plan_item` započetog snapshot-a koje smeju da se menjaju (bezbednosni prekid, DB 3.5). */
    private val PLAN_ITEM_CANCEL = setOf("cancelled_from_set", "cancel_reason_code")

    private fun columns(names: String): List<String> = names.split(" ")

    private fun enum(
        table: String,
        column: String,
        codes: List<String>,
    ) = Constraint(table, "chk_${table}_$column", ConstraintSql.notIn(column, codes), listOf(column))

    private fun range(
        table: String,
        column: String,
        min: Long,
        max: Long,
    ) = Constraint(table, "chk_${table}_$column", ConstraintSql.notBetween(column, min, max), listOf(column))

    private fun date(
        table: String,
        column: String,
    ) = Constraint(table, "chk_${table}_$column", ConstraintSql.badDate(column), listOf(column))

    private fun json(
        table: String,
        column: String,
    ) = Constraint(table, "chk_${table}_$column", ConstraintSql.badJson(column), listOf(column))

    private fun bool(
        table: String,
        column: String,
    ) = Constraint(table, "chk_${table}_$column", ConstraintSql.notBool(column), listOf(column))

    private fun code(
        table: String,
        column: String,
    ) = Constraint(table, "chk_${table}_$column", ConstraintSql.badCode(column), listOf(column))

    private fun length(
        table: String,
        column: String,
        max: Int,
    ) = Constraint(table, "chk_${table}_$column", ConstraintSql.badLength(column, 0, max), listOf(column))

    private fun marker(
        table: String,
        column: String,
    ) = Constraint(table, "chk_${table}_$column", ConstraintSql.badMarker(column), listOf(column))

    /** `NEW.c IS NOT OLD.c` za svaku kolonu (NULL-bezbedno): istinito kad se bilo koja promenila. */
    private fun changed(columns: Collection<String>) = columns.joinToString(" OR ") { "NEW.$it IS NOT OLD.$it" }

    /** Status sesije čiji je snapshot dan [dayRef] (izraz za `plan_day.id`), ili NULL ako dan nije snapshot. */
    private fun sessionStatusOfDay(dayRef: String) =
        "(SELECT s.status FROM plan_day d JOIN session s ON s.id = d.session_id WHERE d.id = $dayRef)"

    private fun sessionStatusOfBlock(blockRef: String) =
        "(SELECT s.status FROM plan_block b JOIN plan_day d ON d.id = b.plan_day_id " +
            "JOIN session s ON s.id = d.session_id WHERE b.id = $blockRef)"

    private val planVersion =
        listOf(
            range("plan_version", "revision_no", 1, MAX),
            enum("plan_version", "kind", PlanCodecs.planVersionKind.codes),
            // `kind = baseline` ⇔ `revision_no = 1`.
            Constraint(
                table = "plan_version",
                name = "chk_plan_version_kind_revision",
                condition = "(NEW.kind = 'baseline') <> (NEW.revision_no = 1)",
                columns = listOf("kind", "revision_no"),
            ),
            enum("plan_version", "status", InjuryCodecs.decisionStatus.codes),
            // DB 3.5: revizija plana važi za nedelju, ciklus ili makrociklus (ostale vrednosti enum-a su za izmene).
            enum(
                "plan_version",
                "scope",
                listOf(AdjustmentScope.WEEK, AdjustmentScope.CYCLE, AdjustmentScope.MACROCYCLE).map { it.code },
            ),
            date("plan_version", "effective_from"),
            date("plan_version", "effective_to"),
            code("plan_version", "reason_code"),
            enum("plan_version", "source", CommonCodecs.changeSource.codes),
            length("plan_version", "explanation", 600),
            json("plan_version", "diff_summary_json"),
            json("plan_version", "inputs_json"),
            enum("plan_version", "decided_by", CommonCodecs.changeSource.codes),
            marker("plan_version", "open_marker"),
            // `open_marker = 1` ⇔ `proposed` (DB 1.6).
            Constraint(
                table = "plan_version",
                name = "chk_plan_version_marker",
                condition = "(NEW.open_marker IS 1) <> (NEW.status = 'proposed')",
                columns = listOf("open_marker", "status"),
            ),
            // Posle `confirmed` menja se samo `pruned_at` (DB 3.5).
            Constraint(
                table = "plan_version",
                name = "imm_plan_version_confirmed",
                condition =
                    "OLD.status = 'confirmed' AND (" +
                        changed(PLAN_VERSION_COLUMNS.filterNot { it == "pruned_at" }) + ")",
                events = setOf(ConstraintEvent.UPDATE),
            ),
        )

    private val planVersionTrainingMax =
        listOf(enum("plan_version_training_max", "base_code", CommonCodecs.testCode.codes))

    private val planWeek =
        listOf(
            range("plan_week", "week_index", 0, MAX),
            enum("plan_week", "week_kind", PlanCodecs.weekKind.codes),
            date("plan_week", "start_date"),
            date("plan_week", "end_date"),
            json("plan_week", "omitted_json"),
        )

    private val planDay =
        listOf(
            enum("plan_day", "layer", PlanCodecs.planLayer.codes),
            // `layer = session` ⇔ `session_id` zadat (DB 3.5).
            Constraint(
                table = "plan_day",
                name = "chk_plan_day_session_layer",
                condition = "(NEW.layer = 'session') <> (NEW.session_id IS NOT NULL)",
                columns = listOf("layer", "session_id"),
            ),
            date("plan_day", "date"),
            range("plan_day", "week_index", 0, MAX),
            enum("plan_day", "day_type", PlanCodecs.dayType.codes),
            enum("plan_day", "day_role", PlanCodecs.trainingDayRole.codes),
            enum("plan_day", "elbow_phase", InjuryCodecs.elbowPhase.codes),
            enum("plan_day", "dips_phase", InjuryCodecs.dipsPhase.codes),
            json("plan_day", "provenance_json"),
            marker("plan_day", "current_marker"),
            // `current_marker` samo za `layer = plan` (DB 3.5).
            Constraint(
                table = "plan_day",
                name = "chk_plan_day_marker_layer",
                condition = "NEW.current_marker IS NOT NULL AND NEW.layer <> 'plan'",
                columns = listOf("current_marker", "layer"),
            ),
            // Dan `plan` sloja potvrđene revizije menja samo `current_marker` i `superseded_*` (DB 3.5, 5.4).
            Constraint(
                table = "plan_day",
                name = "imm_plan_day_plan_layer",
                condition =
                    "OLD.layer = 'plan' AND " +
                        "(SELECT v.status FROM plan_version v WHERE v.id = OLD.plan_version_id) = 'confirmed' AND (" +
                        changed(PLAN_DAY_COLUMNS.filterNot { it in PLAN_DAY_MUTABLE }) + ")",
                events = setOf(ConstraintEvent.UPDATE),
            ),
            // Započet snapshot je nepromenljiv i ne briše se (D91); neodrađen se regeneriše brisanjem.
            Constraint(
                table = "plan_day",
                name = "imm_plan_day_session_started",
                condition =
                    "OLD.layer = 'session' AND (SELECT s.status FROM session s WHERE s.id = OLD.session_id) " +
                        "IN ($STARTED) AND (" + changed(PLAN_DAY_COLUMNS) + ")",
                events = setOf(ConstraintEvent.UPDATE),
            ),
            Constraint(
                table = "plan_day",
                name = "imm_plan_day_session_started_delete",
                condition =
                    "OLD.layer = 'session' AND (SELECT s.status FROM session s WHERE s.id = OLD.session_id) " +
                        "IN ($STARTED)",
                events = setOf(ConstraintEvent.DELETE),
            ),
        )

    private val planBlock =
        listOf(
            enum("plan_block", "kind", PlanCodecs.blockKind.codes),
            enum("plan_block", "rest_kind", PlanCodecs.restKind.codes),
            range("plan_block", "sets", 1, MAX),
            range("plan_block", "rest_sec", 0, MAX),
            range("plan_block", "rest_per_rep_sec", 0, MAX),
            range("plan_block", "emom_interval_sec", 1, MAX),
            json("plan_block", "meta_json"),
            json("plan_block", "provenance_json"),
            Constraint(
                table = "plan_block",
                name = "imm_plan_block_session_started",
                condition =
                    "${sessionStatusOfDay("OLD.plan_day_id")} IN ($STARTED) AND (" +
                        changed(PLAN_BLOCK_COLUMNS) + ")",
                events = setOf(ConstraintEvent.UPDATE),
            ),
            Constraint(
                table = "plan_block",
                name = "imm_plan_block_session_started_delete",
                condition = "${sessionStatusOfDay("OLD.plan_day_id")} IN ($STARTED)",
                events = setOf(ConstraintEvent.DELETE),
            ),
        )

    private val planItem =
        listOf(
            enum("plan_item", "role", PlanCodecs.itemRole.codes),
            enum("plan_item", "base_code", CommonCodecs.testCode.codes),
            bool("plan_item", "per_leg"),
            bool("plan_item", "unilateral"),
            bool("plan_item", "rehab_substitution"),
            range("plan_item", "reps", 0, MAX),
            range("plan_item", "duration_sec", 0, MAX),
            range("plan_item", "target_rir", 0, 5),
            Constraint(
                table = "plan_item",
                name = "chk_plan_item_rep_range",
                condition =
                    "NEW.rep_range_min IS NOT NULL AND NEW.rep_range_max IS NOT NULL " +
                        "AND NEW.rep_range_min > NEW.rep_range_max",
                columns = listOf("rep_range_min", "rep_range_max"),
            ),
            // Tačno jedno od `reps`, `reps_scheme_json`, `duration_sec` (kao v1).
            Constraint(
                table = "plan_item",
                name = "chk_plan_item_dose_exactly_one",
                condition =
                    "(NEW.reps IS NOT NULL) + (NEW.reps_scheme_json IS NOT NULL) + " +
                        "(NEW.duration_sec IS NOT NULL) <> 1",
                columns = listOf("reps", "reps_scheme_json", "duration_sec"),
            ),
            json("plan_item", "reps_scheme_json"),
            json("plan_item", "provenance_json"),
            range("plan_item", "cancelled_from_set", 0, MAX),
            code("plan_item", "cancel_reason_code"),
            // `cancel_reason_code` ⇔ `cancelled_from_set` (DB 3.5).
            Constraint(
                table = "plan_item",
                name = "chk_plan_item_cancel_pair",
                condition = "(NEW.cancelled_from_set IS NULL) <> (NEW.cancel_reason_code IS NULL)",
                columns = listOf("cancelled_from_set", "cancel_reason_code"),
            ),
            // Prekid serija postoji samo u `session` sloju.
            Constraint(
                table = "plan_item",
                name = "chk_plan_item_cancel_layer",
                condition =
                    "NEW.cancelled_from_set IS NOT NULL AND (SELECT d.layer FROM plan_block b " +
                        "JOIN plan_day d ON d.id = b.plan_day_id WHERE b.id = NEW.plan_block_id) IS NOT 'session'",
                columns = listOf("cancelled_from_set", "plan_block_id"),
            ),
            // Kad je sesija `in_progress` ili zatvorena, menjaju se samo `cancelled_from_set` i `cancel_reason_code`.
            Constraint(
                table = "plan_item",
                name = "imm_plan_item_session_started",
                condition =
                    "${sessionStatusOfBlock("OLD.plan_block_id")} IN ($STARTED) AND (" +
                        changed(PLAN_ITEM_COLUMNS.filterNot { it in PLAN_ITEM_CANCEL }) + ")",
                events = setOf(ConstraintEvent.UPDATE),
            ),
            Constraint(
                table = "plan_item",
                name = "imm_plan_item_session_started_delete",
                condition = "${sessionStatusOfBlock("OLD.plan_block_id")} IN ($STARTED)",
                events = setOf(ConstraintEvent.DELETE),
            ),
        )

    private val session =
        listOf(
            enum("session", "status", PlanCodecs.sessionStatus.codes),
            enum("session", "readiness_status", PlanCodecs.readinessStatus.codes),
            json("session", "readiness_reasons_json"),
            range("session", "duration_min", 1, 600),
            range("session", "session_rpe", 1, 10),
            enum("session", "end_reason", PlanCodecs.sessionEndReason.codes),
            enum("session", "skip_reason", PlanCodecs.skipReason.codes),
            // `status = skipped` ⇒ `skip_reason` zadat (DB 3.6).
            Constraint(
                table = "session",
                name = "chk_session_skip_reason_required",
                condition = "NEW.status = 'skipped' AND NEW.skip_reason IS NULL",
                columns = listOf("status", "skip_reason"),
            ),
            length("session", "note", 2000),
            date("session", "local_date"),
            // Sesija se zasniva na odobrenom danu (`plan` sloj), ne na snapshot-u.
            Constraint(
                table = "session",
                name = "chk_session_plan_day_layer",
                condition = "(SELECT d.layer FROM plan_day d WHERE d.id = NEW.plan_day_id) IS NOT 'plan'",
                columns = listOf("plan_day_id"),
            ),
        )

    private val setLog =
        listOf(
            range("set_log", "set_index", 0, MAX),
            range("set_log", "actual_reps", 0, 999),
            range("set_log", "actual_duration_sec", 0, MAX),
            bool("set_log", "done"),
            enum("set_log", "skip_reason", PlanCodecs.skipReason.codes),
            // `done = 0` ⇒ `skip_reason` zadat (F16.1).
            Constraint(
                table = "set_log",
                name = "chk_set_log_skip_reason_required",
                condition = "NEW.done = 0 AND NEW.skip_reason IS NULL",
                columns = listOf("done", "skip_reason"),
            ),
            range("set_log", "rir", 0, 10),
            bool("set_log", "is_rir_reference"),
            bool("set_log", "technique_ok"),
            // `set_log` pokazuje samo na stavke `session` sloja (D91) i to sesije koja je upisana (denormalizacija).
            Constraint(
                table = "set_log",
                name = "chk_set_log_session_layer",
                condition =
                    "(SELECT d.layer FROM plan_item i JOIN plan_block b ON b.id = i.plan_block_id " +
                        "JOIN plan_day d ON d.id = b.plan_day_id WHERE i.id = NEW.plan_item_id) IS NOT 'session'",
                columns = listOf("plan_item_id"),
            ),
            Constraint(
                table = "set_log",
                name = "chk_set_log_session_match",
                condition =
                    "(SELECT d.session_id FROM plan_item i JOIN plan_block b ON b.id = i.plan_block_id " +
                        "JOIN plan_day d ON d.id = b.plan_day_id WHERE i.id = NEW.plan_item_id) IS NOT NEW.session_id",
                columns = listOf("plan_item_id", "session_id"),
            ),
        )

    private val planAdjustment =
        listOf(
            enum("plan_adjustment", "scope", PlanCodecs.adjustmentScope.codes),
            enum("plan_adjustment", "action", PlanCodecs.adjustmentAction.codes),
            code("plan_adjustment", "reason_code"),
            enum("plan_adjustment", "source", CommonCodecs.changeSource.codes),
            json("plan_adjustment", "before_json"),
            json("plan_adjustment", "after_json"),
            // Tačno jedno od `session_id`, `plan_version_id` (DB 3.6).
            Constraint(
                table = "plan_adjustment",
                name = "chk_plan_adjustment_owner",
                condition = "(NEW.session_id IS NOT NULL) + (NEW.plan_version_id IS NOT NULL) <> 1",
                columns = listOf("session_id", "plan_version_id"),
            ),
        )

    private val readinessLog =
        listOf(
            date("readiness_log", "local_date"),
            range("readiness_log", "sleep_min", 0, 960),
            range("readiness_log", "sleep_quality", 1, 5),
            enum("readiness_log", "sleep_source", CommonCodecs.dataSource.codes),
            range("readiness_log", "energy", 1, 5),
            range("readiness_log", "fatigue", 1, 5),
            range("readiness_log", "stress", 1, 5),
            bool("readiness_log", "new_symptoms"),
            length("readiness_log", "symptoms_note", 1000),
            range("readiness_log", "morning_hr_bpm", 30, 220),
            enum("readiness_log", "hr_source", CommonCodecs.dataSource.codes),
            json("readiness_log", "extended_json"),
            enum("readiness_log", "status", PlanCodecs.readinessStatus.codes),
            json("readiness_log", "status_reasons_json"),
            range("readiness_log", "input_completeness_pct", 0, 100),
        )

    private val rehabLog =
        listOf(
            date("rehab_log", "local_date"),
            enum("rehab_log", "kind", PlanCodecs.rehabKind.codes),
            bool("rehab_log", "done"),
            range("rehab_log", "minutes", 1, 180),
            length("rehab_log", "dose_note", 500),
        )

    val all: List<Constraint> =
        planVersion + planVersionTrainingMax + planWeek + planDay + planBlock + planItem +
            session + setLog + planAdjustment + readinessLog + rehabLog
}
