package dev.trening.engine.readiness

import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.Dose
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PeakSource
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.Scope
import dev.trening.engine.model.decode
import dev.trening.engine.model.peak
import dev.trening.engine.model.setFormulas
import dev.trening.engine.model.with
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.validation.dosePositive
import dev.trening.engine.validation.roundedScheme
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.encodeToJsonElement
import kotlin.math.floor

private val omittedWhenYellow = setOf(BlockKind.HIIT, BlockKind.TEST, BlockKind.PENALTY, BlockKind.MYO)
private val outerSchemeKinds =
    setOf(
        BlockKind.EMOM,
        BlockKind.SILAZNE,
        BlockKind.TOP_BACKOFF,
        BlockKind.TALAS,
        BlockKind.PIRAMIDA_PUNA,
        BlockKind.PIRAMIDA_SILAZNA,
        BlockKind.LESTVICA,
    )

internal fun reduceDay(
    day: DraftDay,
    config: RuleConfig,
): PlanDraft {
    val rules = config.readiness
    val retain = 1.0 - (rules.yellowMultiReductionMinFraction + rules.yellowMultiReductionMaxFraction) / 2
    val changes = mutableListOf<Modification>()
    val blocks =
        day.blocks.mapNotNull { original ->
            val adjusted = reduceBlock(original, retain)
            if (adjusted == original) return@mapNotNull original

            fun change(
                action: AdjustmentAction,
                before: Dose,
                after: Dose?,
                item: GeneratedItem? = null,
            ) {
                changes +=
                    Modification(
                        seq = changes.size + 1,
                        stage = PipelineStage.READINESS,
                        reason = ReasonCode.READINESS_YELLOW_MULTI,
                        source = RuleRef(config.id, "readiness.yellowMulti"),
                        target =
                            ItemRef(
                                day.date,
                                day.weekIndex,
                                original.position,
                                item?.position,
                                exercise = item?.exerciseCode,
                            ),
                        before = before,
                        after = after,
                        scope = Scope.SESSION,
                        requiresConfirmation = false,
                        action = action,
                        args = after?.sets?.let { mapOf("sets" to it.toString()) }.orEmpty(),
                    )
            }
            when {
                adjusted == null -> change(AdjustmentAction.REMOVE_BLOCK, original.dose(), null)
                adjusted.sets != original.sets ->
                    change(AdjustmentAction.REDUCE_SETS, original.dose(), adjusted.dose())
                else ->
                    for ((before, after) in original.items.zip(adjusted.items)) {
                        if (before != after) {
                            change(AdjustmentAction.REDUCE_REPS, before.dose(), after.dose(), before)
                        }
                    }
            }
            adjusted
        }
    return PlanDraft(listOf(day.copy(blocks = blocks)), changes)
}

private fun reduceBlock(
    block: GeneratedBlock,
    retain: Double,
): GeneratedBlock? {
    if (block.kind in omittedWhenYellow || block.meta.peak?.source == PeakSource.TO_FAILURE ||
        block.meta.setFormulas
            .orEmpty()
            .values
            .any { formulas -> formulas.any { it.pct >= 1 } } ||
        block.items.any { it.targetRir == 0 || it.note == "MAX" || (it.pct ?: 0.0) >= 1 }
    ) {
        return null
    }
    if (block.items.isEmpty() || block.items.all { it.role == ItemRole.REHAB }) return block
    if (block.items.all { it.role == ItemRole.ACCESSORY || it.role == ItemRole.OPTIONAL }) return null
    val sets = block.sets ?: 1
    if (sets < 1) return null
    if (sets == 1) {
        val reduced =
            block.items.map { item ->
                val reps = item.reps?.let { reduce(it, retain) }
                val base = item.baseValue
                val pct = item.pct
                item.copy(
                    reps = reps,
                    pct =
                        if (reps != null && base != null && base > 0 &&
                            pct != null
                        ) {
                            minOf(pct, reps.toDouble() / base)
                        } else {
                            pct
                        },
                    durationSec = item.durationSec?.let { reduce(it, retain) },
                    repsScheme =
                        item.repsScheme?.let { schema ->
                            if (block.meta.peak != null) {
                                roundedScheme(item, block, reduce(schema.maxOrNull() ?: 0, retain))
                            } else {
                                schema.map { reduce(it, retain) }
                            }
                        },
                )
            }
        return block.copy(items = reduced).takeIf { reduced.all(::dosePositive) }
    }

    val reducedSets = reduce(sets, retain)
    if (reducedSets == 0) return null
    val candidate = block.copy(sets = reducedSets)
    val items =
        block.items.map { item ->
            if (item.repsScheme != null && block.kind in outerSchemeKinds) {
                item.copy(repsScheme = roundedScheme(item, candidate, Int.MAX_VALUE).take(reducedSets))
            } else {
                item
            }
        }
    if (!items.all(::dosePositive)) return null
    val count = if (block.kind in outerSchemeKinds) items.minOf { it.repsScheme?.size ?: reducedSets } else reducedSets
    val label =
        if (block.kind == BlockKind.EMOM && block.label == "EMOM ${block.emomIntervalSec}s × $sets") {
            "EMOM ${block.emomIntervalSec}s × $count"
        } else {
            block.label
        }
    return candidate.copy(sets = count, items = items, label = label).trimRoundMetadata(count)
}

private fun GeneratedBlock.trimRoundMetadata(count: Int): GeneratedBlock {
    var updated = meta
    (meta[MetaKeys.ROUND_OFFSETS] as? JsonArray)?.let {
        updated = updated.with(MetaKeys.ROUND_OFFSETS, JsonArray(it.take(count)))
    }
    val groups = meta.decode<List<Int>>(MetaKeys.GROUPS)
    if (groups != null) {
        var remaining = count
        val adjustedGroups =
            groups.mapNotNull { group ->
                minOf(group, remaining).takeIf { it > 0 }?.also { remaining -= it }
            }
        updated = updated.with(MetaKeys.GROUPS, EngineJson.encodeToJsonElement(adjustedGroups))
        for (key in listOf(MetaKeys.GROUP_REST_SEC, MetaKeys.REST_EXTRA_SEC)) {
            (meta[key] as? JsonArray)?.let {
                updated = updated.with(key, JsonArray(it.take(adjustedGroups.size)))
            }
        }
    }
    return copy(meta = updated)
}

private fun reduce(
    units: Int,
    retain: Double,
): Int = floor(units * retain).toInt()

private fun GeneratedBlock.dose(): Dose = Dose(sets = sets, restSec = restSec)

private fun GeneratedItem.dose(): Dose =
    Dose(reps = reps, repsScheme = repsScheme, durationSec = durationSec, pct = pct, exercise = exerciseCode)
