package dev.trening.engine.validation

import dev.trening.engine.catalog.getExercise
import dev.trening.engine.formula.ceilSafe
import dev.trening.engine.formula.normalize
import dev.trening.engine.formula.pyramidScheme
import dev.trening.engine.injury.Restriction
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.PyramidKind
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.SetFormula
import dev.trening.engine.model.descending
import dev.trening.engine.model.outerSets
import dev.trening.engine.model.peak
import dev.trening.engine.model.schemeUsesSets
import kotlin.math.floor

/** Plafoni jedne stavke. Referentna tolerisana doza je dodatni plafon, nikad minimum. */
internal data class ItemLimits(
    val pct: Double?,
    val repsPerSet: Int?,
    val totalPerSession: Int?,
)

internal fun itemLimits(
    item: GeneratedItem,
    constraints: SafetyConstraints,
): ItemLimits {
    val exercise = getExercise(item.exerciseCode)
    val phasePcts =
        listOfNotNull(
            if (exercise.pattern == Pattern.VUCA) constraints.phaseCaps.pullPct else null,
            if (exercise.pattern == Pattern.POTISAK) constraints.phaseCaps.pushPct else null,
            if (exercise.family == ExerciseFamily.PROPADANJE || exercise.family == ExerciseFamily.P_PREVEZBA) {
                constraints.phaseCaps.dipsPct
            } else {
                null
            },
        )
    val restrictions = constraints.restrictions.filter { it.matches(item) }
    val tolerated = constraints.tolerated.filter { it.exercise == item.exerciseCode }
    val perSet =
        (
            restrictions.filter { it.kind == RestrictionKind.LIMIT_REPS_PER_SET }.mapNotNull { it.limit } +
                tolerated.mapNotNull { it.repsPerSet }
        ).minOrNull()
    val total =
        (
            restrictions.filter { it.kind == RestrictionKind.LIMIT_TOTAL_PER_SESSION }.mapNotNull { it.limit } +
                tolerated.mapNotNull { it.totalPerSession }
        ).minOrNull()
    return ItemLimits(phasePcts.minOrNull(), perSet?.coerceAtLeast(0), total?.coerceAtLeast(0))
}

private fun Restriction.matches(item: GeneratedItem): Boolean {
    val def = getExercise(item.exerciseCode)
    return (exercise == null || exercise == item.exerciseCode) &&
        (family == null || family == def.family) &&
        (pattern == null || pattern == def.pattern)
}

internal fun setsCap(
    original: GeneratedBlock,
    constraints: SafetyConstraints,
): Int? {
    val sets = original.sets ?: return null
    val factors =
        original.items.mapNotNull { item ->
            when (getExercise(item.exerciseCode).pattern) {
                Pattern.VUCA -> constraints.phaseCaps.pullVolumeFactor
                Pattern.POTISAK -> constraints.phaseCaps.pushVolumeFactor
                else -> null
            }
        }
    // Odnos faktora faza (0.6 / 0.8 = 0.7499999999999999) ne sme da pojede celu seriju.
    return factors.minOrNull()?.let { floor(normalize(sets * it)).toInt().coerceAtLeast(0) }
}

internal fun maxReps(
    item: GeneratedItem,
    limits: ItemLimits,
    totalRemaining: Int?,
    block: GeneratedBlock,
): Int? {
    val sets = block.outerSets(item)
    val counts = if (item.repsScheme != null && !block.kind.schemeUsesSets) sets * item.repsScheme.size else sets
    val caps =
        listOfNotNull(
            limits.repsPerSet,
            limits.pct?.let { p -> item.baseValue?.let { floor(p * it).toInt().coerceAtLeast(0) } },
            block.meta.descending?.capReps,
            totalRemaining?.let { it.coerceAtLeast(0) / counts.coerceAtLeast(1) },
        )
    return caps.minOrNull()
}

/** Keep the generator's rounding for each planned formula and floor independent safety ceilings. */
internal fun roundFormulaScheme(
    scheme: List<Int>,
    formulas: List<SetFormula>,
    limits: ItemLimits,
    totalRemaining: Int?,
): List<Int> {
    var available = totalRemaining ?: Int.MAX_VALUE
    if (available < scheme.size) return emptyList()
    return scheme.mapIndexed { index, original ->
        val formula = formulas[index]
        val planned = ceilSafe(formula.pct * formula.baseValue)
        val phaseCap = limits.pct?.let { floor(it * formula.baseValue).toInt() } ?: Int.MAX_VALUE
        val sessionCap = available - (scheme.lastIndex - index)
        minOf(original, planned, phaseCap, limits.repsPerSet ?: Int.MAX_VALUE, sessionCap).also { available -= it }
    }
}

/** Šema piramide se gradi iz manjeg vrha; poređenje sa starom šemom sprečava rast pojedinačnog stepenika. */
internal fun roundedScheme(
    item: GeneratedItem,
    block: GeneratedBlock,
    cap: Int,
): List<Int> {
    val original = item.repsScheme ?: return emptyList()
    val shape =
        when (block.kind) {
            BlockKind.PIRAMIDA_SILAZNA -> PyramidKind.SILAZNA
            BlockKind.PIRAMIDA_PUNA -> PyramidKind.PUNA
            BlockKind.LESTVICA -> PyramidKind.LESTVICA
            BlockKind.JR, BlockKind.LADDER -> block.meta.peak?.shape ?: PyramidKind.LESTVICA
            else -> null
        }
    if (shape == null) {
        val clamped =
            original
                .take(
                    if (block.kind.schemeUsesSets) block.outerSets(item) else original.size,
                ).map { it.coerceAtMost(cap) }
        return if (block.kind in DESCENDING_KINDS) clamped.runningReduce(::minOf) else clamped
    }
    val oldPeak = original.maxOrNull() ?: return emptyList()
    val step =
        block.meta.peak
            ?.step
            ?.takeIf { it == 2 } ?: 1
    var peak = cap.coerceAtMost(oldPeak) / step * step
    while (peak > 0) {
        val rebuilt = pyramidScheme(peak, shape, step, block.meta.peak?.repeatPeak == true)
        if (!block.kind.schemeUsesSets || rebuilt.size <= (block.sets ?: rebuilt.size)) {
            return rebuilt.zip(original) { new, old -> minOf(new, old) }
        }
        peak -= step
    }
    return emptyList()
}

internal val DESCENDING_KINDS = setOf(BlockKind.SILAZNE, BlockKind.TH_BH, BlockKind.PENALTY)
internal val PYRAMID_KINDS =
    setOf(BlockKind.PIRAMIDA_SILAZNA, BlockKind.PIRAMIDA_PUNA, BlockKind.LESTVICA, BlockKind.JR, BlockKind.LADDER)

internal fun dosePositive(item: GeneratedItem): Boolean =
    listOf(item.reps != null, item.repsScheme != null, item.durationSec != null).count { it } == 1 &&
        (item.reps?.let { it > 0 } ?: true) &&
        (item.repsScheme?.let { it.isNotEmpty() && it.all { n -> n > 0 } } ?: true) &&
        (item.durationSec?.let { it > 0 } ?: true) &&
        (item.loadG?.let { it >= 0 } ?: true) &&
        (item.supportHeightCm?.let { it >= 0 } ?: true)
