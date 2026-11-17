package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock

/** Kompleks (stavke jedna za drugom bez pauze); koristi `expandStraightSets` iz Ravne.kt. Popunjava T037 (port iz `blocks.ts`); do tada baca `NotImplementedError`. */
@Suppress("UNUSED_PARAMETER")
internal fun expandKompleks(
    env: ExpandEnv,
    spec: BlockSpec.Kompleks,
): GeneratedBlock = TODO("T037")
