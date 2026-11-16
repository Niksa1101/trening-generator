package dev.trening.engine.specialization

import dev.trening.engine.model.WeekDraft
import dev.trening.engine.rules.RuleConfig

/**
 * Specialization / maintenance (PRD F20, pipeline korak 6).
 *
 * PRIVREMENO (T009): identitet. Vraca nacrt nepromenjen i bez izmena, da `buildWeek` (T074) moze da se
 * integrise pre nego sto T049 (incline/decline) i T050 (lateral raise, double progression) zamene telo.
 * Potpis ostaje isti.
 */
fun applySpecialization(
    draft: WeekDraft,
    input: SpecializationInput,
    config: RuleConfig,
): SpecializationOutcome = SpecializationOutcome(draft = draft, modifications = emptyList())
