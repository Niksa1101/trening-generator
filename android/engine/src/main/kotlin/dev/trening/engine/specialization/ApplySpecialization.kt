package dev.trening.engine.specialization

import dev.trening.engine.catalog.Tissue
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.AccessoryState
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.DayType
import dev.trening.engine.model.Dose
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.Modification
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.Scope
import dev.trening.engine.model.SpecPriority
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekDraft
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.setFormulas
import dev.trening.engine.model.with
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.validation.itemLimits
import kotlinx.serialization.json.encodeToJsonElement
import java.time.DayOfWeek
import java.time.LocalDate

private val declineExercise = getExercise(ExerciseCode.DECLINE_SKLEK)
private val inclineExercises = setOf(ExerciseCode.INCLINE_SKLEK, ExerciseCode.USKI_INCLINE_SKLEK)
private val elbowTissues = setOf(Tissue.ELBOW_OUTER, Tissue.ELBOW_INNER, Tissue.ELBOW_POSTERIOR)

/** Pipeline step 6. Later recovery, weekly limits and final validation can further lower the dose. */
fun applySpecialization(
    draft: WeekDraft,
    input: SpecializationInput,
    config: RuleConfig,
): SpecializationOutcome {
    val observations = mutableListOf<Modification>()
    val rebalanced = rebalanceIncline(draft, input, config, observations)
    val days = placeLateralRaise(rebalanced, draft.weekKind, input, config, observations)
    val previousSeq = draft.modifications.maxOfOrNull { it.seq } ?: 0
    val modifications =
        observations
            .flatMap { change ->
                val weekOmission = change.target.date == null && change.action == AdjustmentAction.REMOVE_ITEM
                if (input.lateralRaise?.offerCalibration == true && weekOmission) {
                    days
                        .filter { it.dayType == DayType.UPPER }
                        .map { day ->
                            change.copy(target = change.target.copy(date = day.date))
                        }.ifEmpty { listOf(change) }
                } else {
                    listOf(change)
                }
            }.mapIndexed { index, change -> change.copy(seq = previousSeq + index + 1) }
    return SpecializationOutcome(
        draft = if (days == draft.days) draft else draft.copy(days = days),
        modifications = modifications,
    )
}

private fun rebalanceIncline(
    draft: WeekDraft,
    input: SpecializationInput,
    config: RuleConfig,
    observations: MutableList<Modification>,
): List<DraftDay> {
    if (draft.weekKind != WeekKind.TRENING || !input.develops(MuscleGroup.CHEST_UPPER)) return draft.days
    val candidates = auxiliaryIncline(draft.days, input)
    if (candidates.isEmpty() && draft.days.none { day -> day.blocks.any { it.items.isNotEmpty() } }) {
        return draft.days
    }

    val rules = config.specialization
    val ratio =
        if (input.goal == Goal.IZGLED) {
            rules.inclineReductionMaxFraction
        } else {
            rules.inclineReductionMinFraction
        }.coerceIn(0.0, 1.0)
    val total = candidates.sumOf { it.reps * it.sets }
    val maximum = if (input.elbowMode) total else (total - 1).coerceAtLeast(0)
    val reduction = minOf((total * ratio).toInt(), maximum)
    val edits = mutableMapOf<Pair<LocalDate, Int>, GeneratedBlock?>()
    var credit = RebalanceBudget()
    for (candidate in candidates) {
        val key = candidate.day.date to candidate.block.position
        val block = if (edits.containsKey(key)) edits[key] ?: continue else candidate.block
        val item = block.items.firstOrNull { it.position == candidate.item.position } ?: continue
        val reduced = reduceIncline(block, item, candidate, reduction - credit.reps) ?: continue
        credit += reduced.credit
        edits[key] = reduced.block
        observations +=
            specializationChange(
                config,
                candidate.day,
                block,
                item,
                ReasonCode.INCLINE_REDUCED,
                reduced.action,
                before = accessoryDose(block, item),
                after = reduced.item?.let { accessoryDose(requireNotNull(reduced.block), it) },
            )
    }

    val reducedDays =
        draft.days.map { day ->
            day.copy(
                blocks =
                    day.blocks.mapNotNull { block ->
                        val key = day.date to block.position
                        if (edits.containsKey(key)) edits[key]?.rebuildComposition() else block
                    },
            )
        }
    return addDecline(reducedDays, input, config, credit, observations)
}

private fun addDecline(
    days: List<DraftDay>,
    input: SpecializationInput,
    config: RuleConfig,
    credit: RebalanceBudget,
    observations: MutableList<Modification>,
): List<DraftDay> {
    // Existing decline counts toward the target, including work inside Letnji circuits and pyramids.
    if (days.any { day -> day.blocks.any { block -> block.items.any { it.exerciseCode == declineExercise.code } } }) {
        return days
    }
    val slots = declineSlots(days, input)
    val range = config.specialization.decline
    val exposureCount = minOf(range.exposuresPerWeek, config.specialization.exposuresPerWeekMax, 2)
    if (exposureCount <= 0) return days
    val progress = input.accessories.firstOrNull { it.exercise == declineExercise.code }
    val confirmedHeight = progress?.supportHeightCm?.takeIf { it > 0 }
    val usableHeights = input.supportHeightsCm
    val omission =
        when {
            !input.equipment.containsAll(declineExercise.equipment) || usableHeights?.isEmpty() == true ->
                ReasonCode.SPEC_NO_EQUIPMENT
            confirmedHeight != null && usableHeights != null && confirmedHeight !in usableHeights ->
                ReasonCode.SPEC_NO_EQUIPMENT
            progress?.state == AccessoryState.PAUSED || input.safety?.hardStop == true -> ReasonCode.ACCESSORY_OMITTED
            else -> null
        }
    if (omission != null) {
        observations += omittedAccessory(config, days.firstOrNull()?.weekIndex, declineExercise.code, omission)
        return days
    }
    var left = credit
    val additions = mutableMapOf<LocalDate, GeneratedBlock>()
    var hasSafeSlot = false
    for (day in slots) {
        if (additions.size >= exposureCount) break
        val safety = input.safety ?: SafetyConstraints()
        val activeElbow =
            input.elbowMode || day.elbowPhase != null || day.dipsPhase != null ||
                safety.elbowPhase != null || safety.dipsPhase != null
        val supported =
            safety.tolerated.any {
                it.exercise == declineExercise.code && ((it.repsPerSet ?: 0) > 0 || (it.totalPerSession ?: 0) > 0)
            }
        if (activeElbow && (!supported || confirmedHeight == null)) continue
        val supportHeight = confirmedHeight ?: usableHeights?.minOrNull()
        if (safety.forbids(declineExercise.code, BlockKind.RAVNE) ||
            !declineExercise.isAllowedIn(day.elbowPhase, day.dipsPhase)
        ) {
            continue
        }
        hasSafeSlot = true
        val start =
            GeneratedItem(
                position = 0,
                exerciseCode = declineExercise.code,
                perLeg = false,
                role = ItemRole.ACCESSORY,
                targetRir = range.rirMax,
                supportHeightCm = supportHeight,
                variantCode = progress?.variantCode ?: "std".takeIf { usableHeights != null },
                tempo = progress?.tempo,
                band = progress?.band,
                unilateral = progress?.unilateral,
            )
        val caps = itemLimits(start, safety)
        val elbowLoad = elbowLoadPerRep(declineExercise.code).coerceAtLeast(1)
        val maxSets =
            minOf(
                range.setsMax,
                progress?.sets ?: range.setsMin,
                left.sets,
                left.elbowSets / elbowLoad,
                if (activeElbow) range.setsMin else range.setsMax,
                if (range.rirMax <= 2) left.hardSets else Int.MAX_VALUE,
            )
        val availableReps = minOf(left.reps, left.elbowLoad / elbowLoad, caps.totalPerSession ?: Int.MAX_VALUE)
        val sets = minOf(maxSets, availableReps / range.repsMin)
        if (sets < range.setsMin) continue
        val reps =
            minOf(
                progress?.targetReps ?: progress?.reps ?: range.repsMin,
                progress?.reps ?: range.repsMax,
                range.repsMax,
                availableReps / sets,
                caps.repsPerSet ?: Int.MAX_VALUE,
            )
        if (reps < range.repsMin) continue
        val item = start.copy(reps = reps, repRangeMin = range.repsMin, repRangeMax = reps)
        val block = accessoryBlock(day, item, sets, range.restSecMax)
        left -= budgetFor(item, reps * sets, sets)
        additions[day.date] = block
        observations +=
            specializationChange(
                config,
                day,
                block,
                item,
                ReasonCode.SPEC_DECLINE_ADDED,
                AdjustmentAction.ADD_ITEM,
                after = accessoryDose(block, item),
            )
    }
    if (additions.isEmpty()) {
        val reason = if (hasSafeSlot || slots.isEmpty()) ReasonCode.SPEC_NO_BUDGET else ReasonCode.ACCESSORY_OMITTED
        observations += omittedAccessory(config, days.firstOrNull()?.weekIndex, declineExercise.code, reason)
    }
    return days.map { day -> additions[day.date]?.let { day.copy(blocks = day.blocks + it) } ?: day }
}

private fun declineSlots(
    days: List<DraftDay>,
    input: SpecializationInput,
): List<DraftDay> {
    val upper = days.filter { it.dayType == DayType.UPPER && it.weekKind == WeekKind.TRENING }
    val saturday =
        upper.firstOrNull { day ->
            day.date.dayOfWeek == DayOfWeek.SATURDAY && day.date in input.extraRecoveryDays
        }
    val monday = upper.firstOrNull { it.date.dayOfWeek == DayOfWeek.MONDAY }
    val thursday = upper.firstOrNull { it.date.dayOfWeek == DayOfWeek.THURSDAY }
    val otherVolumeDays =
        upper
            .filter { it.date.dayOfWeek !in setOf(DayOfWeek.THURSDAY, DayOfWeek.SATURDAY, DayOfWeek.MONDAY) }
            .filter { it.role == TrainingDayRole.VOLUME_HYPERTROPHY }
            .sortedBy { it.date }
    return listOfNotNull(thursday, saturday, monday) + otherVolumeDays
}

private fun auxiliaryIncline(
    days: List<DraftDay>,
    input: SpecializationInput,
): List<InclineCandidate> =
    days
        .filter { it.dayType == DayType.UPPER && it.weekKind == WeekKind.TRENING }
        .sortedBy { it.date }
        .flatMap { day ->
            day.blocks.flatMap blocks@{ block ->
                if (block.kind !in setOf(BlockKind.RAVNE, BlockKind.SUPERSET, BlockKind.KOMPLEKS, BlockKind.TEMPO)) {
                    return@blocks emptyList()
                }
                block.items.mapNotNull { item ->
                    val reps = item.reps?.takeIf { it > 0 } ?: return@mapNotNull null
                    val sets = block.sets?.takeIf { it > 0 } ?: return@mapNotNull null
                    val auxiliary =
                        when (item.role) {
                            ItemRole.ACCESSORY, ItemRole.OPTIONAL -> true
                            null -> input.goal == Goal.IZGLED || day.role == TrainingDayRole.VOLUME_HYPERTROPHY
                            else -> false
                        }
                    if (item.exerciseCode in inclineExercises && item.rehabSubstitution != true && auxiliary) {
                        InclineCandidate(day, block, item, reps, sets)
                    } else {
                        null
                    }
                }
            }
        }

private data class InclineCandidate(
    val day: DraftDay,
    val block: GeneratedBlock,
    val item: GeneratedItem,
    val reps: Int,
    val sets: Int,
)

private data class InclineEdit(
    val block: GeneratedBlock?,
    val item: GeneratedItem?,
    val credit: RebalanceBudget,
    val action: AdjustmentAction,
)

private data class RebalanceBudget(
    val reps: Int = 0,
    val sets: Int = 0,
    val elbowLoad: Int = 0,
    val elbowSets: Int = 0,
    val hardSets: Int = 0,
) {
    operator fun plus(other: RebalanceBudget) =
        RebalanceBudget(
            reps + other.reps,
            sets + other.sets,
            elbowLoad + other.elbowLoad,
            elbowSets + other.elbowSets,
            hardSets + other.hardSets,
        )

    operator fun minus(other: RebalanceBudget) =
        RebalanceBudget(
            reps - other.reps,
            sets - other.sets,
            elbowLoad - other.elbowLoad,
            elbowSets - other.elbowSets,
            hardSets - other.hardSets,
        )
}

private fun budgetFor(
    item: GeneratedItem,
    reps: Int,
    sets: Int,
): RebalanceBudget {
    val elbowLoad = elbowLoadPerRep(item.exerciseCode)
    return RebalanceBudget(reps, sets, reps * elbowLoad, sets * elbowLoad, if ((item.targetRir ?: 3) <= 2) sets else 0)
}

private fun reduceIncline(
    block: GeneratedBlock,
    item: GeneratedItem,
    candidate: InclineCandidate,
    remainingReps: Int,
): InclineEdit? {
    val dose = candidate.reps * candidate.sets
    if (remainingReps <= 0) return null
    if (remainingReps >= dose) {
        return InclineEdit(
            block = block.copy(items = block.items - item).takeIf { it.items.isNotEmpty() },
            item = null,
            credit = budgetFor(item, dose, candidate.sets),
            action = if (block.items.size == 1) AdjustmentAction.REMOVE_BLOCK else AdjustmentAction.REMOVE_ITEM,
        )
    }
    val removedSets = remainingReps / candidate.reps
    if (block.items.size == 1 && removedSets > 0) {
        val removed = removedSets * candidate.reps
        return InclineEdit(
            block = block.copy(sets = candidate.sets - removedSets),
            item = item,
            credit = budgetFor(item, removed, removedSets),
            action = AdjustmentAction.REDUCE_SETS,
        )
    }
    val reps = (candidate.reps - remainingReps / candidate.sets).coerceAtLeast(1)
    if (reps == candidate.reps) return null
    val adjusted =
        item.copy(
            reps = reps,
            pct = item.pct?.let { pct -> minOf(pct, reps.toDouble() / (item.baseValue ?: candidate.reps)) },
            repRangeMin = item.repRangeMin?.coerceAtMost(reps),
            repRangeMax = item.repRangeMax?.coerceAtMost(reps),
        )
    val removed = (candidate.reps - reps) * candidate.sets
    return InclineEdit(
        block = block.copy(items = block.items.map { if (it == item) adjusted else it }),
        item = adjusted,
        credit = budgetFor(item, removed, 0),
        action = AdjustmentAction.REDUCE_REPS,
    )
}

internal fun GeneratedBlock.rebuildComposition(): GeneratedBlock {
    val straight = items.size == 1 && (kind == BlockKind.KOMPLEKS || kind == BlockKind.SUPERSET)
    val formulas =
        meta.setFormulas?.let { byPosition ->
            items
                .mapIndexedNotNull {
                    index,
                    item,
                    ->
                    byPosition[item.position.toString()]?.let { index.toString() to it }
                }.toMap()
        }
    return copy(
        kind = if (straight) BlockKind.RAVNE else kind,
        label = if (straight) null else label,
        items = items.mapIndexed { index, item -> item.copy(position = index) },
        meta = formulas?.let { meta.with(MetaKeys.SET_FORMULAS, EngineJson.encodeToJsonElement(it)) } ?: meta,
    )
}

private fun elbowLoadPerRep(exercise: ExerciseCode): Int =
    getExercise(exercise).tissues.filter { it.tissue in elbowTissues }.sumOf { it.level.ordinal + 1 }

internal fun SpecializationInput.develops(muscle: MuscleGroup): Boolean =
    targets.any { it.muscle == muscle && it.priority != SpecPriority.MAINTAIN }

internal fun accessoryBlock(
    day: DraftDay,
    item: GeneratedItem,
    sets: Int,
    restSec: Int,
): GeneratedBlock =
    GeneratedBlock(
        position = (day.blocks.maxOfOrNull { it.position } ?: -1) + 1,
        kind = BlockKind.RAVNE,
        restKind = RestKind.FIKSNA,
        restSec = restSec,
        sets = sets,
        items = listOf(item),
    )

internal fun accessoryDose(
    block: GeneratedBlock,
    item: GeneratedItem,
): Dose =
    Dose(
        sets = block.sets,
        reps = item.reps,
        pct = item.pct,
        restSec = block.restSec,
        rir = item.targetRir,
        exercise = item.exerciseCode,
        supportHeightCm = item.supportHeightCm,
        loadG = item.loadG,
    )

internal fun specializationChange(
    config: RuleConfig,
    day: DraftDay,
    block: GeneratedBlock,
    item: GeneratedItem,
    reason: ReasonCode,
    action: AdjustmentAction,
    before: Dose? = null,
    after: Dose? = null,
): Modification =
    Modification(
        seq = 0,
        stage = PipelineStage.SPECIALIZATION,
        reason = reason,
        source = RuleRef(config.id, "specialization.${reason.code}"),
        target = ItemRef(day.date, day.weekIndex, block.position, item.position, exercise = item.exerciseCode),
        before = before,
        after = after,
        scope = Scope.WEEK,
        requiresConfirmation = false,
        action = action,
    )

internal fun omittedAccessory(
    config: RuleConfig,
    weekIndex: Int?,
    exercise: ExerciseCode,
    reason: ReasonCode,
): Modification =
    Modification(
        seq = 0,
        stage = PipelineStage.SPECIALIZATION,
        reason = reason,
        source = RuleRef(config.id, "specialization.${reason.code}"),
        target = ItemRef(weekIndex = weekIndex, exercise = exercise),
        scope = Scope.WEEK,
        requiresConfirmation = false,
        action = AdjustmentAction.REMOVE_ITEM,
    )
