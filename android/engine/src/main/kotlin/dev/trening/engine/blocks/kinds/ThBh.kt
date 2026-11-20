package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.BLOCK_LABELS
import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.blocks.assertPositiveInt
import dev.trening.engine.blocks.descendingItem
import dev.trening.engine.blocks.jsonOf
import dev.trening.engine.blocks.rest
import dev.trening.engine.blocks.volumeQuery
import dev.trening.engine.blocks.withRest
import dev.trening.engine.formula.descendingCount
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DescendingMeta
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.HoldCode
import dev.trening.engine.model.HoldPosition
import dev.trening.engine.model.HoldsMeta
import dev.trening.engine.model.MetaKeys

/** Delovi jedne serije sa izdrzajem izmedju; V menja serije, ne broj delova. */
internal fun expandThBh(
    env: ExpandEnv,
    spec: BlockSpec.ThBh,
): GeneratedBlock {
    val stepPct = spec.stepPct ?: DEFAULT_STEP_PCT
    val parts = spec.parts ?: descendingCount(spec.to, spec.from, stepPct)
    assertPositiveInt("parts", parts)
    assertPositiveInt("sets", spec.sets)
    assertPositiveInt("holdSec", spec.holdSec)
    val exercises = listOf(spec.item.exercise)
    val sets = env.mods.sets(spec.sets, volumeQuery(BlockKind.TH_BH, exercises))
    val r = env.rest(spec.rest, exercises, pct = spec.from, sets = spec.sets)
    val result = env.descendingItem(spec.item, spec.from, spec.to, stepPct, parts)
    val where = if (spec.hold == HoldCode.TH) HoldPosition.GORE else HoldPosition.DOLE
    env.meta[MetaKeys.DESCENDING] = jsonOf(DescendingMeta.serializer(), result.descending)
    env.meta[MetaKeys.HOLDS] = jsonOf(HoldsMeta.serializer(), HoldsMeta(spec.hold, spec.holdSec, where))
    val written = result.scheme.joinToString(" + ${spec.holdSec}s ${spec.hold.code} + ")
    val item = result.item.copy(note = result.item.note?.let { "$written; $it" } ?: written)
    val label = "${BLOCK_LABELS[BlockKind.TH_BH]} (${spec.hold.code} ${spec.holdSec}s)"
    val position = if (where == HoldPosition.GORE) "gore" else "dole"
    val text =
        "${spec.hold.code}: izdržaj $position ${spec.holdSec}s između delova; svi delovi su jedna serija"
    return withRest(env.block(label).copy(sets = sets, text = text, items = listOf(item)), r)
}
