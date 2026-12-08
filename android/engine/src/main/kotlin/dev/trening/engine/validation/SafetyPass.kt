package dev.trening.engine.validation

import dev.trening.engine.catalog.getExercise
import dev.trening.engine.elbow.isDipsFlow
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.Dose
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.Modification
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.Scope
import dev.trening.engine.model.descending
import dev.trening.engine.model.fromCode
import dev.trening.engine.model.outerSets
import dev.trening.engine.model.repetitions
import dev.trening.engine.model.schemeUsesSets
import dev.trening.engine.model.setFormulas
import dev.trening.engine.model.stringOrNull
import dev.trening.engine.model.syncSchemeMeta
import dev.trening.engine.model.with
import dev.trening.engine.rules.RuleConfig
import kotlinx.serialization.json.encodeToJsonElement
import kotlin.math.ceil

/** Jedan prolaz validatora. Polazni nacrt ostaje osnova za faktore volumena/pauze. */
internal fun safetyPass(
    current: PlanDraft,
    original: PlanDraft,
    config: RuleConfig,
    constraintsForDay: (DraftDay) -> SafetyConstraints,
): ValidationPass {
    val changes = mutableListOf<Modification>()
    val verdicts = mutableListOf<ItemVerdict>()
    val pullDaysByWeek = mutableMapOf<Int, Int>()
    val days =
        current.days.mapIndexed { dayIndex, day ->
            val constraints = constraintsForDay(day)
            val unequipped =
                constraints.restrictions
                    .filter {
                        it.kind == RestrictionKind.FORBID_EXERCISE && it.reason == ReasonCode.EQUIPMENT_CHANGE
                    }.map { it.exercise }
                    .toSet()
            val baseline = original.days.getOrNull(dayIndex) ?: day
            val consumed = mutableMapOf<dev.trening.engine.model.ExerciseCode, Int>()
            val pullDayOverCap =
                constraints.phaseCaps.maxPullDays?.let { (pullDaysByWeek[day.weekIndex] ?: 0) >= it } ?: false
            val updated =
                day.copy(
                    blocks =
                        day.blocks.mapNotNull { block ->
                            val sourceBlock = baseline.blocks.firstOrNull { it.position == block.position } ?: block
                            val blockRef = ref(day, block)

                            fun omit(
                                reason: ReasonCode,
                                verdict: ValidatorVerdict = ValidatorVerdict.SKIP,
                            ): GeneratedBlock? {
                                changes +=
                                    change(
                                        config,
                                        blockRef,
                                        reason,
                                        AdjustmentAction.REMOVE_BLOCK,
                                        blockDose(block),
                                        null,
                                    )
                                verdicts += ItemVerdict(blockRef, verdict, reason)
                                return null
                            }

                            if ((constraints.hardStop && constraints.actions.isEmpty()) ||
                                SafetyAction.STOP_SESSION in constraints.actions ||
                                SafetyAction.URGENT_CARE in constraints.actions ||
                                block.kind in constraints.forbiddenBlockKinds
                            ) {
                                return@mapNotNull omit(ReasonCode.VALIDATOR_FORBIDDEN_IN_HIDDEN_BLOCK)
                            }
                            if (block.items.isEmpty()) {
                                val exercise =
                                    block.meta
                                        .stringOrNull(
                                            MetaKeys.EXERCISE_CODE,
                                        )?.let { fromCode<ExerciseCode>(it) }
                                return@mapNotNull if (exercise in
                                    unequipped
                                ) {
                                    omit(ReasonCode.EQUIPMENT_CHANGE)
                                } else {
                                    block
                                }
                            }
                            val forbidden =
                                block.items.filter {
                                    constraints.forbids(it.exerciseCode, block.kind) ||
                                        (pullDayOverCap && getExercise(it.exerciseCode).pattern == Pattern.VUCA)
                                }
                            if (forbidden.isNotEmpty() && block.kind == BlockKind.KOMPLEKS) {
                                val reason =
                                    if (forbidden.any { it.exerciseCode in unequipped }) {
                                        ReasonCode.EQUIPMENT_CHANGE
                                    } else {
                                        ReasonCode.VALIDATOR_FORBIDDEN_IN_HIDDEN_BLOCK
                                    }
                                return@mapNotNull omit(reason)
                            }
                            val kept =
                                block.items.filterNot { item ->
                                    if (item !in forbidden) {
                                        false
                                    } else {
                                        val target = ref(day, block, item)
                                        val reason =
                                            if (item.exerciseCode in unequipped) {
                                                ReasonCode.EQUIPMENT_CHANGE
                                            } else {
                                                ReasonCode.VALIDATOR_FORBIDDEN_IN_HIDDEN_BLOCK
                                            }
                                        changes +=
                                            change(
                                                config,
                                                target,
                                                reason,
                                                AdjustmentAction.REMOVE_ITEM,
                                                itemDose(item, block),
                                                null,
                                            )
                                        verdicts +=
                                            ItemVerdict(
                                                target,
                                                ValidatorVerdict.SKIP,
                                                reason,
                                            )
                                        true
                                    }
                                }
                            if (kept.isEmpty()) return@mapNotNull omit(ReasonCode.VALIDATOR_FORBIDDEN_IN_HIDDEN_BLOCK)

                            val capSets = setsCap(sourceBlock, constraints)
                            val sets = capSets?.let { minOf(block.sets ?: it, it) } ?: block.sets
                            if (sets != null && sets <= 0) return@mapNotNull omit(ReasonCode.DOSE_ZERO_OMITTED)
                            var result = block.copy(sets = sets, items = kept)
                            if (sets != block.sets) {
                                changes +=
                                    change(
                                        config,
                                        blockRef,
                                        ReasonCode.VALIDATOR_CAP_EXCEEDED,
                                        AdjustmentAction.REDUCE_SETS,
                                        blockDose(block),
                                        blockDose(result),
                                    )
                            }

                            val factor =
                                constraints.phaseCaps.restFactor
                                    ?.takeIf { elbowRestApplies(sourceBlock) }
                                    ?.coerceAtLeast(1.0) ?: 1.0
                            val restTarget = sourceBlock.restSec?.let { ceil(it * factor).toInt() }
                            val perRepTarget = sourceBlock.restPerRepSec?.let { ceil(it * factor).toInt() }
                            val emomTarget =
                                if (block.kind == BlockKind.EMOM) {
                                    maxOf(
                                        ceil((sourceBlock.emomIntervalSec ?: 0) * factor).toInt(),
                                        constraints.phaseCaps.minEmomIntervalSec ?: 0,
                                        if (constraints.elbowPhase?.name in setOf("L0", "L1", "L2")) 60 else 0,
                                    )
                                } else {
                                    null
                                }
                            result =
                                result.copy(
                                    restSec = restTarget?.let { maxOf(block.restSec ?: 0, it) } ?: block.restSec,
                                    restPerRepSec =
                                        perRepTarget?.let {
                                            maxOf(
                                                block.restPerRepSec ?: 0,
                                                it,
                                            )
                                        } ?: block.restPerRepSec,
                                    emomIntervalSec =
                                        emomTarget?.let { maxOf(block.emomIntervalSec ?: 0, it) }
                                            ?: block.emomIntervalSec,
                                )
                            if (result.restSec != block.restSec || result.restPerRepSec != block.restPerRepSec ||
                                result.emomIntervalSec != block.emomIntervalSec
                            ) {
                                changes +=
                                    change(
                                        config,
                                        blockRef,
                                        ReasonCode.VALIDATOR_CAP_EXCEEDED,
                                        AdjustmentAction.EXTEND_REST,
                                        blockDose(block),
                                        blockDose(result),
                                    )
                            }

                            val adjusted = mutableListOf<GeneratedItem>()
                            val formulas = result.meta.setFormulas.orEmpty()
                            val adjustedFormulas = formulas.toMutableMap()
                            for (item in kept) {
                                val target = ref(day, block, item)
                                val limits = itemLimits(item, constraints)
                                val remaining = limits.totalPerSession?.minus(consumed[item.exerciseCode] ?: 0)
                                if (limits.pct != null && item.pct != null && item.baseValue == null) {
                                    if (block.kind == BlockKind.KOMPLEKS) {
                                        return@mapNotNull omit(
                                            ReasonCode.VALIDATOR_NO_SAFE_SOLUTION,
                                            ValidatorVerdict.ASSESSMENT_REQUIRED,
                                        )
                                    }
                                    changes +=
                                        change(
                                            config,
                                            target,
                                            ReasonCode.VALIDATOR_NO_SAFE_SOLUTION,
                                            AdjustmentAction.REMOVE_ITEM,
                                            itemDose(item, result),
                                            null,
                                        )
                                    verdicts +=
                                        ItemVerdict(
                                            target,
                                            ValidatorVerdict.ASSESSMENT_REQUIRED,
                                            ReasonCode.VALIDATOR_NO_SAFE_SOLUTION,
                                        )
                                    continue
                                }
                                val pct = listOfNotNull(item.pct, limits.pct).minOrNull()?.takeIf { item.pct != null }
                                val bounded = item.copy(pct = pct)
                                val effectivePct =
                                    if (item.repsScheme != null &&
                                        result.meta.descending != null
                                    ) {
                                        limits.pct
                                    } else {
                                        pct ?: limits.pct
                                    }
                                val cap = maxReps(bounded, limits.copy(pct = effectivePct), remaining, result)
                                val reps = item.reps?.let { if (cap != null) minOf(it, cap) else it }
                                val itemFormulas = formulas[item.position.toString()].orEmpty()
                                val scheme =
                                    item.repsScheme?.let { original ->
                                        if (result.kind !in PYRAMID_KINDS && result.kind.schemeUsesSets &&
                                            itemFormulas.size >= result.outerSets(item)
                                        ) {
                                            roundFormulaScheme(
                                                original.take(result.outerSets(item)),
                                                itemFormulas,
                                                limits,
                                                remaining,
                                            )
                                        } else {
                                            roundedScheme(item, result, cap ?: Int.MAX_VALUE)
                                        }
                                    }
                                val candidate = bounded.copy(reps = reps, repsScheme = scheme)
                                if (!dosePositive(candidate) || (remaining != null && remaining <= 0)) {
                                    if (block.kind ==
                                        BlockKind.KOMPLEKS
                                    ) {
                                        return@mapNotNull omit(ReasonCode.DOSE_ZERO_OMITTED)
                                    }
                                    changes +=
                                        change(
                                            config,
                                            target,
                                            ReasonCode.DOSE_ZERO_OMITTED,
                                            AdjustmentAction.REMOVE_ITEM,
                                            itemDose(item, result),
                                            null,
                                        )
                                    verdicts += ItemVerdict(target, ValidatorVerdict.SKIP, ReasonCode.DOSE_ZERO_OMITTED)
                                    continue
                                }
                                if (bounded.pct != item.pct) {
                                    changes +=
                                        change(
                                            config,
                                            target,
                                            ReasonCode.VALIDATOR_CAP_EXCEEDED,
                                            AdjustmentAction.REDUCE_PCT,
                                            itemDose(item, result),
                                            itemDose(bounded, result),
                                        )
                                }
                                if (candidate.reps != bounded.reps || candidate.repsScheme != bounded.repsScheme) {
                                    changes +=
                                        change(
                                            config,
                                            target,
                                            ReasonCode.ROUNDING_CAP,
                                            AdjustmentAction.REDUCE_REPS,
                                            itemDose(bounded, result),
                                            itemDose(candidate, result),
                                        )
                                }
                                consumed[item.exerciseCode] =
                                    (consumed[item.exerciseCode] ?: 0) + result.repetitions(candidate)
                                if (scheme != null && itemFormulas.isNotEmpty()) {
                                    val key = item.position.toString()
                                    adjustedFormulas[key] =
                                        itemFormulas.map { formula ->
                                            formula.copy(pct = minOf(formula.pct, limits.pct ?: formula.pct))
                                        }
                                }
                                adjusted += candidate
                            }
                            if (adjusted.isEmpty()) return@mapNotNull omit(ReasonCode.DOSE_ZERO_OMITTED)
                            result = result.copy(items = adjusted)
                            // A scheme occupying all sets must keep its metadata and set count in sync.
                            val schemeItem = adjusted.firstOrNull { it.repsScheme != null }
                            if (schemeItem != null && result.kind.schemeUsesSets) {
                                val n = schemeItem.repsScheme?.size ?: 0
                                val resized = result.copy(sets = minOf(result.sets ?: n, n))
                                if (resized.sets != result.sets) {
                                    changes +=
                                        change(
                                            config,
                                            blockRef,
                                            ReasonCode.ROUNDING_CAP,
                                            AdjustmentAction.REDUCE_SETS,
                                            blockDose(result),
                                            blockDose(resized),
                                        )
                                }
                                result = resized
                            }
                            if (formulas.isNotEmpty()) {
                                result =
                                    result.copy(
                                        meta =
                                            result.meta.with(
                                                MetaKeys.SET_FORMULAS,
                                                EngineJson.encodeToJsonElement(adjustedFormulas),
                                            ),
                                    )
                            }
                            result = result.syncSchemeMeta(block)
                            result
                        },
                )
            if (updated.blocks.any { block ->
                    block.items.any { getExercise(it.exerciseCode).pattern == Pattern.VUCA }
                }
            ) {
                pullDaysByWeek[day.weekIndex] = (pullDaysByWeek[day.weekIndex] ?: 0) + 1
            }
            updated
        }
    return ValidationPass(current.copy(days = days), verdicts, changes)
}

/** Faktor pauze lakta vazi za vucu, potisak i samostalne P blokove (kao `elbowRestFactor`); noge i core ne. */
private fun elbowRestApplies(block: GeneratedBlock): Boolean =
    block.items.all { isDipsFlow(it.exerciseCode, it.substitutedFrom) } ||
        block.items.any { getExercise(it.exerciseCode).pattern in ELBOW_PATTERNS }

private val ELBOW_PATTERNS = setOf(Pattern.VUCA, Pattern.POTISAK)

private fun ref(
    day: DraftDay,
    block: GeneratedBlock,
    item: GeneratedItem? = null,
) = ItemRef(day.date, day.weekIndex, block.position, item?.position, exercise = item?.exerciseCode)

private fun blockDose(block: GeneratedBlock) = Dose(sets = block.sets, restSec = block.restSec)

private fun itemDose(
    item: GeneratedItem,
    block: GeneratedBlock,
) = Dose(
    sets = block.sets,
    reps = item.reps,
    repsScheme = item.repsScheme,
    durationSec = item.durationSec,
    pct = item.pct,
    restSec = block.restSec,
    loadG = item.loadG,
    exercise = item.exerciseCode,
    supportHeightCm = item.supportHeightCm,
)

private fun change(
    config: RuleConfig,
    target: ItemRef,
    reason: ReasonCode,
    action: AdjustmentAction,
    before: Dose?,
    after: Dose?,
) = Modification(
    seq = 0,
    stage = if (reason == ReasonCode.ROUNDING_CAP) PipelineStage.ROUNDING else PipelineStage.VALIDATOR,
    reason = reason,
    source = RuleRef(config.id, "validation.${reason.code}"),
    target = target,
    before = before,
    after = after,
    scope = Scope.SESSION,
    requiresConfirmation = false,
    action = action,
    changeSource = ChangeSource.SAFETY,
)
