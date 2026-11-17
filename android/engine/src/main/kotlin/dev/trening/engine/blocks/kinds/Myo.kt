package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.BLOCK_LABELS
import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.blocks.draft
import dev.trening.engine.blocks.finalizeItem
import dev.trening.engine.blocks.invalidSpec
import dev.trening.engine.blocks.jsonInts
import dev.trening.engine.blocks.putSetFormulas
import dev.trening.engine.blocks.rest
import dev.trening.engine.blocks.substitute
import dev.trening.engine.blocks.toFormula
import dev.trening.engine.blocks.volumeQuery
import dev.trening.engine.blocks.withRest
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.RestSpec

/** Myo setovi (Sistem 4G): serija `a + b + c` je jedna serija, rep (`tail`) ide u `meta.myoTail` i belesku. */
internal fun expandMyo(
    env: ExpandEnv,
    spec: BlockSpec.Myo,
): GeneratedBlock {
    if (spec.pcts.isEmpty()) throw invalidSpec("Myo bez procenata")
    val exercise = spec.item.exercise
    val n = env.mods.sets(spec.pcts.size, volumeQuery(BlockKind.MYO, listOf(exercise)))
    val r = env.rest(spec.rest ?: RestSpec.Auto, listOf(exercise), pct = spec.pcts.max(), sets = spec.pcts.size)
    val finals =
        spec.pcts.take(n).map { p ->
            finalizeItem(0, env.substitute(env.draft(spec.item.copy(pct = p, max = null))), env.maxes)
        }
    env.meta[MetaKeys.MYO_TAIL] = jsonInts(spec.tail)
    env.meta.putSetFormulas(mapOf("0" to finals.map(::toFormula)))
    val tail = if (spec.tail.isNotEmpty()) spec.tail.joinToString("") { "+$it" } else null
    val first = finals.first()
    val item =
        first.copy(
            reps = null,
            repsScheme = finals.map { it.reps ?: 0 },
            note = first.note ?: tail?.let { "$it (10–15s između delova)" },
        )
    return withRest(env.block(BLOCK_LABELS[BlockKind.MYO]).copy(sets = n, items = listOf(item)), r)
}
