package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock

/** Superset (vise stavki po seriji); koristi `expandStraightSets` iz Ravne.kt. Popunjava T037 (port iz `blocks.ts`); do tada baca `NotImplementedError`. */
@Suppress("UNUSED_PARAMETER")
internal fun expandSuperset(
    env: ExpandEnv,
    spec: BlockSpec.Superset,
): GeneratedBlock = TODO("T037")
