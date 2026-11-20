package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.BLOCK_LABELS
import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.blocks.assertPositiveInt
import dev.trening.engine.blocks.descendingItem
import dev.trening.engine.blocks.jsonOf
import dev.trening.engine.blocks.rest
import dev.trening.engine.blocks.volumeQuery
import dev.trening.engine.blocks.withRest
import dev.trening.engine.formula.descendingCount
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DescendingMeta
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.MetaKeys

/** Silazne serije (Sistem 1.3, 4C): grade se odozdo, `meta.descending` cuva parametre. */
internal fun expandSilazne(
    env: ExpandEnv,
    spec: BlockSpec.Silazne,
): GeneratedBlock {
    val stepPct = spec.stepPct ?: DEFAULT_STEP_PCT
    val count = spec.sets ?: descendingCount(spec.to, spec.from, stepPct)
    assertPositiveInt("sets", count)
    val exercises = listOf(spec.item.exercise)
    val sets = env.mods.sets(count, volumeQuery(BlockKind.SILAZNE, exercises))
    val r = env.rest(spec.rest, exercises, pct = spec.from, sets = count)
    val result = env.descendingItem(spec.item, spec.from, spec.to, stepPct, sets)
    env.meta[MetaKeys.DESCENDING] = jsonOf(DescendingMeta.serializer(), result.descending)
    return withRest(env.block(BLOCK_LABELS[BlockKind.SILAZNE]).copy(sets = sets, items = listOf(result.item)), r)
}

/** Korak silaznih serija kad ga sablon ne zadaje (5%). */
internal const val DEFAULT_STEP_PCT: Double = 0.05
