package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.MetaKeys
import kotlinx.serialization.json.JsonPrimitive

/** Tekstualni blok (npr. rehab): bez stavki, bez pauze; vezba ide u `meta.exerciseCode`. */
internal fun expandTekst(
    env: ExpandEnv,
    spec: BlockSpec.Tekst,
): GeneratedBlock {
    spec.exercise?.let { env.meta[MetaKeys.EXERCISE_CODE] = JsonPrimitive(it.code) }
    return env.block(null).copy(text = spec.text)
}
