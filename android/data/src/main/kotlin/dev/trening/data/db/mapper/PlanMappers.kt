package dev.trening.data.db.mapper

import dev.trening.data.db.converter.UnknownEnumCodeException
import dev.trening.data.db.entity.PlanAdjustmentEntity
import dev.trening.data.db.entity.PlanBlockEntity
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.relation.PlanBlockWithItems
import dev.trening.data.db.relation.PlanDayWithBlocks
import dev.trening.engine.model.AdjustmentScope
import dev.trening.engine.model.DayType
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.GeneratedWeek
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PlanLayer
import dev.trening.engine.model.Scope
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.fromCode
import java.time.Instant
import java.time.LocalDate

// T032: mapiranje engine tipova plana (`Generated*`, `Modification`) na entitete DB 3.5-3.6 i nazad.
// Procenti su u basis points (`Basis`), masa u gramima (već u modelu), JSON kolone preko `PlanJson`.
// Čitanje je u `toGenerated*`: `variant_code = std`, `role = main`, `unilateral = 0` i `rehab_substitution = 0`
// vraćaju se kao `null` (legacy podrazumevane vrednosti, D138), pa legacy dan prođe kroz bazu nepromenjen.

private const val DEFAULT_VARIANT = "std"

/** Gde se dan upisuje: ciklus, revizija, nedelja i sloj (`plan` ili snapshot sesije, D91). */
data class DayPlacement(
    val cycleId: Long,
    val planVersionId: Long,
    val planWeekId: Long,
    val layer: PlanLayer = PlanLayer.PLAN,
    /** Samo `layer = session`. */
    val sessionId: Long? = null,
    /** Snapshot: odobren dan iz kog je kopiran. */
    val sourcePlanDayId: Long? = null,
)

/** Cilj izmene u `plan_adjustment`: tačno jedno od `sessionId` i `planVersionId` (DB 3.6). */
data class AdjustmentTarget(
    val sessionId: Long? = null,
    val planVersionId: Long? = null,
    val planDayId: Long? = null,
    val planBlockId: Long? = null,
    val planItemId: Long? = null,
)

/**
 * Uloga dana kad je slot mapper (T029) nije dodelio: `test` i `rest` prate tip dana, a trening dani su
 * `strength_control` (neutralna uloga bez posebne redukcije).
 */
fun fallbackDayRole(dayType: DayType): TrainingDayRole =
    when (dayType) {
        DayType.TEST -> TrainingDayRole.TEST
        DayType.ODMOR -> TrainingDayRole.REST
        DayType.UPPER, DayType.NOGE -> TrainingDayRole.STRENGTH_CONTROL
    }

/**
 * Izmene razvrstane po mestu u danu (`ItemRef.date` = dan, `blockIndex` = `plan_block.position`, `itemIndex` =
 * `plan_item.position` unutar bloka). Izmene bez datuma (nedelja, ciklus) ne pripadaju nijednom danu.
 */
class DayModifications private constructor(
    val day: List<Modification>,
    private val byBlock: Map<Int, List<Modification>>,
    private val byItem: Map<Pair<Int, Int>, List<Modification>>,
) {
    fun forBlock(position: Int): List<Modification> = byBlock[position].orEmpty()

    fun forItem(
        blockPosition: Int,
        itemPosition: Int,
    ): List<Modification> = byItem[blockPosition to itemPosition].orEmpty()

    companion object {
        val EMPTY = DayModifications(emptyList(), emptyMap(), emptyMap())

        /**
         * [layout] (pozicija bloka -> pozicije stavki konačnog dana), kad je zadat: izmena čiji blok ili stavka više
         * ne postoji (izostavljen blok, uklonjena stavka) ide na prvi postojeći nivo iznad, pa se poreklo ne gubi.
         */
        fun of(
            modifications: List<Modification>,
            date: LocalDate,
            layout: Map<Int, Set<Int>>? = null,
        ): DayModifications {
            val mine = modifications.filter { it.target.date == date }.sortedBy(Modification::seq)

            fun level(change: Modification): Int {
                val block = change.target.blockIndex ?: return DAY
                val item = change.target.itemIndex
                val items = if (layout == null) emptySet() else layout[block] ?: return DAY
                return if (item == null || (layout != null && item !in items)) BLOCK else ITEM
            }
            val levels = mine.groupBy(::level)
            return DayModifications(
                day = levels[DAY].orEmpty(),
                byBlock = levels[BLOCK].orEmpty().groupBy { it.target.blockIndex ?: 0 },
                byItem = levels[ITEM].orEmpty().groupBy { (it.target.blockIndex ?: 0) to (it.target.itemIndex ?: 0) },
            )
        }

        private const val DAY = 0
        private const val BLOCK = 1
        private const val ITEM = 2
    }
}

private fun exerciseOf(code: String): ExerciseCode =
    fromCode<ExerciseCode>(code) ?: throw UnknownEnumCodeException("ExerciseCode", code)

// --- engine -> entiteti ---

fun GeneratedItem.toEntity(
    planBlockId: Long,
    trainingMaxRevisionId: Long? = null,
    provenance: List<Modification> = emptyList(),
    sourceItemId: Long? = null,
): PlanItemEntity =
    PlanItemEntity(
        planBlockId = planBlockId,
        position = position,
        exerciseCode = exerciseCode.code,
        variantCode = variantCode ?: DEFAULT_VARIANT,
        role = role ?: ItemRole.MAIN,
        baseCode = baseCode,
        baseValue = baseValue,
        trainingMaxRevisionId = trainingMaxRevisionId,
        pctBp = pct?.let(Basis::toBp),
        plannedPctBp = plannedPct?.let(Basis::toBp),
        reps = reps,
        repsSchemeJson = repsScheme?.let(PlanJson::encodeInts),
        durationSec = durationSec,
        perLeg = perLeg,
        unilateral = unilateral ?: false,
        bandLabel = band,
        loadG = loadG,
        supportHeightCm = supportHeightCm,
        tempo = tempo,
        targetRir = targetRir,
        repRangeMin = repRangeMin,
        repRangeMax = repRangeMax,
        substitutedFrom = substitutedFrom?.code,
        rehabSubstitution = rehabSubstitution ?: false,
        note = note,
        provenanceJson = PlanJson.encodeProvenance(provenance),
        sourceItemId = sourceItemId,
    )

fun GeneratedBlock.toEntity(
    planDayId: Long,
    provenance: List<Modification> = emptyList(),
    sourceBlockId: Long? = null,
): PlanBlockEntity =
    PlanBlockEntity(
        planDayId = planDayId,
        position = position,
        kind = kind,
        label = label,
        sets = sets,
        restKind = restKind,
        restSec = restSec,
        restPerRepSec = restPerRepSec,
        emomIntervalSec = emomIntervalSec,
        text = text,
        metaJson = PlanJson.encodeMeta(meta),
        provenanceJson = PlanJson.encodeProvenance(provenance),
        sourceBlockId = sourceBlockId,
    )

fun GeneratedDay.toEntity(
    placement: DayPlacement,
    dayRole: TrainingDayRole? = null,
    provenance: List<Modification> = emptyList(),
): PlanDayEntity =
    PlanDayEntity(
        cycleId = placement.cycleId,
        planVersionId = placement.planVersionId,
        planWeekId = placement.planWeekId,
        layer = placement.layer,
        sessionId = placement.sessionId,
        sourcePlanDayId = placement.sourcePlanDayId,
        date = LocalDateIso.parse(date),
        weekIndex = weekIndex,
        dayType = dayType,
        dayRole = dayRole ?: fallbackDayRole(dayType),
        title = title,
        templateWeek = templateWeek,
        templateDay = templateDay,
        elbowPhase = elbowPhase,
        dipsPhase = dipsPhase,
        notes = notes,
        provenanceJson = PlanJson.encodeProvenance(provenance),
    )

fun GeneratedWeek.toEntity(
    planVersionId: Long,
    cycleId: Long,
    recoveryPhaseId: Long? = null,
): PlanWeekEntity =
    PlanWeekEntity(
        planVersionId = planVersionId,
        cycleId = cycleId,
        weekIndex = weekIndex,
        weekKind = weekKind,
        templateWeek = templateWeek,
        startDate = LocalDateIso.parse(startDate),
        endDate = LocalDateIso.parse(endDate),
        recoveryPhaseId = recoveryPhaseId,
        omittedJson = PlanJson.encodeOmitted(omitted),
    )

/**
 * `Modification` -> `plan_adjustment` (D138). Opseg je najuži koji izmena pominje (serija, stavka, blok), inače
 * opseg same izmene; doza pre/posle ide u `before_json` / `after_json` (procenat u basis points).
 */
fun Modification.toAdjustment(
    target: AdjustmentTarget,
    createdAt: Instant,
    explanation: String? = null,
): PlanAdjustmentEntity =
    PlanAdjustmentEntity(
        sessionId = target.sessionId,
        planVersionId = target.planVersionId,
        scope = adjustmentScope(),
        action = action,
        planDayId = target.planDayId,
        planBlockId = target.planBlockId,
        planItemId = target.planItemId,
        setIndex = this.target.setIndex,
        reasonCode = reason,
        source = changeSource,
        beforeJson = PlanJson.encodeDose(before),
        afterJson = PlanJson.encodeDose(after),
        explanation = explanation,
        createdAt = createdAt,
    )

private fun Modification.adjustmentScope(): AdjustmentScope =
    when {
        target.setIndex != null -> AdjustmentScope.SET
        target.itemIndex != null -> AdjustmentScope.ITEM
        target.blockIndex != null -> AdjustmentScope.BLOCK
        else ->
            when (scope) {
                Scope.SESSION -> AdjustmentScope.SESSION
                Scope.WEEK -> AdjustmentScope.WEEK
                Scope.CYCLE -> AdjustmentScope.CYCLE
                Scope.MACROCYCLE -> AdjustmentScope.MACROCYCLE
            }
    }

// --- entiteti -> engine ---

fun PlanItemEntity.toGeneratedItem(): GeneratedItem =
    GeneratedItem(
        position = position,
        exerciseCode = exerciseOf(exerciseCode),
        baseCode = baseCode,
        baseValue = baseValue,
        pct = pctBp?.let(Basis::toPct),
        plannedPct = plannedPctBp?.let(Basis::toPct),
        reps = reps,
        repsScheme = repsSchemeJson?.let(PlanJson::decodeInts),
        durationSec = durationSec,
        perLeg = perLeg,
        band = bandLabel,
        substitutedFrom = substitutedFrom?.let(::exerciseOf),
        note = note,
        variantCode = variantCode.takeUnless { it == DEFAULT_VARIANT },
        role = role.takeUnless { it == ItemRole.MAIN },
        unilateral = unilateral.takeIf { it },
        loadG = loadG,
        supportHeightCm = supportHeightCm,
        tempo = tempo,
        targetRir = targetRir,
        repRangeMin = repRangeMin,
        repRangeMax = repRangeMax,
        rehabSubstitution = rehabSubstitution.takeIf { it },
    )

fun PlanBlockWithItems.toGeneratedBlock(): GeneratedBlock =
    GeneratedBlock(
        position = block.position,
        kind = block.kind,
        label = block.label,
        sets = block.sets,
        restKind = block.restKind,
        restSec = block.restSec,
        restPerRepSec = block.restPerRepSec,
        emomIntervalSec = block.emomIntervalSec,
        text = block.text,
        meta = PlanJson.decodeMeta(block.metaJson),
        items = items.sortedBy(PlanItemEntity::position).map(PlanItemEntity::toGeneratedItem),
    )

/** `weekKind` je na `plan_week`, ne na danu: pozivalac ga daje iz nedelje kojoj dan pripada. */
fun PlanDayWithBlocks.toGeneratedDay(weekKind: WeekKind): GeneratedDay =
    GeneratedDay(
        date = LocalDateIso.format(day.date),
        weekIndex = day.weekIndex,
        weekKind = weekKind,
        templateWeek = day.templateWeek,
        templateDay = day.templateDay,
        dayType = day.dayType,
        title = day.title,
        elbowPhase = day.elbowPhase,
        dipsPhase = day.dipsPhase,
        notes = day.notes,
        blocks = blocks.sortedBy { it.block.position }.map(PlanBlockWithItems::toGeneratedBlock),
    )

fun PlanWeekEntity.toGeneratedWeek(): GeneratedWeek =
    GeneratedWeek(
        weekIndex = weekIndex,
        weekKind = weekKind,
        templateWeek = templateWeek,
        startDate = LocalDateIso.format(startDate),
        endDate = LocalDateIso.format(endDate),
        omitted = PlanJson.decodeOmitted(omittedJson),
    )

/** Izmene dana, blokova i stavki (`provenance_json`), redom po `seq`. */
fun PlanDayWithBlocks.provenance(): List<Modification> {
    val blockLevel =
        blocks.sortedBy { it.block.position }.flatMap { b ->
            PlanJson.decodeProvenance(b.block.provenanceJson) +
                b.items.sortedBy(PlanItemEntity::position).flatMap { PlanJson.decodeProvenance(it.provenanceJson) }
        }
    return (PlanJson.decodeProvenance(day.provenanceJson) + blockLevel).sortedBy(Modification::seq)
}

fun PlanAdjustmentEntity.beforeDose() = PlanJson.decodeDose(beforeJson)

fun PlanAdjustmentEntity.afterDose() = PlanJson.decodeDose(afterJson)
