package dev.trening.engine.validation

import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.rules.RuleConfig

/** Finalni bezbednosni validator + zaokruzivanje (PRD F21.1, pipeline koraci 9-10). STUB: implementira T039. */
fun validatePlan(
    draft: PlanDraft,
    constraints: SafetyConstraints,
    config: RuleConfig,
): ValidationOutcome = TODO("T039")
