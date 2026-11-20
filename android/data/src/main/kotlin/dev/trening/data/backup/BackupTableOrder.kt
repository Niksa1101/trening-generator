package dev.trening.data.backup

import dev.trening.engine.model.PlanLayer

/** `plan_day` ima po jedan korak za svaki sloj (DB 7.2), dok ostale tabele imaju jedan korak. */
data class BackupTableStep(
    val tableName: String,
    val planLayer: PlanLayer? = null,
)

object BackupTableOrder {
    /** Redosled umetanja redova u jednoj transakciji sa odloženim FK proverama (DB 7.2). */
    val restore: List<BackupTableStep> =
        listOf(
            BackupTableStep("rule_config"),
            BackupTableStep("training_profile"),
            BackupTableStep("equipment_item"),
            BackupTableStep("body_metric"),
            BackupTableStep("wizard_draft"),
            BackupTableStep("macrocycle"),
            BackupTableStep("macrocycle_revision"),
            BackupTableStep("cycle"),
            BackupTableStep("test_battery"),
            BackupTableStep("injury_state"),
            BackupTableStep("safety_event"),
            BackupTableStep("user_restriction"),
            BackupTableStep("readiness_log"),
            BackupTableStep("plan_version"),
            BackupTableStep("recovery_phase"),
            BackupTableStep("plan_week"),
            BackupTableStep("plan_day", PlanLayer.PLAN),
            BackupTableStep("session"),
            BackupTableStep("plan_day", PlanLayer.SESSION),
            BackupTableStep("plan_block"),
            BackupTableStep("plan_item"),
            BackupTableStep("test_observation"),
            BackupTableStep("training_max_revision"),
            BackupTableStep("plan_version_training_max"),
            BackupTableStep("set_log"),
            BackupTableStep("plan_adjustment"),
            BackupTableStep("pain_log"),
            BackupTableStep("phase_decision"),
            BackupTableStep("tolerated_reference"),
            BackupTableStep("rehab_log"),
            BackupTableStep("specialization_target"),
            BackupTableStep("accessory_progress"),
            BackupTableStep("state_transition"),
            BackupTableStep("audit_log"),
        )

    /** Payload ima jedan ključ po tabeli, uključujući oba sloja `plan_day` (D114). */
    val export: List<String> = restore.map(BackupTableStep::tableName).distinct()
}
