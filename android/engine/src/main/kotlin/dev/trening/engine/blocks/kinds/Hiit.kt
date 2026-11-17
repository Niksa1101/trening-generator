package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.blocks.jsonInt
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.MetaKeys
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive

/** HIIT placeholder ostaje bez stavki do prosirenja biblioteke u T046. */
internal fun expandHiit(
    env: ExpandEnv,
    spec: BlockSpec.Hiit,
): GeneratedBlock {
    if (spec.items.isEmpty() && env.meta[MetaKeys.PLACEHOLDER]?.jsonPrimitive?.booleanOrNull == true) {
        env.meta[MetaKeys.LEVEL] = jsonInt(spec.level)
        return env.block("HIIT ${spec.level}")
    }
    return env.expandCircuit(spec.rounds, spec.items, spec.rest, spec.level, spec.workSec, spec.restSec)
}
