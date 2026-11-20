package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.BLOCK_LABELS
import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.blocks.assertPositiveInt
import dev.trening.engine.blocks.jsonOf
import dev.trening.engine.blocks.resolvePeak
import dev.trening.engine.blocks.rest
import dev.trening.engine.blocks.schemeItems
import dev.trening.engine.blocks.volumeQuery
import dev.trening.engine.blocks.withRest
import dev.trening.engine.formula.pyramidScheme
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.PeakMeta
import dev.trening.engine.model.PeakSpec
import dev.trening.engine.model.PyramidKind
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.SeriesShape
import kotlinx.serialization.json.JsonPrimitive

/**
 * Zajednicko prosirenje za `jr` i `ladder` (Sistem 4G, PRD 3.2): `sets` serija iste seme 1...vrh
 * (ili piramida 1-N-N-1, MAXXING, D69-engine). Razlika je samo u natpisu i `meta.hold`.
 */
internal fun ExpandEnv.expandJrLadder(
    kind: BlockKind,
    setsPlanned: Int,
    peakSpec: PeakSpec,
    item: ItemSpec,
    restSpec: RestSpec,
    seriesShape: SeriesShape?,
): GeneratedBlock {
    assertPositiveInt("sets", setsPlanned)
    val exercises = listOf(item.exercise)
    val sets = mods.sets(setsPlanned, volumeQuery(kind, exercises))
    val r = rest(restSpec, exercises)
    val shape = if (seriesShape == SeriesShape.PIRAMIDA) PyramidKind.PUNA else PyramidKind.LESTVICA
    val repeat = peakSpec.repeatPeak ?: false
    val peak = resolvePeak(peakSpec, shape, 1, item, exercises)
    val scheme = pyramidScheme(peak.value, shape, 1, repeat)
    val peakMeta: PeakMeta = if (shape == PyramidKind.PUNA) peak.meta.copy(shape = shape) else peak.meta
    meta[MetaKeys.PEAK] = jsonOf(PeakMeta.serializer(), peakMeta)
    meta[MetaKeys.HOLD] = JsonPrimitive(if (kind == BlockKind.JR) "4s gore, 4s dole" else "4s gore")
    val items = schemeItems(listOf(item), scheme, peak)
    val v = peak.value
    val label =
        if (shape == PyramidKind.PUNA) {
            "Piramida $sets×(1–$v${if (repeat) "–$v" else ""}–1)"
        } else {
            "${BLOCK_LABELS[kind]} $sets×(1–$v)"
        }
    return withRest(block(label).copy(sets = sets, items = items), r)
}

/** JR serija (Zimski MAXXING): lestvica ili piramida, "4s gore, 4s dole". */
internal fun expandJr(
    env: ExpandEnv,
    spec: BlockSpec.Jr,
): GeneratedBlock = env.expandJrLadder(BlockKind.JR, spec.sets, spec.peak, spec.item, spec.rest, spec.shape)
