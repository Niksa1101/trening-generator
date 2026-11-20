package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.PeakSpec
import dev.trening.engine.model.PyramidKind

/** Lestvica 1 ... vrh (korak 1 ili 2), ili "do otkaza" (Sistem 4D). */
internal fun expandLestvica(
    env: ExpandEnv,
    spec: BlockSpec.Lestvica,
): GeneratedBlock {
    val target = spec.target
    return if (target is PeakSpec) {
        env.expandPyramid(BlockKind.LESTVICA, PyramidKind.LESTVICA, spec.step ?: 1, target, spec.items, spec.rest)
    } else {
        env.expandLadderToFailure(spec.items, spec.rest)
    }
}
