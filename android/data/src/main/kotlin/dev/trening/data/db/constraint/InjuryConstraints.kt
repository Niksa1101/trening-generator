package dev.trening.data.db.constraint

import dev.trening.data.db.constraint.ConstraintSql.badDate
import dev.trening.data.db.constraint.ConstraintSql.badJson
import dev.trening.data.db.constraint.ConstraintSql.notBetween
import dev.trening.data.db.constraint.ConstraintSql.notIn
import dev.trening.data.db.converter.InjuryCodecs
import dev.trening.engine.model.SafetySymptom

// T033: provere za DB 3.7-3.9 (povreda, prelazne faze, specijalizacija): enum-i, opsezi, datumi, JSON, markeri
// (DB 1.6) i unakrsna pravila (faze po `phase_kind`, lokacija bola, `merged_into_id`). Uslov je istinit za NEVAŽEĆ red.
object InjuryConstraints {
    private fun anyOf(vararg conditions: String): String = conditions.joinToString(" OR ") { "($it)" }

    private fun quoted(codes: Iterable<String>): String = codes.joinToString(",") { "'$it'" }

    private val elbowPhases = quoted(InjuryCodecs.elbowPhase.codes)
    private val dipsPhases = quoted(InjuryCodecs.dipsPhase.codes)
    private val symptomCodes = SafetySymptom.entries.map { it.code }

    private val injuryState: List<Constraint> =
        listOf(
            Constraint(
                "injury_state",
                "chk_injury_state_region",
                notIn("region", InjuryCodecs.bodyRegion.codes),
                columns = listOf("region"),
            ),
            Constraint(
                "injury_state",
                "chk_injury_state_status",
                notIn("status", InjuryCodecs.injuryStatus.codes),
                columns = listOf("status"),
            ),
            Constraint(
                "injury_state",
                "chk_injury_state_activation_source",
                notIn("activation_source", InjuryCodecs.activationSource.codes),
                columns = listOf("activation_source"),
            ),
            Constraint(
                "injury_state",
                "chk_injury_state_phases",
                anyOf(
                    notIn("current_l_phase", InjuryCodecs.elbowPhase.codes),
                    notIn("current_p_phase", InjuryCodecs.dipsPhase.codes),
                ),
                columns = listOf("current_l_phase", "current_p_phase"),
            ),
            Constraint(
                "injury_state",
                "chk_injury_state_dates",
                anyOf(
                    badDate("activated_on"),
                    badDate("resolved_on"),
                    badDate("l_phase_since"),
                    badDate("p_phase_since"),
                ),
                columns = listOf("activated_on", "resolved_on", "l_phase_since", "p_phase_since"),
            ),
            // `active_marker = 1` ⇔ status nije `resolved` (DB 1.6).
            Constraint(
                "injury_state",
                "chk_injury_state_marker",
                anyOf(
                    "NEW.status <> 'resolved' AND NEW.active_marker IS NOT 1",
                    "NEW.status = 'resolved' AND NEW.active_marker IS NOT NULL",
                ),
                columns = listOf("status", "active_marker"),
            ),
            // Razrešena epizoda mora da zna kad je razrešena.
            Constraint(
                "injury_state",
                "chk_injury_state_resolved",
                "NEW.status = 'resolved' AND (NEW.resolved_on IS NULL OR NEW.resolved_at IS NULL)",
                columns = listOf("status", "resolved_on", "resolved_at"),
            ),
        )

    private val phaseDecision: List<Constraint> =
        listOf(
            Constraint(
                "phase_decision",
                "chk_phase_decision_enums",
                anyOf(
                    notIn("phase_kind", InjuryCodecs.phaseKind.codes),
                    notIn("decision", InjuryCodecs.phaseDecisionKind.codes),
                    notIn("trigger", InjuryCodecs.phaseTrigger.codes),
                    notIn("status", InjuryCodecs.decisionStatus.codes),
                    notIn("decided_by", InjuryCodecs.changeSource.codes),
                ),
                columns = listOf("phase_kind", "decision", "trigger", "status", "decided_by"),
            ),
            // `from_phase` / `to_phase` su L0-L4 za `phase_kind = L`, P0-P4 za `P`; `from_phase` je NULL samo za `pocetna`.
            Constraint(
                "phase_decision",
                "chk_phase_decision_phases",
                anyOf(
                    "NEW.phase_kind = 'L' AND (NEW.to_phase NOT IN ($elbowPhases) " +
                        "OR (NEW.from_phase IS NOT NULL AND NEW.from_phase NOT IN ($elbowPhases)))",
                    "NEW.phase_kind = 'P' AND (NEW.to_phase NOT IN ($dipsPhases) " +
                        "OR (NEW.from_phase IS NOT NULL AND NEW.from_phase NOT IN ($dipsPhases)))",
                    "NEW.from_phase IS NULL AND NEW.decision <> 'pocetna'",
                ),
                columns = listOf("phase_kind", "from_phase", "to_phase", "decision"),
            ),
            Constraint("phase_decision", "chk_phase_decision_effective_from", badDate("effective_from")),
            Constraint("phase_decision", "chk_phase_decision_evidence", badJson("evidence_json")),
            // `open_marker = 1` ⇔ status `proposed` (DB 1.6).
            Constraint(
                "phase_decision",
                "chk_phase_decision_marker",
                anyOf(
                    "NEW.status = 'proposed' AND NEW.open_marker IS NOT 1",
                    "NEW.status <> 'proposed' AND NEW.open_marker IS NOT NULL",
                ),
                columns = listOf("status", "open_marker"),
            ),
            // Hard stop odluke (`activation`, `immediate_regression` od `safety`) su odmah potvrđene (DB 3.7).
            Constraint(
                "phase_decision",
                "chk_phase_decision_safety",
                "NEW.trigger IN ('activation','immediate_regression') AND NEW.decided_by = 'safety' " +
                    "AND NEW.status <> 'confirmed'",
                columns = listOf("trigger", "decided_by", "status"),
            ),
            Constraint(
                "phase_decision",
                "chk_phase_decision_decided",
                "NEW.status = 'confirmed' AND NEW.decided_at IS NULL",
                columns = listOf("status", "decided_at"),
            ),
        )

    private val painLog: List<Constraint> =
        listOf(
            Constraint(
                "pain_log",
                "chk_pain_log_enums",
                anyOf(
                    notIn("moment", InjuryCodecs.painMoment.codes),
                    notIn("region", InjuryCodecs.bodyRegion.codes),
                    notIn("side", InjuryCodecs.side.codes),
                    notIn("location", InjuryCodecs.painLocation.codes),
                    notIn("rom", InjuryCodecs.romStatus.codes),
                    notIn("function_loss", InjuryCodecs.functionLoss.codes),
                ),
                columns = listOf("moment", "region", "side", "location", "rom", "function_loss"),
            ),
            Constraint("pain_log", "chk_pain_log_score", notBetween("score", 0, 10), columns = listOf("score")),
            Constraint("pain_log", "chk_pain_log_reference_date", badDate("reference_date")),
            // Lakat: `spolja` ili `unutra`; ostale regije: `opste` (ključ je NOT NULL, DB 3.7).
            Constraint(
                "pain_log",
                "chk_pain_log_location",
                anyOf(
                    "NEW.region = 'elbow' AND NEW.location NOT IN ('spolja','unutra')",
                    "NEW.region <> 'elbow' AND NEW.location <> 'opste'",
                ),
                columns = listOf("region", "location"),
            ),
            Constraint("pain_log", "chk_pain_log_note", "length(NEW.note) > 1000", columns = listOf("note")),
        )

    private val safetyEvent: List<Constraint> =
        listOf(
            Constraint(
                "safety_event",
                "chk_safety_event_enums",
                anyOf(
                    notIn("action", InjuryCodecs.safetyAction.codes),
                    notIn("region", InjuryCodecs.bodyRegion.codes),
                    notIn("side", InjuryCodecs.side.codes),
                ),
                columns = listOf("action", "region", "side"),
            ),
            Constraint("safety_event", "chk_safety_event_local_date", badDate("local_date")),
            // JSON niz, neprazan, samo kodovi `safety_symptom` (zove JSON funkcije: samo na uređaju).
            Constraint(
                "safety_event",
                "chk_safety_event_symptoms",
                "CASE WHEN json_valid(NEW.symptoms_json) = 0 THEN 1 " +
                    "WHEN json_type(NEW.symptoms_json) <> 'array' THEN 1 " +
                    "WHEN json_array_length(NEW.symptoms_json) = 0 THEN 1 " +
                    "WHEN EXISTS (SELECT 1 FROM json_each(NEW.symptoms_json) WHERE type <> 'text' OR value NOT IN " +
                    "(${quoted(symptomCodes)})) THEN 1 ELSE 0 END = 1",
                columns = listOf("symptoms_json"),
            ),
        )

    private val recoveryPhase: List<Constraint> =
        listOf(
            Constraint(
                "recovery_phase",
                "chk_recovery_phase_enums",
                anyOf(
                    notIn("type", InjuryCodecs.recoveryPhaseType.codes),
                    notIn("status", InjuryCodecs.recoveryStatus.codes),
                    notIn("readiness_outcome", InjuryCodecs.retestReadiness.codes),
                    notIn("decided_by", InjuryCodecs.changeSource.codes),
                ),
                columns = listOf("type", "status", "readiness_outcome", "decided_by"),
            ),
            Constraint(
                "recovery_phase",
                "chk_recovery_phase_dates",
                anyOf(
                    badDate("planned_start_date"),
                    badDate("planned_end_date"),
                    badDate("actual_start_date"),
                    badDate("actual_end_date"),
                    "NEW.planned_end_date < NEW.planned_start_date",
                    "NEW.actual_end_date IS NOT NULL AND NEW.actual_start_date IS NOT NULL " +
                        "AND NEW.actual_end_date < NEW.actual_start_date",
                ),
                columns = listOf("planned_start_date", "planned_end_date", "actual_start_date", "actual_end_date"),
            ),
            // `status = merged` ⇔ `merged_into_id` postoji (DB 3.8).
            Constraint(
                "recovery_phase",
                "chk_recovery_phase_merged",
                anyOf(
                    "NEW.status = 'merged' AND NEW.merged_into_id IS NULL",
                    "NEW.status <> 'merged' AND NEW.merged_into_id IS NOT NULL",
                    "NEW.merged_into_id = NEW.id",
                ),
                columns = listOf("status", "merged_into_id"),
            ),
            Constraint(
                "recovery_phase",
                "chk_recovery_phase_json",
                anyOf(badJson("constraints_json"), badJson("reasons_json")),
                columns = listOf("constraints_json", "reasons_json"),
            ),
            // `open_marker = 1` ⇔ status `proposed` (DB 1.6).
            Constraint(
                "recovery_phase",
                "chk_recovery_phase_marker",
                anyOf(
                    "NEW.status = 'proposed' AND NEW.open_marker IS NOT 1",
                    "NEW.status <> 'proposed' AND NEW.open_marker IS NOT NULL",
                ),
                columns = listOf("status", "open_marker"),
            ),
        )

    private val specialization: List<Constraint> =
        listOf(
            Constraint(
                "specialization_target",
                "chk_specialization_target_enums",
                anyOf(
                    notIn("muscle_group", InjuryCodecs.muscleGroup.codes),
                    notIn("priority", InjuryCodecs.specPriority.codes),
                    notIn("source", InjuryCodecs.changeSource.codes),
                ),
                columns = listOf("muscle_group", "priority", "source"),
            ),
            // `active_marker = 1` ⇔ nije deaktiviran (DB 1.6).
            Constraint(
                "specialization_target",
                "chk_specialization_target_marker",
                anyOf(
                    "NEW.deactivated_at IS NULL AND NEW.active_marker IS NOT 1",
                    "NEW.deactivated_at IS NOT NULL AND NEW.active_marker IS NOT NULL",
                ),
                columns = listOf("deactivated_at", "active_marker"),
            ),
        )

    private val accessory: List<Constraint> =
        listOf(
            Constraint(
                "accessory_progress",
                "chk_accessory_progress_enums",
                anyOf(
                    notIn("status", InjuryCodecs.decisionStatus.codes),
                    notIn("state", InjuryCodecs.accessoryState.codes),
                    notIn("reason_code", InjuryCodecs.reasonCode.codes),
                    notIn("source", InjuryCodecs.changeSource.codes),
                ),
                columns = listOf("status", "state", "reason_code", "source"),
            ),
            Constraint("accessory_progress", "chk_accessory_progress_sets", notBetween("sets", 0, 10), listOf("sets")),
            Constraint(
                "accessory_progress",
                "chk_accessory_progress_reps",
                "NEW.rep_min < 1 OR NEW.rep_min > NEW.rep_max OR NEW.rep_max > 50",
                columns = listOf("rep_min", "rep_max"),
            ),
            Constraint(
                "accessory_progress",
                "chk_accessory_progress_rir",
                anyOf(notBetween("target_rir_min", 0, 5), notBetween("target_rir_max", 0, 5)),
                columns = listOf("target_rir_min", "target_rir_max"),
            ),
            Constraint(
                "accessory_progress",
                "chk_accessory_progress_exposures",
                notBetween("exposures_per_week", 0, 3),
                columns = listOf("exposures_per_week"),
            ),
            Constraint("accessory_progress", "chk_accessory_progress_effective_from", badDate("effective_from")),
            // `open_marker = 1` ⇔ status `proposed` (DB 1.6).
            Constraint(
                "accessory_progress",
                "chk_accessory_progress_marker",
                anyOf(
                    "NEW.status = 'proposed' AND NEW.open_marker IS NOT 1",
                    "NEW.status <> 'proposed' AND NEW.open_marker IS NOT NULL",
                ),
                columns = listOf("status", "open_marker"),
            ),
        )

    val all: List<Constraint> =
        injuryState + phaseDecision + painLog + safetyEvent + recoveryPhase + specialization + accessory
}
