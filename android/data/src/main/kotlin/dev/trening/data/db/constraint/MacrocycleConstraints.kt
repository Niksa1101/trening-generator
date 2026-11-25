package dev.trening.data.db.constraint

import dev.trening.data.db.converter.CommonCodecs
import dev.trening.data.db.converter.InjuryCodecs
import dev.trening.data.db.converter.MacrocycleCodecs
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.TestBatteryStatus

/**
 * Provere za DB 3.2-3.4 (makrociklus, ciklus, testovi, training max): enum vrednosti, opsezi, datumi, JSON,
 * markeri (DB 1.6), `locked_at` i nepromenljivost (`imm_*`). Enum kodovi dolaze iz `MacrocycleCodecs` i `CommonCodecs`.
 */
object MacrocycleConstraints {
    private val activeMacrocycleStatuses =
        quoted(listOf(MacrocycleStatus.DRAFT, MacrocycleStatus.ACTIVE, MacrocycleStatus.REVIEW).map { it.code })
    private val inactiveCycleStatuses =
        quoted(
            listOf(CycleStatus.PROPOSED, CycleStatus.COMPLETED, CycleStatus.ABORTED, CycleStatus.DISCARDED)
                .map { it.code },
        )
    private val proposed = DecisionStatus.PROPOSED.code
    private val confirmed = DecisionStatus.CONFIRMED.code
    private val locked = TestBatteryStatus.LOCKED.code

    val all: List<Constraint> =
        macrocycle() +
            macrocycleRevision() +
            cycle() +
            testBattery() +
            testObservation() +
            trainingMaxRevision()

    private fun macrocycle(): List<Constraint> =
        listOf(
            enumCheck("macrocycle", "status", MacrocycleCodecs.macrocycleStatus.codes),
            Constraint(
                "macrocycle",
                "chk_macrocycle_horizon_weeks",
                "NEW.horizon_weeks NOT IN (12, 26, 52)",
                listOf("horizon_weeks"),
            ),
            dateCheck("macrocycle", "start_date"),
            dateCheck("macrocycle", "target_end_date"),
            dateCheck("macrocycle", "planned_end_date"),
            dateCheck("macrocycle", "actual_end_date"),
            markerCheck("macrocycle", "active_marker"),
            // active_marker = 1 <=> status draft/active/review
            Constraint(
                "macrocycle",
                "chk_macrocycle_marker",
                "(NEW.active_marker IS 1) <> (NEW.status IN ($activeMacrocycleStatuses))",
                listOf("status", "active_marker"),
            ),
        )

    private fun macrocycleRevision(): List<Constraint> =
        listOf(
            Constraint("macrocycle_revision", "chk_macrocycle_revision_revision_no", "NEW.revision_no < 1"),
            enumCheck("macrocycle_revision", "status", InjuryCodecs.decisionStatus.codes),
            Constraint(
                "macrocycle_revision",
                "chk_macrocycle_revision_reason_code",
                ConstraintSql.badCode("reason_code"),
                listOf("reason_code"),
            ),
            enumCheck("macrocycle_revision", "source", CommonCodecs.changeSource.codes),
            Constraint(
                "macrocycle_revision",
                "chk_macrocycle_revision_priorities",
                "NEW.priority_max_pct NOT BETWEEN 0 AND 100 OR " +
                    "NEW.priority_izdrzljivost_pct NOT BETWEEN 0 AND 100 OR " +
                    "NEW.priority_izgled_pct NOT BETWEEN 0 AND 100 OR " +
                    "NEW.priority_max_pct + NEW.priority_izdrzljivost_pct + NEW.priority_izgled_pct <> 100",
                listOf("priority_max_pct", "priority_izdrzljivost_pct", "priority_izgled_pct"),
            ),
            Constraint(
                "macrocycle_revision",
                "chk_macrocycle_revision_horizon_weeks",
                "NEW.horizon_weeks < 1",
                listOf("horizon_weeks"),
            ),
            dateCheck("macrocycle_revision", "planned_end_date"),
            jsonCheck("macrocycle_revision", "planned_cycles_json"),
            jsonCheck("macrocycle_revision", "deficit_json"),
            jsonCheck("macrocycle_revision", "inputs_json"),
            Constraint(
                "macrocycle_revision",
                "chk_macrocycle_revision_explanation",
                "length(NEW.explanation) > 600",
                listOf("explanation"),
            ),
            markerCheck("macrocycle_revision", "open_marker"),
            // open_marker = 1 <=> status proposed
            Constraint(
                "macrocycle_revision",
                "chk_macrocycle_revision_marker",
                "(NEW.open_marker IS 1) <> (NEW.status = '$proposed')",
                listOf("status", "open_marker"),
            ),
            // Potvrđena revizija je nepromenljiva (DB 3.2).
            Constraint(
                "macrocycle_revision",
                "imm_macrocycle_revision_confirmed",
                "OLD.status = '$confirmed'",
                events = setOf(ConstraintEvent.UPDATE, ConstraintEvent.DELETE),
            ),
        )

    private fun cycle(): List<Constraint> =
        listOf(
            Constraint("cycle", "chk_cycle_sequence_no", "NEW.sequence_no < 1", listOf("sequence_no")),
            enumCheck("cycle", "goal", CommonCodecs.goal.codes),
            enumCheck("cycle", "template_id", MacrocycleCodecs.templateId.codes),
            Constraint(
                "cycle",
                "chk_cycle_template_version",
                "NEW.template_version NOT GLOB '[a-z]*_v[0-9]*'",
                listOf("template_version"),
            ),
            enumCheck("cycle", "status", MacrocycleCodecs.cycleStatus.codes),
            Constraint(
                "cycle",
                "chk_cycle_development_weeks",
                ConstraintSql.notBetween("development_weeks", 1, 12),
                listOf("development_weeks"),
            ),
            Constraint(
                "cycle",
                "chk_cycle_template_week_cursor",
                "NEW.template_week_cursor < 0",
                listOf("template_week_cursor"),
            ),
            dateCheck("cycle", "planned_start_date"),
            dateCheck("cycle", "planned_end_date"),
            dateCheck("cycle", "start_date"),
            dateCheck("cycle", "end_date"),
            Constraint(
                "cycle",
                "chk_cycle_end_after_start",
                "NEW.start_date IS NOT NULL AND NEW.end_date IS NOT NULL AND NEW.end_date < NEW.start_date",
                listOf("start_date", "end_date"),
            ),
            jsonCheck("cycle", "schedule_snapshot_json"),
            jsonCheck("cycle", "evaluation_json"),
            markerCheck("cycle", "active_marker"),
            markerCheck("cycle", "plan_marker"),
            // active_marker = 1 <=> status nije proposed / completed / aborted / discarded
            Constraint(
                "cycle",
                "chk_cycle_marker",
                "(NEW.active_marker IS 1) <> (NEW.status NOT IN ($inactiveCycleStatuses))",
                listOf("status", "active_marker"),
            ),
            // plan_marker IS NULL <=> status discarded
            Constraint(
                "cycle",
                "chk_cycle_plan_marker_status",
                "(NEW.plan_marker IS NULL) <> (NEW.status = '${CycleStatus.DISCARDED.code}')",
                listOf("status", "plan_marker"),
            ),
        )

    private fun testBattery(): List<Constraint> =
        listOf(
            enumCheck("test_battery", "kind", MacrocycleCodecs.testBatteryKind.codes),
            enumCheck("test_battery", "status", MacrocycleCodecs.testBatteryStatus.codes),
            dateCheck("test_battery", "start_date"),
            dateCheck("test_battery", "end_date"),
            enumCheck("test_battery", "readiness_outcome", InjuryCodecs.retestReadiness.codes),
            jsonCheck("test_battery", "required_codes_json"),
            // status = 'locked' <=> locked_at IS NOT NULL
            Constraint(
                "test_battery",
                "chk_test_battery_locked_at",
                "(NEW.locked_at IS NOT NULL) <> (NEW.status = '$locked')",
                listOf("status", "locked_at"),
            ),
        )

    private fun testObservation(): List<Constraint> =
        listOf(
            enumCheck("test_observation", "test_code", CommonCodecs.testCode.codes),
            Constraint(
                "test_observation",
                "chk_test_observation_protocol_version",
                "NEW.protocol_version < 1",
                listOf("protocol_version"),
            ),
            enumCheck("test_observation", "method", MacrocycleCodecs.testProtocol.codes),
            enumCheck("test_observation", "result_status", MacrocycleCodecs.testResultStatus.codes),
            rangeCheck("test_observation", "observed_reps", 0, 500),
            rangeCheck("test_observation", "observed_level", 0, 100),
            rangeCheck("test_observation", "reported_rir", 0, 5),
            // observed => tačno jedno od observed_reps / observed_level; inače su oba NULL
            Constraint(
                "test_observation",
                "chk_test_observation_result",
                "CASE WHEN NEW.result_status = 'observed' " +
                    "THEN (NEW.observed_reps IS NULL) = (NEW.observed_level IS NULL) " +
                    "ELSE NEW.observed_reps IS NOT NULL OR NEW.observed_level IS NOT NULL END",
                listOf("result_status", "observed_reps", "observed_level"),
            ),
            Constraint(
                "test_observation",
                "chk_test_observation_estimated_max",
                "NEW.estimated_max IS NOT NULL AND NEW.observed_reps IS NOT NULL AND " +
                    "NEW.estimated_max < NEW.observed_reps",
                listOf("estimated_max", "observed_reps"),
            ),
            enumCheck("test_observation", "comparability", MacrocycleCodecs.testComparability.codes),
            Constraint(
                "test_observation",
                "chk_test_observation_deferred_reason_code",
                ConstraintSql.badCode("deferred_reason_code"),
                listOf("deferred_reason_code"),
            ),
            Constraint("test_observation", "chk_test_observation_note", "length(NEW.note) > 1000", listOf("note")),
            // Posle zaključavanja baterije nema izmene ni brisanja posmatranja; ispravka ide kroz reviziju TM-a.
            Constraint(
                "test_observation",
                "imm_test_observation_locked",
                "(SELECT status FROM test_battery WHERE id = OLD.battery_id) = '$locked'",
                events = setOf(ConstraintEvent.UPDATE, ConstraintEvent.DELETE),
            ),
            // ...ni novo posmatranje u zaključanu bateriju.
            Constraint(
                "test_observation",
                "imm_test_observation_locked_new",
                "(SELECT status FROM test_battery WHERE id = NEW.battery_id) = '$locked'",
                events = setOf(ConstraintEvent.INSERT),
            ),
        )

    private fun trainingMaxRevision(): List<Constraint> =
        listOf(
            enumCheck("training_max_revision", "base_code", CommonCodecs.testCode.codes),
            rangeCheck("training_max_revision", "value", 0, 500),
            enumCheck("training_max_revision", "status", InjuryCodecs.decisionStatus.codes),
            enumCheck("training_max_revision", "reason", MacrocycleCodecs.tmReason.codes),
            enumCheck("training_max_revision", "source", CommonCodecs.changeSource.codes),
            enumCheck("training_max_revision", "derived_from_code", CommonCodecs.testCode.codes),
            // Izvedena baza sme biti veća od izvora (Zs = 1,1 × Z, Ps = 1,2 × P; Sistem 3), T078.
            rangeCheck("training_max_revision", "factor_bp", 1, 20000),
            rangeCheck("training_max_revision", "conservative_factor_bp", 1, 10000),
            dateCheck("training_max_revision", "effective_from"),
            markerCheck("training_max_revision", "open_marker"),
            // open_marker = 1 <=> status proposed
            Constraint(
                "training_max_revision",
                "chk_training_max_revision_marker",
                "(NEW.open_marker IS 1) <> (NEW.status = '$proposed')",
                listOf("status", "open_marker"),
            ),
            // Potvrđen red je nepromenljiv (DB 3.4).
            Constraint(
                "training_max_revision",
                "imm_training_max_revision_confirmed",
                "OLD.status = '$confirmed'",
                events = setOf(ConstraintEvent.UPDATE, ConstraintEvent.DELETE),
            ),
        )

    private fun enumCheck(
        table: String,
        column: String,
        codes: List<String>,
    ) = Constraint(table, "chk_${table}_$column", ConstraintSql.notIn(column, codes), listOf(column))

    private fun rangeCheck(
        table: String,
        column: String,
        min: Long,
        max: Long,
    ) = Constraint(table, "chk_${table}_$column", ConstraintSql.notBetween(column, min, max), listOf(column))

    private fun dateCheck(
        table: String,
        column: String,
    ) = Constraint(table, "chk_${table}_$column", ConstraintSql.badDate(column), listOf(column))

    private fun jsonCheck(
        table: String,
        column: String,
    ) = Constraint(table, "chk_${table}_$column", ConstraintSql.badJson(column), listOf(column))

    private fun markerCheck(
        table: String,
        column: String,
    ) = Constraint(table, "chk_${table}_$column", ConstraintSql.badMarker(column), listOf(column))

    private fun quoted(codes: List<String>): String = codes.joinToString(",") { "'$it'" }
}
