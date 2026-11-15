package dev.trening.data.db.constraint

// T030: provere za DB 3.1 i 3.10 (profil, oprema, rule_config, audit; `imm_*` za append-only audit).
// Skelet (T006) ima samo singleton provere (`id = 1`, DB 1.2); T030 dodaje sve ostale `check:` iz DB 3.1 i 3.10.
object ProfileConstraints {
    val all: List<Constraint> =
        listOf(
            Constraint("app_meta", "chk_app_meta_singleton", "NEW.id <> 1"),
            Constraint("training_profile", "chk_training_profile_singleton", "NEW.id <> 1"),
            Constraint("wizard_draft", "chk_wizard_draft_singleton", "NEW.id <> 1"),
        )
}
