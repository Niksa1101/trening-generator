package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.BLOCK_LABELS
import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.blocks.draft
import dev.trening.engine.blocks.finalizeItem
import dev.trening.engine.blocks.putSetFormulas
import dev.trening.engine.blocks.rest
import dev.trening.engine.blocks.substitute
import dev.trening.engine.blocks.toFormula
import dev.trening.engine.blocks.volumeQuery
import dev.trening.engine.blocks.withRest
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.ItemSpec

/** Top serija + back-off serije (Sistem 4A): jedna stavka sa semom, formule po seriji u `meta.setFormulas`. */
internal fun expandTopBackoff(
    env: ExpandEnv,
    spec: BlockSpec.TopBackoff,
): GeneratedBlock {
    val exercise = spec.top.exercise
    val backBase = spec.backoffBase ?: getExercise(exercise).defaultBase
    val top = env.draft(spec.top)
    val backoff =
        spec.backoff.map { p ->
            env.draft(
                ItemSpec(
                    exercise = exercise,
                    base = backBase,
                    pct = p,
                    perLeg = spec.top.perLeg,
                    pctFactor = spec.top.pctFactor,
                ),
            )
        }
    val nBack = env.mods.sets(backoff.size, volumeQuery(BlockKind.TOP_BACKOFF, listOf(exercise)))
    val r =
        env.rest(
            spec.rest,
            listOf(exercise),
            pct = spec.top.pct ?: if (spec.top.max == true) 1.0 else null,
            sets = 1 + backoff.size,
            max = spec.top.max == true,
        )
    val finals = (listOf(top) + backoff.take(nBack)).map { finalizeItem(0, env.substitute(it), env.maxes) }
    val scheme = finals.map { it.reps ?: 0 }
    env.meta.putSetFormulas(mapOf("0" to finals.map(::toFormula)))
    val item = finals.first().copy(reps = null, repsScheme = scheme)
    return withRest(env.block(BLOCK_LABELS[BlockKind.TOP_BACKOFF]).copy(sets = scheme.size, items = listOf(item)), r)
}
