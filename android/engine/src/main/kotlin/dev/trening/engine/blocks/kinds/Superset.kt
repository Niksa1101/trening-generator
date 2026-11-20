package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock

/** Superset deli doziranje i pauzu ravnih serija; natpis prati broj serija posle modifikatora. */
internal fun expandSuperset(
    env: ExpandEnv,
    spec: BlockSpec.Superset,
): GeneratedBlock = env.expandStraightSets(spec.items, spec.sets, spec.rest) { "Superset ×$it" }
