package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.blocks.assertPositiveInt
import dev.trening.engine.blocks.draft
import dev.trening.engine.blocks.finalizeItem
import dev.trening.engine.blocks.invalidSpec
import dev.trening.engine.blocks.maxPlanned
import dev.trening.engine.blocks.rest
import dev.trening.engine.blocks.substitute
import dev.trening.engine.blocks.volumeQuery
import dev.trening.engine.blocks.withRest
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.RestSpec

/**
 * Zajednicko prosirenje za `ravne`, `tempo`, `superset` i `kompleks` (TS: jedna grana): stavke sa jednim brojem
 * po seriji, `sets` serija/krugova. `label` dobija broj serija posle koraka 7 (V). T037 ga poziva za superset/kompleks.
 */
internal fun ExpandEnv.expandStraightSets(
    itemSpecs: List<ItemSpec>,
    setsPlanned: Int,
    restSpec: RestSpec,
    label: (sets: Int) -> String?,
): GeneratedBlock {
    if (itemSpecs.isEmpty()) throw invalidSpec("${kind.code} bez stavki")
    assertPositiveInt("sets", setsPlanned)
    val exercises = itemSpecs.map { it.exercise }
    val drafts = itemSpecs.map { draft(it) } // 5-6
    val sets = mods.sets(setsPlanned, volumeQuery(kind, exercises)) // 7
    val r =
        rest(
            restSpec,
            exercises,
            pct = maxPlanned(itemSpecs),
            sets = setsPlanned,
            max = itemSpecs.any { it.max == true },
        ) // 9
    val items = drafts.mapIndexed { i, d -> finalizeItem(i, substitute(d), maxes) } // 10-11
    return withRest(block(label(sets)).copy(sets = sets, items = items), r)
}

/** Ravne serije: jedna stavka, `sets` serija. */
internal fun expandRavne(
    env: ExpandEnv,
    spec: BlockSpec.Ravne,
): GeneratedBlock = env.expandStraightSets(listOf(spec.item), spec.sets, spec.rest) { null }
