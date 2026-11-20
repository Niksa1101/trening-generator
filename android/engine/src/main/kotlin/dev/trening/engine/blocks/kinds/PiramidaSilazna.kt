package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.PyramidKind

/** Silazna piramida: vrh ... 1 (Sistem 4D). */
internal fun expandPiramidaSilazna(
    env: ExpandEnv,
    spec: BlockSpec.PiramidaSilazna,
): GeneratedBlock =
    env.expandPyramid(BlockKind.PIRAMIDA_SILAZNA, PyramidKind.SILAZNA, 1, spec.peak, spec.items, spec.rest)
