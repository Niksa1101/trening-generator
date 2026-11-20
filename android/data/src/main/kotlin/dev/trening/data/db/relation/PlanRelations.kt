package dev.trening.data.db.relation

import androidx.room.Embedded
import androidx.room.Relation
import dev.trening.data.db.entity.PlanBlockEntity
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.PlanItemEntity

// T032: Room relacije za čitanje celog dana (dan -> blokovi -> stavke). Room ne garantuje redosled dece,
// pa čitaoci (`db/mapper`) sortiraju po `position`.

/** Blok sa stavkama. */
data class PlanBlockWithItems(
    @Embedded val block: PlanBlockEntity,
    @Relation(parentColumn = "id", entityColumn = "plan_block_id")
    val items: List<PlanItemEntity>,
)

/** Dan (sloj `plan` ili snapshot sesije) sa blokovima i stavkama. */
data class PlanDayWithBlocks(
    @Embedded val day: PlanDayEntity,
    @Relation(entity = PlanBlockEntity::class, parentColumn = "id", entityColumn = "plan_day_id")
    val blocks: List<PlanBlockWithItems>,
)
