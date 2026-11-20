package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.BLOCK_LABELS
import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.blocks.assertPositiveInt
import dev.trening.engine.blocks.dosingCount
import dev.trening.engine.blocks.draft
import dev.trening.engine.blocks.finalizeItem
import dev.trening.engine.blocks.invalidSpec
import dev.trening.engine.blocks.jsonInts
import dev.trening.engine.blocks.putRestExtra
import dev.trening.engine.blocks.putSetFormulas
import dev.trening.engine.blocks.substitute
import dev.trening.engine.blocks.toFormula
import dev.trening.engine.blocks.volumeQuery
import dev.trening.engine.formula.expandGroups
import dev.trening.engine.formula.normalize
import dev.trening.engine.formula.restPerRep
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.RestExtra
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.SetFormula
import dev.trening.engine.rest.scaleSec
import kotlin.math.ceil

/** Dodatak na pauzu grupe `gi` (sekunde) pre faktora pauze. */
private fun RestExtra?.forGroup(gi: Int): Int =
    when (this) {
        is RestExtra.PerGroup -> sec.getOrElse(gi) { 0 }
        is RestExtra.One -> sec
        null -> 0
    }

/**
 * Talas (Sistem 4F): grupe serija sa rastucim procentom; pauza je `perRepSec` po ponavljanju prve stavke sa
 * procentom (propadanje na sipci) plus dodatak. Stavke sa doziranjem (npr. AZ 1) ostaju fiksne.
 */
internal fun expandTalas(
    env: ExpandEnv,
    spec: BlockSpec.Talas,
): GeneratedBlock {
    val groups = spec.groups
    val pcts = spec.pcts
    if (groups.isEmpty() || groups.size != pcts.size) {
        throw invalidSpec("Talas: grupe i procenti moraju imati istu dužinu ≥ 1")
    }
    groups.forEach { assertPositiveInt("group", it) }
    val q = volumeQuery(BlockKind.TALAS, spec.items.map { it.exercise })
    val sizes = groups.map { env.mods.sets(it, q) }
    val factor = env.mods.restFactor(q)
    val perRep = ceil(normalize(spec.rest.perRepSec * factor)).toInt()
    val extras = groups.indices.map { gi -> scaleSec(spec.rest.extraSec.forGroup(gi), factor) ?: 0 }
    val formulas = LinkedHashMap<String, List<SetFormula>>()
    val groupRepsByItem = mutableListOf<List<Int>?>()
    val items =
        spec.items.mapIndexed { i, itemSpec ->
            if (dosingCount(itemSpec) > 0) {
                groupRepsByItem += null
                finalizeItem(i, env.substitute(env.draft(itemSpec)), env.maxes)
            } else {
                // Stavka talasa: procenat grupe (Sistem 4F).
                val perGroup =
                    pcts.map { p -> finalizeItem(i, env.substitute(env.draft(itemSpec.copy(pct = p))), env.maxes) }
                val groupReps = perGroup.map { it.reps ?: 0 }
                groupRepsByItem += groupReps
                formulas[i.toString()] = expandGroups(sizes, perGroup.map(::toFormula))
                perGroup.first().copy(reps = null, repsScheme = expandGroups(sizes, groupReps))
            }
        }
    // Pauza = s po ponavljanju prve stavke sa procentom (propadanje na sipci) + dodatak.
    val ref = groupRepsByItem.firstOrNull { it != null } ?: groups.map { 0 }
    env.meta[MetaKeys.GROUPS] = jsonInts(sizes)
    env.meta[MetaKeys.GROUP_REST_SEC] = jsonInts(ref.mapIndexed { gi, n -> restPerRep(n, perRep, extras[gi]) })
    spec.rest.extraSec?.let { env.meta.putRestExtra(it) }
    env.meta.putSetFormulas(formulas)
    return env
        .block(BLOCK_LABELS[BlockKind.TALAS])
        .copy(sets = sizes.sum(), restKind = RestKind.PO_PONAVLJANJU, restPerRepSec = perRep, items = items)
}
