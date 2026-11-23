package dev.trening.data.repo

import dev.trening.data.db.dao.PlanDao
import dev.trening.data.db.entity.PlanAdjustmentEntity
import dev.trening.data.db.mapper.DayModifications
import dev.trening.data.db.mapper.PlanJson
import dev.trening.data.db.mapper.toEntity
import dev.trening.data.db.mapper.toGeneratedBlock
import dev.trening.data.db.mapper.toGeneratedItem
import dev.trening.data.db.relation.PlanDayWithBlocks
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PlanLayer
import dev.trening.engine.model.WeekKind

// Upis session snapshot-a (DB 3.5, 5.2): kopija odobrenog dana (ili prethodnog snapshot-a) sa izmenama koje je engine
// vratio. Neizmenjeni blokovi i stavke se kopiraju red po red (zadržavaju sva polja, TM reviziju i poreklo), a izmenjeni
// se grade iz engine tipa, pa pamte i izmenu u `provenance_json`.

/** Nova imena redova po poziciji, da izmene mogu da pokažu na stavke snapshot-a. */
internal class WrittenSnapshot(
    val dayId: Long,
    val blockIds: Map<Int, Long>,
    val itemIds: Map<Pair<Int, Int>, Long>,
)

/** Dan plana kao nacrt koji engine razume; [weekKind] je iz nedelje kojoj dan pripada. */
internal fun PlanDayWithBlocks.toDraftDay(weekKind: WeekKind): DraftDay =
    DraftDay(
        date = day.date,
        weekIndex = day.weekIndex,
        weekKind = weekKind,
        dayType = day.dayType,
        role = day.dayRole,
        templateWeek = day.templateWeek,
        templateDay = day.templateDay,
        elbowPhase = day.elbowPhase,
        dipsPhase = day.dipsPhase,
        blocks = blocks.sortedBy { it.block.position }.map { it.toGeneratedBlock() },
    )

internal val TRAINING_DAY_TYPES = setOf(DayType.UPPER, DayType.NOGE)

/**
 * Piše snapshot sesije [sessionId] iz [source] (odobren dan ili prethodni snapshot, [fromSnapshot]) sa sadržajem
 * [adjusted]. Blokovi i stavke koji nisu u [adjusted] izostaju.
 */
internal suspend fun PlanDao.writeSessionSnapshot(
    sessionId: Long,
    source: PlanDayWithBlocks,
    adjusted: DraftDay,
    modifications: List<Modification>,
    fromSnapshot: Boolean,
): WrittenSnapshot {
    val mods = DayModifications.of(modifications, adjusted.date)
    val day = source.day
    val dayId =
        insertPlanDay(
            day.copy(
                id = 0,
                layer = PlanLayer.SESSION,
                sessionId = sessionId,
                sourcePlanDayId = if (fromSnapshot) day.sourcePlanDayId else day.id,
                currentMarker = null,
                provenanceJson = PlanJson.encodeProvenance(PlanJson.decodeProvenance(day.provenanceJson) + mods.day),
            ),
        )
    val sourceBlocks = source.blocks.associateBy { it.block.position }
    val blockIds = mutableMapOf<Int, Long>()
    val itemIds = mutableMapOf<Pair<Int, Int>, Long>()
    for (block in adjusted.blocks.sortedBy { it.position }) {
        val original = sourceBlocks[block.position]
        val blockMods = mods.forBlock(block.position)
        val blockEntity =
            when {
                original == null -> block.toEntity(dayId, provenance = blockMods)
                original.toGeneratedBlock().copy(items = emptyList()) == block.copy(items = emptyList()) ->
                    original.block.copy(
                        id = 0,
                        planDayId = dayId,
                        sourceBlockId = if (fromSnapshot) original.block.sourceBlockId else original.block.id,
                    )
                else ->
                    block.toEntity(
                        planDayId = dayId,
                        provenance = PlanJson.decodeProvenance(original.block.provenanceJson) + blockMods,
                        sourceBlockId = if (fromSnapshot) original.block.sourceBlockId else original.block.id,
                    )
            }
        val blockId = insertPlanBlock(blockEntity)
        blockIds[block.position] = blockId
        val sourceItems = original?.items?.associateBy { it.position }.orEmpty()
        for (item in block.items.sortedBy { it.position }) {
            val before = sourceItems[item.position]
            val itemMods = mods.forItem(block.position, item.position)
            val itemEntity =
                when {
                    before == null -> item.toEntity(blockId, provenance = itemMods)
                    before.toGeneratedItem() == item ->
                        before.copy(
                            id = 0,
                            planBlockId = blockId,
                            sourceItemId = if (fromSnapshot) before.sourceItemId else before.id,
                        )
                    else ->
                        item
                            .toEntity(
                                planBlockId = blockId,
                                trainingMaxRevisionId = before.trainingMaxRevisionId,
                                provenance = PlanJson.decodeProvenance(before.provenanceJson) + itemMods,
                                sourceItemId = if (fromSnapshot) before.sourceItemId else before.id,
                            ).copy(
                                cancelledFromSet = before.cancelledFromSet,
                                cancelReasonCode = before.cancelReasonCode,
                            )
                }
            itemIds[block.position to item.position] = insertPlanItem(itemEntity)
        }
    }
    return WrittenSnapshot(dayId, blockIds, itemIds)
}

/** Izmene sesije koje su pokazivale na stari snapshot, preusmerene na nov po poziciji bloka i stavke. */
internal fun remapAdjustments(
    old: List<PlanAdjustmentEntity>,
    oldTree: PlanDayWithBlocks,
    written: WrittenSnapshot,
): List<PlanAdjustmentEntity> {
    val blockPositions = oldTree.blocks.associate { it.block.id to it.block.position }
    val itemPositions =
        oldTree.blocks
            .flatMap { b -> b.items.map { it.id to (b.block.position to it.position) } }
            .toMap()
    return old.map { row ->
        row.copy(
            id = 0,
            planDayId = row.planDayId?.let { written.dayId },
            planBlockId = row.planBlockId?.let(blockPositions::get)?.let(written.blockIds::get),
            planItemId = row.planItemId?.let(itemPositions::get)?.let(written.itemIds::get),
        )
    }
}
