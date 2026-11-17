package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock

/** Penalty serije (D69-engine); koristi `descendingItem` iz SchemeSupport.kt. Popunjava T037 (port iz `blocks.ts`); do tada baca `NotImplementedError`. */
@Suppress("UNUSED_PARAMETER")
internal fun expandPenalty(
    env: ExpandEnv,
    spec: BlockSpec.Penalty,
): GeneratedBlock = TODO("T037")
