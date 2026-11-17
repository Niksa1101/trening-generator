package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock

/** Kompleks deli doziranje i pauzu ravnih serija; natpis prati broj serija posle modifikatora. */
internal fun expandKompleks(
    env: ExpandEnv,
    spec: BlockSpec.Kompleks,
): GeneratedBlock = env.expandStraightSets(spec.items, spec.sets, spec.rest) { "Kompleks ×$it" }
