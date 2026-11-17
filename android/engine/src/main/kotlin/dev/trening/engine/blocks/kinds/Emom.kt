package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.blocks.assertPositiveInt
import dev.trening.engine.blocks.draft
import dev.trening.engine.blocks.finalizeItem
import dev.trening.engine.blocks.invalidSpec
import dev.trening.engine.blocks.putSetFormulas
import dev.trening.engine.blocks.substitute
import dev.trening.engine.blocks.toFormula
import dev.trening.engine.blocks.volumeQuery
import dev.trening.engine.formula.normalize
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.SetFormula
import dev.trening.engine.rest.scaleSec
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/** EMOM; roundOffsets daju procenat i formulu zasebno za svaki krug. */
internal fun expandEmom(
    env: ExpandEnv,
    spec: BlockSpec.Emom,
): GeneratedBlock {
    if (spec.items.isEmpty()) throw invalidSpec("EMOM bez stavki")
    assertPositiveInt("rounds", spec.rounds)
    assertPositiveInt("intervalSec", spec.intervalSec)
    val exercises = spec.items.map { it.exercise }
    val q = volumeQuery(BlockKind.EMOM, exercises)
    val drafts = spec.items.map { env.draft(it) }
    val rounds = env.mods.sets(spec.rounds, q)
    val interval = scaleSec(spec.intervalSec, env.mods.restFactor(q)) ?: spec.intervalSec
    var items = drafts.mapIndexed { i, d -> finalizeItem(i, env.substitute(d), env.maxes) }
    spec.roundOffsets?.let { offsets ->
        if (offsets.size != spec.rounds) {
            throw invalidSpec("EMOM: roundOffsets mora imati po jedan pomeraj za svaki krug")
        }
        val offs = offsets.take(rounds)
        val flat = items
        val formulas = linkedMapOf<String, List<SetFormula>>()
        items =
            spec.items.mapIndexed { i, itemSpec ->
                val base = itemSpec.pct
                if (base == null) {
                    flat[i]
                } else {
                    val per =
                        offs.map { offset ->
                            val pct = normalize(base + offset)
                            if (pct < 0) throw invalidSpec("EMOM: procenat kruga < 0 (${itemSpec.exercise.code})")
                            finalizeItem(i, env.substitute(env.draft(itemSpec.copy(pct = pct))), env.maxes)
                        }
                    if (per.first().baseCode == null) {
                        per.first()
                    } else {
                        formulas[i.toString()] = per.map(::toFormula)
                        per.first().copy(reps = null, repsScheme = per.map { it.reps ?: 0 })
                    }
                }
            }
        env.meta[MetaKeys.ROUND_OFFSETS] = JsonArray(offs.map(::JsonPrimitive))
        env.meta.putSetFormulas(formulas)
    }
    return env.block("EMOM ${interval}s × $rounds").copy(
        sets = rounds,
        restKind = RestKind.EMOM,
        emomIntervalSec = interval,
        items = items,
    )
}
