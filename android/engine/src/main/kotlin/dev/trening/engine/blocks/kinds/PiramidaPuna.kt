package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.PyramidKind

/** Puna piramida: 1 ... vrh ... 1 (Sistem 4D). */
internal fun expandPiramidaPuna(
    env: ExpandEnv,
    spec: BlockSpec.PiramidaPuna,
): GeneratedBlock = env.expandPyramid(BlockKind.PIRAMIDA_PUNA, PyramidKind.PUNA, 1, spec.peak, spec.items, spec.rest)
