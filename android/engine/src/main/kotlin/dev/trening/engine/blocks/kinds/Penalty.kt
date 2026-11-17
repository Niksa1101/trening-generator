package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.BLOCK_LABELS
import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.blocks.assertPositiveInt
import dev.trening.engine.blocks.descendingItem
import dev.trening.engine.blocks.draft
import dev.trening.engine.blocks.finalizeItem
import dev.trening.engine.blocks.jsonOf
import dev.trening.engine.blocks.rest
import dev.trening.engine.blocks.substitute
import dev.trening.engine.blocks.volumeQuery
import dev.trening.engine.blocks.withRest
import dev.trening.engine.formula.descendingCount
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DescendingMeta
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.PenaltyMeta

/** Silazne serije sa opcionom kaznenom stavkom posle secenja. */
internal fun expandPenalty(
    env: ExpandEnv,
    spec: BlockSpec.Penalty,
): GeneratedBlock {
    val stepPct = spec.stepPct ?: DEFAULT_STEP_PCT
    val count = spec.sets ?: descendingCount(spec.to, spec.from, stepPct)
    assertPositiveInt("sets", count)
    val exercises = listOf(spec.item.exercise, spec.penalty.exercise)
    val sets = env.mods.sets(count, volumeQuery(BlockKind.PENALTY, exercises))
    val r = env.rest(spec.rest, exercises, pct = spec.from, sets = count)
    val result = env.descendingItem(spec.item, spec.from, spec.to, stepPct, sets)
    val pen = finalizeItem(1, env.substitute(env.draft(spec.penalty)), env.maxes)
    env.meta[MetaKeys.DESCENDING] = jsonOf(DescendingMeta.serializer(), result.descending)
    env.meta[MetaKeys.PENALTY] = jsonOf(PenaltyMeta.serializer(), PenaltyMeta(1, "secenje"))
    val text =
        "Penalty set: kad presečeš seriju, odmah uradi kaznenu seriju i nastavi gde si stao. " +
            "Posle serije pauza bez rada."
    val items = listOf(result.item, pen.copy(note = pen.note ?: "kaznena serija, posle svakog sečenja"))
    return withRest(env.block(BLOCK_LABELS[BlockKind.PENALTY]).copy(sets = sets, text = text, items = items), r)
}
