package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.MetaKeys
import kotlinx.serialization.json.JsonPrimitive

/** Tempo serije: kao ravne, uz `meta.tempo` i natpis "Tempo 30X0". */
internal fun expandTempo(
    env: ExpandEnv,
    spec: BlockSpec.Tempo,
): GeneratedBlock {
    env.meta[MetaKeys.TEMPO] = JsonPrimitive(spec.tempo.code)
    return env.expandStraightSets(listOf(spec.item), spec.sets, spec.rest) { "Tempo ${spec.tempo.code}" }
}
