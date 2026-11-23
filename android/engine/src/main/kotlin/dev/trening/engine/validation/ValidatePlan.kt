package dev.trening.engine.validation

import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.Dose
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.Scope
import dev.trening.engine.rules.RuleConfig

/** Poslednja kapija plana: nijedna neproverena doza ne prolazi u snapshot. */
fun validatePlan(
    draft: PlanDraft,
    constraints: SafetyConstraints,
    config: RuleConfig,
): ValidationOutcome = validatePlan(draft, constraints, config, draft)

/** Primeni relativne plafone na polazni plan kad dnevna korekcija nije kombinabilna s njima. */
internal fun validatePlan(
    draft: PlanDraft,
    constraints: SafetyConstraints,
    config: RuleConfig,
    capReference: PlanDraft,
): ValidationOutcome = validatePlan(draft, config, capReference) { constraints }

internal fun validatePlan(
    draft: PlanDraft,
    config: RuleConfig,
    capReference: PlanDraft,
    constraintsForDay: (DraftDay) -> SafetyConstraints,
): ValidationOutcome =
    validateToFixedPoint(draft, config) { current -> safetyPass(current, capReference, config, constraintsForDay) }

internal data class ValidationPass(
    val draft: PlanDraft,
    val verdicts: List<ItemVerdict> = emptyList(),
    val modifications: List<Modification> = emptyList(),
)

/** Najvise tri pokusaja; isti blok koji se i dalje menja se izostavlja uz zahtev za procenom. */
internal fun validateToFixedPoint(
    original: PlanDraft,
    config: RuleConfig,
    pass: (PlanDraft) -> ValidationPass,
): ValidationOutcome {
    var current = original
    var previous = original
    val verdicts = mutableListOf<ItemVerdict>()
    val modifications = mutableListOf<Modification>()
    repeat(3) {
        val next = pass(current)
        verdicts += next.verdicts
        val firstSeq = (original.modifications + modifications).maxOfOrNull { it.seq } ?: 0
        modifications += next.modifications.mapIndexed { index, mod -> mod.copy(seq = firstSeq + index + 1) }
        if (next.draft.days == current.days) {
            val all = original.modifications + modifications
            return ValidationOutcome(current.copy(modifications = all), verdicts.distinct(), modifications)
        }
        previous = current
        current = next.draft
    }
    // Posle treceg prolaza blokovi koji su se tada jos menjali nemaju dokazanu fiksnu tacku.
    val failed = mutableListOf<ItemVerdict>()
    val fallback =
        current.days.mapIndexed { dayIndex, day ->
            val preceding =
                previous.days
                    .getOrNull(dayIndex)
                    ?.blocks
                    .orEmpty()
            val changedPositions =
                (preceding.map { it.position } + day.blocks.map { it.position })
                    .distinct()
                    .filter { position ->
                        preceding.firstOrNull { it.position == position } !=
                            day.blocks.firstOrNull { it.position == position }
                    }
            changedPositions.forEach { position ->
                failed +=
                    ItemVerdict(
                        ItemRef(day.date, day.weekIndex, position),
                        ValidatorVerdict.ASSESSMENT_REQUIRED,
                        ReasonCode.VALIDATOR_NO_SAFE_SOLUTION,
                    )
            }
            day.copy(
                blocks = day.blocks.filterNot { it.position in changedPositions },
            )
        }
    val seqStart = (original.modifications + modifications).maxOfOrNull { it.seq } ?: 0
    modifications +=
        failed.mapIndexed { index, verdict ->
            Modification(
                seq = seqStart + index + 1,
                stage = PipelineStage.VALIDATOR,
                reason = ReasonCode.VALIDATOR_NO_SAFE_SOLUTION,
                source = RuleRef(config.id, "validation.fixedPoint"),
                target = verdict.target,
                before = Dose(),
                after = null,
                scope = Scope.SESSION,
                requiresConfirmation = false,
                action = AdjustmentAction.REMOVE_BLOCK,
                changeSource = ChangeSource.SAFETY,
            )
        }
    val all = original.modifications + modifications
    return ValidationOutcome(
        current.copy(days = fallback, modifications = all),
        (verdicts + failed).distinct(),
        modifications,
    )
}
