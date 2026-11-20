package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.blocks.assertPositiveInt
import dev.trening.engine.blocks.dosingCount
import dev.trening.engine.blocks.draft
import dev.trening.engine.blocks.finalizeItem
import dev.trening.engine.blocks.invalidSpec
import dev.trening.engine.blocks.jsonInt
import dev.trening.engine.blocks.rest
import dev.trening.engine.blocks.substitute
import dev.trening.engine.blocks.volumeQuery
import dev.trening.engine.blocks.withRest
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.RestSpec

/** Zajednicki tok za kruzni trening i prosirene ABS/HIIT blokove. */
internal fun ExpandEnv.expandCircuit(
    roundsPlanned: Int,
    itemSpecs: List<ItemSpec>,
    restSpec: RestSpec?,
    level: Int? = null,
    workSec: Int? = null,
    restSec: Int? = null,
): GeneratedBlock {
    if (itemSpecs.isEmpty()) throw invalidSpec("${kind.code} bez stavki")
    assertPositiveInt("rounds", roundsPlanned)
    val exercises = itemSpecs.map { it.exercise }
    val q = volumeQuery(kind, exercises)
    val drafts =
        itemSpecs.map { item ->
            draft(if (workSec != null && dosingCount(item) == 0) item.copy(durationSec = workSec) else item)
        }
    val rounds = mods.sets(roundsPlanned, q)
    val resolvedRest = if (restSec != null) RestSpec.Fiksna(restSec) else restSpec ?: RestSpec.Auto
    val r = rest(resolvedRest, exercises, sets = roundsPlanned)
    val items = drafts.mapIndexed { i, d -> finalizeItem(i, substitute(d), maxes) }
    val label =
        if (level == null) {
            "Kružni ×$rounds"
        } else {
            meta[MetaKeys.LEVEL] = jsonInt(level)
            if (workSec != null) meta[MetaKeys.WORK_SEC] = jsonInt(workSec)
            "${if (kind == BlockKind.ABS) "ABS" else "HIIT"} $level"
        }
    return withRest(block(label).copy(sets = rounds, items = items), r)
}

/** Kruzni trening sa minimalnom ili zadatom pauzom. */
internal fun expandKruzni(
    env: ExpandEnv,
    spec: BlockSpec.Kruzni,
): GeneratedBlock = env.expandCircuit(spec.rounds, spec.items, spec.rest)
