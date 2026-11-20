package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.BLOCK_LABELS
import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.blocks.ResolvedPeak
import dev.trening.engine.blocks.baseOf
import dev.trening.engine.blocks.baseValue
import dev.trening.engine.blocks.invalidSpec
import dev.trening.engine.blocks.jsonOf
import dev.trening.engine.blocks.missingMax
import dev.trening.engine.blocks.resolvePeak
import dev.trening.engine.blocks.rest
import dev.trening.engine.blocks.schemeItems
import dev.trening.engine.blocks.withRest
import dev.trening.engine.formula.pyramidScheme
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.PeakMeta
import dev.trening.engine.model.PeakSource
import dev.trening.engine.model.PeakSpec
import dev.trening.engine.model.PyramidKind
import dev.trening.engine.model.RestSpec

// Piramide i lestvice (Sistem 4D): jedna sema za sve stavke bloka, vrh iz `PeakSpec`.
// Silazna, puna i lestvica dele ovaj tok; svaka vrsta ima svoj fajl sa tankim ulazom.

/** Zajednicko prosirenje za `piramida_silazna`, `piramida_puna` i `lestvica` sa vrhom (ne "do otkaza"). */
internal fun ExpandEnv.expandPyramid(
    kind: BlockKind,
    shape: PyramidKind,
    step: Int,
    peakSpec: PeakSpec,
    items: List<ItemSpec>,
    restSpec: RestSpec,
): GeneratedBlock {
    if (items.isEmpty()) throw invalidSpec("${kind.code} bez stavki")
    val exercises = items.map { it.exercise }
    val r = rest(restSpec, exercises)
    val peak: ResolvedPeak = resolvePeak(peakSpec, shape, step, items.first(), exercises) // 6-7, 11
    val scheme = pyramidScheme(peak.value, shape, step, peakSpec.repeatPeak ?: false)
    meta[MetaKeys.PEAK] = jsonOf(PeakMeta.serializer(), peak.meta)
    val filled = schemeItems(items, scheme, peak) // 10-11
    return withRest(block(BLOCK_LABELS[kind]).copy(sets = scheme.size, items = filled), r)
}

/** Lestvica "do otkaza" (AZ 1, 2, 3... dok ne stanes): vrh je trenutni max baze prve stavke. */
internal fun ExpandEnv.expandLadderToFailure(
    items: List<ItemSpec>,
    restSpec: RestSpec,
): GeneratedBlock {
    if (items.isEmpty()) throw invalidSpec("${kind.code} bez stavki")
    val exercises = items.map { it.exercise }
    val r = rest(restSpec, exercises, max = true)
    val base = baseOf(items.first()) ?: throw invalidSpec("Lestvica do otkaza traži bazu")
    val bv = baseValue(base, maxes) ?: throw missingMax(base)
    val scheme = pyramidScheme(bv, PyramidKind.LESTVICA)
    val peakMeta = PeakMeta(value = bv, source = PeakSource.TO_FAILURE)
    meta[MetaKeys.PEAK] = jsonOf(PeakMeta.serializer(), peakMeta)
    val peak = ResolvedPeak(bv, base, bv, 1.0, 1.0, peakMeta)
    val filled = schemeItems(items, scheme, peak).map { it.copy(note = it.note ?: "do otkaza") }
    return withRest(block("Lestvica do otkaza").copy(sets = scheme.size, items = filled), r)
}
