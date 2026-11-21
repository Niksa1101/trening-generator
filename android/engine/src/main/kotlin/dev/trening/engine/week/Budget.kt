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
import dev.trening.engine.model.duration
import dev.trening.engine.model.outerSets
import dev.trening.engine.model.repetitions
import dev.trening.engine.model.schemeUsesSets
import dev.trening.engine.model.syncSchemeMeta
import dev.trening.engine.model.trimScheme
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.validation.PYRAMID_KINDS
import dev.trening.engine.validation.roundedScheme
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

private fun GeneratedBlock.measurable(item: GeneratedItem): Boolean = repetitions(item) > 0 || duration(item) > 0

private fun contribution(
    item: GeneratedItem,
    block: GeneratedBlock,
): ExerciseBudget {
    val sets = block.outerSets(item)
    if (!block.measurable(item)) return ExerciseBudget()
    val interval = block.emomIntervalSec
    val duration = block.duration(item)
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
        reps = block.repetitions(item),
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
                if (!block.measurable(item)) continue // tekstualni rehab i ABS/HIIT placeholder nisu izmisljena doza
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
    val proposedByExercise = countBudget(draft).weekly.byExercise
    val previousBlocks = previousDays.flatMap { it.blocks }
    val freeze = !limits.previousTolerated || limits.missedWeek
    val fraction = if (freeze) 1.0 else 1.0 + config.elbow.weeklyGrowthCapFraction
    val budgetReason = if (limits.elbowMode) ReasonCode.WEEKLY_GROWTH_CAP else ReasonCode.BUDGET_CAP
    val consumed = mutableMapOf<ExerciseCode, Int>()
    val consumedDuration = mutableMapOf<ExerciseCode, Int>()
    val familyConsumed = mutableMapOf<Pattern, Int>()
    val changes = mutableListOf<Modification>()

    fun record(
        day: DraftDay,
        block: GeneratedBlock,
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
                            before.position,
                            exercise = before.exerciseCode,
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
        reason: ReasonCode,
    ) {
        fun add(
            action: AdjustmentAction,
            old: Dose,
            new: Dose,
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
                    target = ItemRef(day.date, day.weekIndex, before.position),
                    before = old,
                    after = new,
                    scope = Scope.WEEK,
                    requiresConfirmation = false,
                    action = action,
                    args = args,
                )
        }
        if (before.sets != after.sets) {
            add(AdjustmentAction.REDUCE_SETS, Dose(sets = before.sets), Dose(sets = after.sets))
        }
        if (before.restSec != after.restSec) {
            add(AdjustmentAction.EXTEND_REST, Dose(restSec = before.restSec), Dose(restSec = after.restSec))
        }
        if (before.emomIntervalSec != after.emomIntervalSec) {
            add(
                AdjustmentAction.EXTEND_REST,
                Dose(restSec = before.emomIntervalSec),
                Dose(restSec = after.emomIntervalSec),
                mapOf("timing" to "emom_interval_sec"),
            )
        }
    }

    val days =
        draft.days.mapIndexed { dayIndex, day ->
            val dailyConsumed = mutableMapOf<Pattern, Int>()
            val priorDay = previousDays.getOrNull(dayIndex)
            val priorDailyFamily = priorDay?.let { summary(listOf(it), emptyMap()).byFamily }.orEmpty()

            fun charge(
                block: GeneratedBlock,
                item: GeneratedItem,
                factor: Int,
            ) {
                val exercise = item.exerciseCode
                val reps = block.repetitions(item) * factor
                consumed[exercise] = consumed.getOrDefault(exercise, 0) + reps
                consumedDuration[exercise] = consumedDuration.getOrDefault(exercise, 0) + block.duration(item) * factor
                getExercise(exercise).pattern?.let { pattern ->
                    familyConsumed[pattern] = familyConsumed.getOrDefault(pattern, 0) + reps
                    dailyConsumed[pattern] = dailyConsumed.getOrDefault(pattern, 0) + reps
                }
            }

            fun remainingReps(item: GeneratedItem): Int {
                val prior = previousByExercise[item.exerciseCode]
                val exerciseCap =
                    when {
                        prior == null || !limits.previousTolerated -> 5
                        limits.elbowMode || limits.missedWeek -> floor(prior.reps * fraction).toInt()
                        else -> Int.MAX_VALUE
                    }
                val pattern =
                    getExercise(item.exerciseCode).pattern
                        ?: return (exerciseCap - consumed.getOrDefault(item.exerciseCode, 0)).coerceAtLeast(0)
                val familyCap = previousByFamily[pattern]?.let { floor(it.reps * fraction).toInt() } ?: Int.MAX_VALUE
                val dailyCap = priorDailyFamily[pattern]?.let { floor(it.reps * fraction).toInt() } ?: Int.MAX_VALUE
                return minOf(
                    exerciseCap - consumed.getOrDefault(item.exerciseCode, 0),
                    familyCap - familyConsumed.getOrDefault(pattern, 0),
                    dailyCap - dailyConsumed.getOrDefault(pattern, 0),
                ).coerceAtLeast(0)
            }

            day.copy(
                blocks =
                    day.blocks.mapNotNull { block ->
                        val comparable = comparableBlocks(block, priorDay?.blocks.orEmpty(), previousBlocks)
                        val priorSets = comparable.maxOfOrNull { it.sets ?: 1 } ?: 1
                        val repsPerSetUp =
                            block.items.any { item ->
                                val old = previousByExercise[item.exerciseCode]
                                val proposed = proposedByExercise[item.exerciseCode]
                                old != null && proposed != null &&
                                    (
                                        proposed.reps.toLong() * old.sets > old.reps.toLong() * proposed.sets ||
                                            proposed.isometricSec.toLong() * old.sets >
                                            old.isometricSec.toLong() * proposed.sets
                                    )
                            }
                        val proposedSets = block.sets ?: 1
                        val cappedSets = if (freeze || repsPerSetUp) minOf(proposedSets, priorSets) else proposedSets
                        val workingBlock =
                            block.copy(
                                sets = block.sets?.let { cappedSets },
                                restSec =
                                    if (block.kind == BlockKind.EMOM) {
                                        block.restSec
                                    } else {
                                        val priorRest = comparable.mapNotNull { it.restSec }.maxOrNull()
                                        if (block.restSec != null ||
                                            freeze
                                        ) {
                                            listOfNotNull(block.restSec, priorRest).maxOrNull()
                                        } else {
                                            null
                                        }
                                    },
                                emomIntervalSec =
                                    if (block.kind == BlockKind.EMOM) {
                                        listOfNotNull(
                                            block.emomIntervalSec,
                                            comparable.mapNotNull { it.emomIntervalSec }.maxOrNull(),
                                        ).maxOrNull()
                                    } else {
                                        block.emomIntervalSec
                                    },
                            )
                        recordBlock(day, block, workingBlock, ReasonCode.PROGRESSION_ONE_DIMENSION)
                        val only = workingBlock.items.singleOrNull()
                        val sizedBlock =
                            if (only?.repsScheme != null && !block.kind.schemeUsesSets && workingBlock.sets != null) {
                                val each = workingBlock.repetitions(only, 1)
                                val fittingSets = remainingReps(only) / each.coerceAtLeast(1)
                                if (fittingSets in
                                    1..<workingBlock.sets
                                ) {
                                    workingBlock.copy(sets = fittingSets)
                                } else {
                                    workingBlock
                                }
                            } else {
                                workingBlock
                            }
                        recordBlock(day, workingBlock, sizedBlock, budgetReason)
                        val adjustedDoses =
                            sizedBlock.items.mapNotNull { original ->
                                if (!block.measurable(original)) return@mapNotNull original to original
                                val prior = previousByExercise[original.exerciseCode]
                                val sets = sizedBlock.outerSets(original)
                                val remaining = remainingReps(original)
                                val durationCap =
                                    if (prior == null ||
                                        !limits.previousTolerated
                                    ) {
                                        30
                                    } else {
                                        floor(prior.isometricSec * fraction).toInt()
                                    }
                                val durationRemaining =
                                    (
                                        durationCap -
                                            consumedDuration.getOrDefault(original.exerciseCode, 0)
                                    ).coerceAtLeast(0)
                                val trimmed = sizedBlock.trimScheme(original, sets)
                                val capped = capBudgetDose(trimmed, sizedBlock, sets, remaining, durationRemaining)
                                if (!sizedBlock.measurable(capped) || capped.repsScheme?.any { it <= 0 } == true) {
                                    record(day, sizedBlock, original, null, budgetReason)
                                    return@mapNotNull null
                                }
                                charge(sizedBlock, capped, 1)
                                original to capped
                            }
                        if (adjustedDoses.isEmpty() && block.items.isNotEmpty()) return@mapNotNull null
                        val schemeSets = adjustedDoses.mapNotNull { (_, capped) -> capped.repsScheme?.size }.minOrNull()
                        val resized =
                            if (sizedBlock.kind.schemeUsesSets &&
                                schemeSets != null
                            ) {
                                sizedBlock.copy(sets = schemeSets)
                            } else {
                                sizedBlock
                            }
                        recordBlock(day, sizedBlock, resized, budgetReason)
                        val items =
                            adjustedDoses.map { (original, capped) ->
                                val after =
                                    if (schemeSets != null && resized.kind.schemeUsesSets &&
                                        capped.repsScheme != null && capped.repsScheme.size > schemeSets
                                    ) {
                                        if (resized.kind in PYRAMID_KINDS) {
                                            capped.copy(repsScheme = roundedScheme(capped, resized, Int.MAX_VALUE))
                                        } else {
                                            resized.trimScheme(capped, schemeSets)
                                        }
                                    } else {
                                        capped
                                    }
                                if (after != original) record(day, resized, original, after, budgetReason)
                                if (block.measurable(original) &&
                                    (resized.sets != sizedBlock.sets || after != capped)
                                ) {
                                    charge(sizedBlock, capped, -1)
                                    charge(resized, after, 1)
                                }
                                after
                            }
                        resized.copy(items = items).syncSchemeMeta(block)
                    },
            )
        }

    // Compare the full surviving week before any occurrence can spend the load/variant progression.
    val adjustedByExercise = summary(days, emptyMap()).byExercise
    val progressedDays =
        days.map { day ->
            day.copy(
                blocks =
                    day.blocks.map { block ->
                        block.copy(
                            items =
                                block.items.map itemLoop@{ item ->
                                    if (!block.measurable(item)) return@itemLoop item
                                    val prior = previousByExercise[item.exerciseCode]
                                    val adjusted = adjustedByExercise.getValue(item.exerciseCode)
                                    val bounded =
                                        when {
                                            prior == null -> item.copy(loadG = null, variantCode = null)
                                            freeze || adjusted.reps > prior.reps || adjusted.sets > prior.sets ||
                                                adjusted.isometricSec > prior.isometricSec ->
                                                capLoadAndVariant(
                                                    item,
                                                    prior,
                                                )
                                            else -> item
                                        }
                                    if (bounded != item) {
                                        record(day, block, item, bounded, ReasonCode.PROGRESSION_ONE_DIMENSION)
                                    }
                                    bounded
                                },
                        )
                    },
            )
        }
    val adjusted = draft.copy(days = progressedDays, modifications = draft.modifications + changes)
    return BudgetOutcome(adjusted, countBudget(adjusted), changes)
}

private fun comparableBlocks(
    block: GeneratedBlock,
    priorDay: List<GeneratedBlock>,
    priorWeek: List<GeneratedBlock>,
): List<GeneratedBlock> {
    val exercises = block.items.map { it.exerciseCode }.toSet()

    fun List<GeneratedBlock>.matching(kindMatches: (BlockKind) -> Boolean) =
        filter { prior -> kindMatches(prior.kind) && prior.items.any { it.exerciseCode in exercises } }

    return priorDay.matching { it == block.kind }.ifEmpty {
        priorWeek.matching { it == block.kind }.ifEmpty {
            if (block.kind == BlockKind.EMOM) emptyList() else priorWeek.matching { it != BlockKind.EMOM }
        }
    }
}

private fun capBudgetDose(
    item: GeneratedItem,
    block: GeneratedBlock,
    sets: Int,
    remaining: Int,
    durationRemaining: Int,
): GeneratedItem =
    when {
        item.reps != null -> item.copy(reps = minOf(item.reps, remaining / sets.coerceAtLeast(1)))
        item.durationSec != null ->
            item.copy(
                durationSec =
                    minOf(
                        item.durationSec,
                        durationRemaining / sets.coerceAtLeast(1),
                    ),
            )
        item.repsScheme != null && block.kind in PYRAMID_KINDS -> {
            val entries = if (block.kind.schemeUsesSets) sets else sets * item.repsScheme.size
            val cap = if (block.repetitions(item) <= remaining) Int.MAX_VALUE else remaining / entries.coerceAtLeast(1)
            item.copy(repsScheme = roundedScheme(item, block, cap))
        }
        item.repsScheme != null && block.repetitions(item) > remaining -> {
            val copies = if (block.kind.schemeUsesSets) 1 else sets
            var available = remaining / copies.coerceAtLeast(1)
            item.copy(
                repsScheme =
                    item.repsScheme
                        .mapIndexed { index, reps ->
                            val cap = (available - (item.repsScheme.lastIndex - index)).coerceAtLeast(0)
                            minOf(reps, cap).also { available -= it }
                        }.let { scheme ->
                            if (block.kind in setOf(BlockKind.TH_BH, BlockKind.SILAZNE, BlockKind.PENALTY)) {
                                scheme.runningReduce(::minOf)
                            } else {
                                scheme
                            }
                        },
            )
        }
        else -> item
    }

private fun capLoadAndVariant(
    item: GeneratedItem,
    prior: ExerciseBudget,
): GeneratedItem =
    item.copy(
        loadG = item.loadG?.let { minOf(it, prior.maxLoadG ?: 0) }?.takeIf { prior.maxLoadG != null || it > 0 },
        variantCode = item.variantCode?.let { if (it in prior.variants) it else prior.variants.firstOrNull() },
    )
