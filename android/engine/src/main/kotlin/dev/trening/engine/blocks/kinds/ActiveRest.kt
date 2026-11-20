package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.BLOCK_LABELS
import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.blocks.draft
import dev.trening.engine.blocks.emptyItem
import dev.trening.engine.blocks.rest
import dev.trening.engine.blocks.substitute
import dev.trening.engine.blocks.withRest
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.RestSpec

/** Lagana aktivnost u pauzi; sema je zadata brojevima, bez procentne formule. */
internal fun expandActiveRest(
    env: ExpandEnv,
    spec: BlockSpec.ActiveRest,
): GeneratedBlock {
    val items =
        if (spec.exercise != null && !spec.scheme.isNullOrEmpty()) {
            val d = env.substitute(env.draft(ItemSpec(exercise = spec.exercise), allowNoDose = true))
            listOf(emptyItem(0, d, env.maxes).copy(repsScheme = spec.scheme.toList()))
        } else {
            emptyList()
        }
    val r = env.rest(RestSpec.ActiveRest(sec = spec.windowSec), spec.exercise?.let(::listOf) ?: emptyList())
    return withRest(env.block(BLOCK_LABELS[BlockKind.ACTIVE_REST]).copy(text = spec.text, items = items), r)
}
