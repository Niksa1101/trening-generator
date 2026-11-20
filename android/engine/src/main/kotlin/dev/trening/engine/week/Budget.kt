package dev.trening.engine.week

import dev.trening.engine.catalog.getExercise
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.Dose
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.Modification
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.Scope
import dev.trening.engine.model.WeekDraft
import dev.trening.engine.rules.RuleConfig
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import kotlin.math.floor

/** Neuporedive dimenzije ostaju odvojene; ne izvodi se ekvivalent ponavljanja iz vremena ili tegova. */
data class ExerciseBudget(
    val sets: Int = 0,
    val reps: Int = 0,
    val isometricSec: Int = 0,
    val workSec: Int = 0,
    val restSec: Int = 0,
    val intenseSets: Int = 0,
    val maxLoadG: Int? = null,
    val variants: Set<String> = emptySet(),
    val lowestRir: Int? = null,
) {
    operator fun plus(other: ExerciseBudget) =
        ExerciseBudget(
            sets + other.sets,
            reps + other.reps,
            isometricSec + other.isometricSec,
            workSec + other.workSec,
            restSec + other.restSec,
            intenseSets + other.intenseSets,
            listOfNotNull(maxLoadG, other.maxLoadG).maxOrNull(),
            variants + other.variants,
            listOfNotNull(lowestRir, other.lowestRir).minOrNull(),
        )
}

data class MuscleBudget(
    val directHardSets: Double = 0.0,
    val indirectHardSets: Double = 0.0,
) {
    operator fun plus(other: MuscleBudget) =
        MuscleBudget(directHardSets + other.directHardSets, indirectHardSets + other.indirectHardSets)
}

data class BudgetSummary(
    val byExercise: Map<ExerciseCode, ExerciseBudget>,
    val byFamily: Map<Pattern, ExerciseBudget>,
    val byMuscle: Map<MuscleGroup, MuscleBudget>,
    /** Samo sesije za koje su oba podatka uneta. */
    val sessionRpeMinutes: Int? = null,
)

data class BudgetReport(
    val daily: Map<LocalDate, BudgetSummary>,
    val weekly: BudgetSummary,
)

data class SessionEffort(
    val rpe: Int,
    val minutes: Int,
) {
    init {
        require(rpe in 1..10 && minutes >= 0)
    }
}

private fun itemSets(
    item: GeneratedItem,
    block: GeneratedBlock,
): Int = item.repsScheme?.size ?: (block.sets ?: 1).coerceAtLeast(0)

private fun itemReps(
    item: GeneratedItem,
    sets: Int,
): Int = item.repsScheme?.sum() ?: ((item.reps ?: 0) * sets)

private fun measurable(
    item: GeneratedItem,
    sets: Int,
): Boolean = itemReps(item, sets) > 0 || (item.durationSec ?: 0) * sets > 0

private fun contribution(
    item: GeneratedItem,
    block: GeneratedBlock,
): ExerciseBudget {
    val sets = itemSets(item, block)
    if (!measurable(item, sets)) return ExerciseBudget()
    val interval = block.emomIntervalSec
    val duration = (item.durationSec ?: 0) * sets
    val work = if (duration > 0) duration else (block.meta[MetaKeys.WORK_SEC]?.jsonPrimitive?.intOrNull ?: 0) * sets
    val rest =
        when {
            interval != null -> (interval * sets - work).coerceAtLeast(0)
            block.restSec != null -> block.restSec * (sets - 1).coerceAtLeast(0)
            else -> 0
        }
    val intense =
        if ((item.targetRir ?: Int.MAX_VALUE) <= 2 ||
            block.kind in setOf(BlockKind.HIIT, BlockKind.MYO, BlockKind.PENALTY)
        ) {
            sets
        } else {
            0
        }
    return ExerciseBudget(
        sets = sets,
        reps = itemReps(item, sets),
        isometricSec = duration,
        workSec = work,
        restSec = rest,
        intenseSets = intense,
        maxLoadG = item.loadG,
        variants = setOfNotNull(item.variantCode),
        lowestRir = item.targetRir,
    )
}

private fun summary(
    days: List<DraftDay>,
    effort: Map<LocalDate, SessionEffort>,
): BudgetSummary {
    val byExercise = mutableMapOf<ExerciseCode, ExerciseBudget>()
    val byFamily = mutableMapOf<Pattern, ExerciseBudget>()
    val byMuscle = mutableMapOf<MuscleGroup, MuscleBudget>()
    for (day in days) {
        for (block in day.blocks) {
            for (item in block.items) {
                val sets = itemSets(item, block)
                if (!measurable(item, sets)) continue // tekstualni rehab i ABS/HIIT placeholder nisu izmisljena doza
                val exercise = getExercise(item.exerciseCode)
                val dose = contribution(item, block)
                byExercise[item.exerciseCode] = (byExercise[item.exerciseCode] ?: ExerciseBudget()) + dose
                exercise.pattern?.let { byFamily[it] = (byFamily[it] ?: ExerciseBudget()) + dose }
                // EMOM/HIIT interval nije puna hipertrofijska serija; procena je namerno gruba.
                val hard = dose.intenseSets * if (block.kind in setOf(BlockKind.EMOM, BlockKind.HIIT)) 0.5 else 1.0
                for (muscle in exercise.directMuscles) {
                    byMuscle[muscle] = (byMuscle[muscle] ?: MuscleBudget()) + MuscleBudget(directHardSets = hard)
                }
                for (muscle in exercise.indirectMuscles) {
                    byMuscle[muscle] =
                        (byMuscle[muscle] ?: MuscleBudget()) + MuscleBudget(indirectHardSets = hard * 0.5)
                }
            }
        }
    }
    val rpeMinutes =
        effort.filterKeys { date -> days.any { it.date == date } }.values.takeIf { it.isNotEmpty() }?.sumOf {
            it.rpe *
                it.minutes
        }
    return BudgetSummary(byExercise.toMap(), byFamily.toMap(), byMuscle.toMap(), rpeMinutes)
}

fun countBudget(
    draft: WeekDraft,
    effort: Map<LocalDate, SessionEffort> = emptyMap(),
): BudgetReport =
    BudgetReport(
        daily = draft.days.associate { day -> day.date to summary(listOf(day), effort) },
        weekly = summary(draft.days, effort),
    )

data class BudgetLimits(
    /** Stvarno tolerisana prethodna nedelja, a ne ekstremni neizvrseni plan. */
    val toleratedWeek: WeekDraft? = null,
    val elbowMode: Boolean = false,
    val previousTolerated: Boolean = false,
    val missedWeek: Boolean = false,
)

data class BudgetOutcome(
    val draft: WeekDraft,
    val report: BudgetReport,
    val modifications: List<Modification>,
)

/** Korak 8: sve redukcije su konzervativne; finalni validator ostaje poslednji autoritet. */
fun limitBudget(
    draft: WeekDraft,
    limits: BudgetLimits,
    config: RuleConfig,
): BudgetOutcome {
    val baseline = limits.toleratedWeek?.let(::countBudget)?.weekly
    val previousByExercise = baseline?.byExercise.orEmpty()
    val previousByFamily = baseline?.byFamily.orEmpty()
    val previousDays = limits.toleratedWeek?.days.orEmpty()
    val previousBlocks = mutableMapOf<ExerciseCode, Pair<GeneratedItem, GeneratedBlock>>()
    for (day in previousDays) {
        for (block in day.blocks) {
            for (item in block.items) {
                previousBlocks.putIfAbsent(item.exerciseCode, item to block)
            }
        }
    }
    val consumed = mutableMapOf<ExerciseCode, Int>()
    val consumedDuration = mutableMapOf<ExerciseCode, Int>()
    val familyConsumed = mutableMapOf<Pattern, Int>()
    val changes = mutableListOf<Modification>()

    fun record(
        day: DraftDay,
        block: GeneratedBlock,
        item: GeneratedItem,
        before: GeneratedItem,
        after: GeneratedItem?,
        reason: ReasonCode,
    ) {
        fun add(
            action: AdjustmentAction,
            old: Dose?,
            new: Dose?,
            args: Map<String, String> = emptyMap(),
        ) {
            changes +=
                Modification(
                    seq = (draft.modifications.maxOfOrNull { it.seq } ?: 0) + changes.size + 1,
                    stage =
                        if (reason ==
                            ReasonCode.PROGRESSION_ONE_DIMENSION
                        ) {
                            PipelineStage.PROGRESSION
                        } else {
                            PipelineStage.BUDGET
                        },
                    reason = reason,
                    source = RuleRef(config.id, "budget.${reason.code}"),
                    target =
                        ItemRef(
                            day.date,
                            day.weekIndex,
                            block.position,
                            item.position,
                            exercise = item.exerciseCode,
                        ),
                    before = old,
                    after = new,
                    scope = Scope.WEEK,
                    requiresConfirmation = false,
                    action = action,
                    args = args,
                )
        }
        if (after == null) {
            add(
                AdjustmentAction.REMOVE_ITEM,
                Dose(reps = before.reps, repsScheme = before.repsScheme, durationSec = before.durationSec),
                null,
            )
            return
        }
        if (before.reps != after.reps || before.repsScheme != after.repsScheme ||
            before.durationSec != after.durationSec
        ) {
            add(
                AdjustmentAction.REDUCE_REPS,
                Dose(reps = before.reps, repsScheme = before.repsScheme, durationSec = before.durationSec),
                Dose(reps = after.reps, repsScheme = after.repsScheme, durationSec = after.durationSec),
            )
        }
        if (before.loadG != after.loadG) {
            add(AdjustmentAction.CHANGE_LOAD, Dose(loadG = before.loadG), Dose(loadG = after.loadG))
        }
        if (before.variantCode != after.variantCode) {
            add(
                AdjustmentAction.CHANGE_VARIANT,
                null,
                null,
                mapOf("from" to (before.variantCode ?: "std"), "to" to (after.variantCode ?: "std")),
            )
        }
    }

    fun recordBlock(
        day: DraftDay,
        before: GeneratedBlock,
        after: GeneratedBlock,
    ) {
        fun add(
            action: AdjustmentAction,
            old: Dose,
            new: Dose,
        ) {
            changes +=
                Modification(
                    seq = (draft.modifications.maxOfOrNull { it.seq } ?: 0) + changes.size + 1,
                    stage = PipelineStage.PROGRESSION,
                    reason = ReasonCode.PROGRESSION_ONE_DIMENSION,
                    source = RuleRef(config.id, "budget.oneDimension"),
                    target = ItemRef(day.date, day.weekIndex, before.position),
                    before = old,
                    after = new,
                    scope = Scope.WEEK,
                    requiresConfirmation = false,
                    action = action,
                )
        }
        if (before.sets != after.sets) {
            add(AdjustmentAction.REDUCE_SETS, Dose(sets = before.sets), Dose(sets = after.sets))
        }
        if (before.restSec != after.restSec) {
            add(AdjustmentAction.EXTEND_REST, Dose(restSec = before.restSec), Dose(restSec = after.restSec))
        }
    }

    val days =
        draft.days.mapIndexed { dayIndex, day ->
            val dailyConsumed = mutableMapOf<Pattern, Int>()
            val priorDailyFamily =
                previousDays
                    .getOrNull(
                        dayIndex,
                    )?.let { summary(listOf(it), emptyMap()).byFamily }
                    .orEmpty()
            day.copy(
                blocks =
                    day.blocks.mapNotNull { block ->
                        val earlier = block.items.firstNotNullOfOrNull { previousBlocks[it.exerciseCode] }
                        val previousItem = earlier?.first
                        val previousBlock = earlier?.second
                        val proposedSets = block.sets ?: 1
                        val priorSets = previousBlock?.sets ?: 1
                        val repsUp =
                            previousItem != null &&
                                block.items.any {
                                    it.reps != null &&
                                        it.reps > (previousBlocks[it.exerciseCode]?.first?.reps ?: Int.MAX_VALUE)
                                }
                        val loadUp =
                            block.items.any {
                                it.loadG != null &&
                                    it.loadG > (previousBlocks[it.exerciseCode]?.first?.loadG ?: 0)
                            }
                        val setsUp = proposedSets > priorSets
                        val densityUp =
                            previousBlock?.restSec != null && block.restSec != null &&
                                block.restSec < previousBlock.restSec
                        val freeze = !limits.previousTolerated || limits.missedWeek
                        val cappedSets =
                            if ((setsUp && (repsUp || loadUp || densityUp)) ||
                                freeze
                            ) {
                                minOf(proposedSets, priorSets)
                            } else {
                                proposedSets
                            }
                        val cappedRest =
                            if (densityUp || freeze) {
                                listOfNotNull(block.restSec, previousBlock?.restSec).maxOrNull()
                            } else {
                                block.restSec
                            }
                        val workingBlock =
                            block.copy(
                                sets =
                                    if (block.sets ==
                                        null
                                    ) {
                                        null
                                    } else {
                                        cappedSets
                                    },
                                restSec = cappedRest,
                            )
                        if (workingBlock != block) recordBlock(day, block, workingBlock)
                        val nextItems =
                            workingBlock.items.mapNotNull { original ->
                                val exercise = getExercise(original.exerciseCode)
                                val prior = previousByExercise[original.exerciseCode]
                                val pattern = exercise.pattern
                                val priorFamily = pattern?.let(previousByFamily::get)
                                val sets = itemSets(original, workingBlock)
                                if (!measurable(original, sets)) return@mapNotNull original
                                val noBase = prior == null || !limits.previousTolerated
                                val fraction =
                                    if (!limits.missedWeek &&
                                        !noBase
                                    ) {
                                        1.0 + config.elbow.weeklyGrowthCapFraction
                                    } else {
                                        1.0
                                    }
                                val exerciseCap =
                                    when {
                                        noBase -> 5
                                        limits.elbowMode -> floor(prior.reps * fraction).toInt()
                                        else -> Int.MAX_VALUE
                                    }
                                val familyCap =
                                    if (priorFamily == null ||
                                        noBase
                                    ) {
                                        Int.MAX_VALUE
                                    } else {
                                        floor(priorFamily.reps * fraction).toInt()
                                    }
                                val dailyPrior = pattern?.let(priorDailyFamily::get)
                                val dailyFamilyCap =
                                    if (dailyPrior == null ||
                                        noBase
                                    ) {
                                        Int.MAX_VALUE
                                    } else {
                                        floor(dailyPrior.reps * fraction).toInt()
                                    }
                                val remaining =
                                    minOf(
                                        (exerciseCap - (consumed[original.exerciseCode] ?: 0)).coerceAtLeast(0),
                                        (familyCap - (pattern?.let { familyConsumed[it] } ?: 0)).coerceAtLeast(0),
                                        (dailyFamilyCap - (pattern?.let { dailyConsumed[it] } ?: 0)).coerceAtLeast(0),
                                    )
                                val durationCap = if (noBase) 30 else floor(prior.isometricSec * fraction).toInt()
                                val durationRemaining =
                                    (durationCap - (consumedDuration[original.exerciseCode] ?: 0))
                                        .coerceAtLeast(
                                            0,
                                        )
                                val capped =
                                    when {
                                        original.reps != null ->
                                            original.copy(
                                                reps = minOf(original.reps, remaining / sets.coerceAtLeast(1)),
                                            )
                                        original.repsScheme != null -> {
                                            var available = remaining
                                            original.copy(
                                                repsScheme =
                                                    original.repsScheme.map { n ->
                                                        minOf(n, available).also {
                                                            available -=
                                                                it
                                                        }
                                                    },
                                            )
                                        }
                                        original.durationSec != null ->
                                            original.copy(
                                                durationSec =
                                                    minOf(
                                                        original.durationSec,
                                                        durationRemaining / sets.coerceAtLeast(1),
                                                    ),
                                            )
                                        else -> original
                                    }
                                if (!measurable(capped, sets)) {
                                    record(
                                        day,
                                        workingBlock,
                                        original,
                                        original,
                                        null,
                                        if (limits.elbowMode) ReasonCode.WEEKLY_GROWTH_CAP else ReasonCode.BUDGET_CAP,
                                    )
                                    return@mapNotNull null
                                }
                                val final =
                                    if (prior !=
                                        null
                                    ) {
                                        oneDimension(capped, prior, workingBlock, limits)
                                    } else {
                                        capped.copy(loadG = null, variantCode = null)
                                    }
                                val reason =
                                    when {
                                        final != capped -> ReasonCode.PROGRESSION_ONE_DIMENSION
                                        final != original && limits.elbowMode -> ReasonCode.WEEKLY_GROWTH_CAP
                                        else -> ReasonCode.BUDGET_CAP
                                    }
                                if (final != original) record(day, workingBlock, original, original, final, reason)
                                val used = itemReps(final, sets)
                                consumed[original.exerciseCode] = (consumed[original.exerciseCode] ?: 0) + used
                                consumedDuration[original.exerciseCode] =
                                    (consumedDuration[original.exerciseCode] ?: 0) + (final.durationSec ?: 0) * sets
                                pattern?.let { familyConsumed[it] = (familyConsumed[it] ?: 0) + used }
                                pattern?.let { dailyConsumed[it] = (dailyConsumed[it] ?: 0) + used }
                                final
                            }
                        if (nextItems.isEmpty() &&
                            block.items.isNotEmpty()
                        ) {
                            null
                        } else {
                            workingBlock.copy(items = nextItems)
                        }
                    },
            )
        }
    val adjusted = draft.copy(days = days, modifications = draft.modifications + changes)
    return BudgetOutcome(adjusted, countBudget(adjusted), changes)
}

/** Reps, serije, teret/varijanta i gustina: prvi rast ostaje, ostali se vracaju na tolerisani nivo. */
private fun oneDimension(
    item: GeneratedItem,
    prior: ExerciseBudget,
    block: GeneratedBlock,
    limits: BudgetLimits,
): GeneratedItem {
    if (!limits.previousTolerated ||
        limits.missedWeek
    ) {
        return item.copy(loadG = prior.maxLoadG, variantCode = prior.variants.firstOrNull())
    }
    val repsUp = itemReps(item, itemSets(item, block)) > prior.reps
    val loadUp =
        (item.loadG ?: 0) > (prior.maxLoadG ?: 0) || (item.variantCode != null && item.variantCode !in prior.variants)
    return if (repsUp && loadUp) item.copy(loadG = prior.maxLoadG, variantCode = prior.variants.firstOrNull()) else item
}
