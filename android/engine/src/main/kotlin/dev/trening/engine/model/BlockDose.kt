package dev.trening.engine.model

import dev.trening.engine.formula.ceilSafe
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.encodeToJsonElement
import kotlin.math.floor

/** The generator's execution model determines what a scheme entry represents. */
internal val BlockKind.schemeUsesSets: Boolean
    get() =
        when (this) {
            BlockKind.SILAZNE, BlockKind.PENALTY, BlockKind.PIRAMIDA_SILAZNA, BlockKind.PIRAMIDA_PUNA,
            BlockKind.LESTVICA, BlockKind.TALAS, BlockKind.TOP_BACKOFF, BlockKind.EMOM, BlockKind.MYO,
            -> true
            // TH/BH, JR and ladder repeat the entire scheme. Active rest prescribes a sequence per rest window.
            else -> false
        }

internal fun GeneratedBlock.outerSets(item: GeneratedItem): Int {
    val schemeSets = item.repsScheme?.size?.takeIf { kind.schemeUsesSets }
    val sets = (this.sets ?: schemeSets ?: 1).coerceAtLeast(0)
    return minOf(sets, schemeSets ?: sets)
}

internal fun GeneratedBlock.repetitions(
    item: GeneratedItem,
    sets: Int = outerSets(item),
): Int =
    when {
        item.repsScheme != null && kind.schemeUsesSets -> item.repsScheme.take(sets).sum()
        item.repsScheme != null -> item.repsScheme.sum() * sets
        else -> (item.reps ?: 0) * sets
    }

internal fun GeneratedBlock.duration(
    item: GeneratedItem,
    sets: Int = outerSets(item),
): Int = (item.durationSec ?: 0) * sets

internal fun GeneratedBlock.trimScheme(
    item: GeneratedItem,
    sets: Int,
): GeneratedItem =
    if (kind.schemeUsesSets && item.repsScheme != null) {
        item.copy(repsScheme = item.repsScheme.take(sets))
    } else {
        item
    }

/** Keep metadata indexed by sets and items aligned with the prescribed work. */
internal fun GeneratedBlock.syncSchemeMeta(before: GeneratedBlock): GeneratedBlock {
    var meta = meta
    val scheme = items.firstOrNull { it.repsScheme != null }?.repsScheme
    if (!scheme.isNullOrEmpty()) {
        meta.peak?.let { old ->
            meta = meta.with(MetaKeys.PEAK, EngineJson.encodeToJsonElement(old.copy(value = scheme.max())))
        }
    }
    meta.setFormulas?.let { formulas ->
        val remaining =
            items
                .associate { item ->
                    val key = item.position.toString()
                    key to
                        formulas[key].orEmpty().zip(item.repsScheme.orEmpty()) { formula, reps ->
                            if (formula.baseValue > 0 && reps < ceilSafe(formula.pct * formula.baseValue)) {
                                val actualPct = floor(reps.toDouble() / formula.baseValue * 1_000_000) / 1_000_000
                                formula.copy(pct = minOf(formula.pct, actualPct))
                            } else {
                                formula
                            }
                        }
                }.filterValues { it.isNotEmpty() }
        meta = meta.with(MetaKeys.SET_FORMULAS, EngineJson.encodeToJsonElement(remaining))
    }
    val count = sets ?: return copy(meta = meta)
    meta.decode<List<Double>>(MetaKeys.ROUND_OFFSETS)?.let {
        meta = meta.with(MetaKeys.ROUND_OFFSETS, EngineJson.encodeToJsonElement(it.take(count)))
    }
    if (kind == BlockKind.TALAS) {
        val groups = meta.decode<List<Int>>(MetaKeys.GROUPS).orEmpty()
        if (groups.isNotEmpty()) {
            val groupRests = meta.decode<List<Int>>(MetaKeys.GROUP_REST_SEC).orEmpty()
            val reference =
                before.items
                    .firstOrNull { it.repsScheme != null }
                    ?.repsScheme
                    .orEmpty()
            var start = 0
            val reducedGroups = mutableListOf<Int>()
            val rests = mutableListOf<Int>()
            for ((index, group) in groups.withIndex()) {
                if (start >= count) break
                val size = minOf(group, count - start)
                reducedGroups += size
                if (index < groupRests.size) {
                    val oldReps = reference.getOrElse(start) { 0 }
                    val extra = groupRests[index] - oldReps * (before.restPerRepSec ?: 0)
                    val reps = scheme?.getOrNull(start) ?: 0
                    rests += (reps * (restPerRepSec ?: 0) + extra).coerceAtLeast(0)
                }
                start += size
            }
            meta = meta.with(MetaKeys.GROUPS, EngineJson.encodeToJsonElement(reducedGroups))
            (meta[MetaKeys.REST_EXTRA_SEC] as? JsonArray)?.let {
                meta = meta.with(MetaKeys.REST_EXTRA_SEC, JsonArray(it.take(reducedGroups.size)))
            }
            if (groupRests.isNotEmpty()) {
                meta = meta.with(MetaKeys.GROUP_REST_SEC, EngineJson.encodeToJsonElement(rests))
            }
        }
    }
    val interval = emomIntervalSec
    val label =
        if (kind == BlockKind.EMOM && interval != null &&
            before.label == "EMOM ${before.emomIntervalSec}s × ${before.sets}"
        ) {
            "EMOM ${interval}s × $count"
        } else {
            label
        }
    return copy(meta = meta, label = label)
}
