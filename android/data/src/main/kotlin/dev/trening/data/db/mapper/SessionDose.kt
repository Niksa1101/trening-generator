package dev.trening.data.db.mapper

import dev.trening.data.db.entity.PlanAdjustmentEntity
import dev.trening.data.db.relation.PlanDayWithBlocks
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.RestKind

/** Primenjuje samo bezbednosne izmene doze sačuvane posle formiranja snapshot-a. */
internal fun PlanDayWithBlocks.withSafetyDose(adjustments: List<PlanAdjustmentEntity>): PlanDayWithBlocks {
    if (adjustments.isEmpty()) return this
    val byBlock = adjustments.groupBy { it.planBlockId }
    val rest = adjustments.filter { it.action == AdjustmentAction.EXTEND_REST }.associateBy { it.planBlockId }
    return copy(
        blocks =
            blocks.map { entry ->
                val changes = byBlock[entry.block.id].orEmpty().groupBy { it.planItemId }
                val seconds = rest[entry.block.id]?.afterDose()?.restSec
                val block =
                    when {
                        seconds == null -> entry.block
                        entry.block.restKind == RestKind.PO_PONAVLJANJU -> entry.block.copy(restPerRepSec = seconds)
                        else -> entry.block.copy(restSec = seconds)
                    }
                entry.copy(
                    block = block,
                    items =
                        entry.items.map { item ->
                            val dose = changes[item.id].orEmpty().associateBy { it.action }
                            val pct = dose[AdjustmentAction.REDUCE_PCT]?.afterDose()?.pct
                            val reps = dose[AdjustmentAction.REDUCE_REPS]?.afterDose()?.reps
                            item.copy(pctBp = pct?.let(Basis::toBp) ?: item.pctBp, reps = reps ?: item.reps)
                        },
                )
            },
    )
}
