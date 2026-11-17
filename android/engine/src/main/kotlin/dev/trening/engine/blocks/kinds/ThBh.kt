package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock

/** Serije sa izdrzajem (TH/BH, D69-engine); koristi `descendingItem` iz SchemeSupport.kt. Popunjava T037 (port iz `blocks.ts`); do tada baca `NotImplementedError`. */
@Suppress("UNUSED_PARAMETER")
internal fun expandThBh(
    env: ExpandEnv,
    spec: BlockSpec.ThBh,
): GeneratedBlock = TODO("T037")
