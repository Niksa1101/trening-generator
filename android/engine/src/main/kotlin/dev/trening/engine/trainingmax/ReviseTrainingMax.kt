@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.trainingmax

import dev.trening.engine.formula.ceilSafe
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.SetFormula
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.WeekDraft
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.setFormulas
import dev.trening.engine.model.syncSchemeMeta
import dev.trening.engine.model.with
import dev.trening.engine.provenance.EngineStamps
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.validation.validatePlan
import dev.trening.engine.week.BudgetSummary
import dev.trening.engine.week.countBudget
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.json.encodeToJsonElement
import java.time.LocalDate
import kotlin.math.floor

@Serializable
data class TrainingMaxReplanInput(
    val base: TestCode,
    val previous: Int,
    val value: Int,
    val from: LocalDate,
    /** Includes the already completed portion of the first week for the budget check. */
    val days: List<GeneratedDay>,
    val constraints: SafetyConstraints = SafetyConstraints(),
    val toleratedWeek: WeekDraft? = null,
) {
    internal val increasing: Boolean get() = value > previous
}

data class TrainingMaxReplan(
    val days: List<GeneratedDay>,
    val stamp: EngineStamp,
)

/** Change doses on the effective plan so prior substitutions, recovery days and accessory choices survive. */
fun replanTrainingMax(
    input: TrainingMaxReplanInput,
    config: RuleConfig,
    on: LocalDate,
): TrainingMaxReplan? {
    if (input.previous !in 0..500 || input.value !in 0..500 || input.value == input.previous) return null
    if (input.increasing && input.value - input.previous > maxTrainingMaxIncrease(input.previous, config)) return null
    val original = input.days.sortedBy { it.date }
    val candidate = original.map { reviseDay(it, input) }
    if (candidate == original) return null
    val days =
        if (input.increasing) {
            capGrowth(original, candidate, input.constraints, config) ?: return null
        } else {
            candidate
        }
    if (input.increasing && !growthAllowed(original, days, input, config)) return null
    return TrainingMaxReplan(
        days.filter { LocalDate.parse(it.date) >= input.from },
        EngineStamps.create(TrainingMaxReplanInput.serializer(), input, config, on),
    )
}

private fun reviseDay(
    day: GeneratedDay,
    input: TrainingMaxReplanInput,
): GeneratedDay {
    if (LocalDate.parse(day.date) < input.from || day.weekKind in setOf(WeekKind.TEST, WeekKind.RETEST)) return day
    val canRaiseDose = day.weekKind == WeekKind.TRENING && day.elbowPhase == null && day.dipsPhase == null
    val blocks = day.blocks.mapNotNull { reviseBlock(it, input, canRaiseDose) }
    return if (blocks.isEmpty() && day.blocks.isNotEmpty()) {
        day.copy(dayType = DayType.ODMOR, title = "Odmor", blocks = emptyList())
    } else {
        day.copy(blocks = blocks)
    }
}

private fun reviseBlock(
    block: GeneratedBlock,
    input: TrainingMaxReplanInput,
    canRaiseDose: Boolean,
): GeneratedBlock? {
    val before = block.meta.setFormulas.orEmpty()
    val after = before.toMutableMap()
    val items =
        block.items.mapNotNull { item ->
            val key = item.position.toString()
            val formulas = before[key].orEmpty()
            val revised = reviseItem(item, formulas, input, canRaiseDose)
            if (revised == null) {
                after.remove(key)
            } else if (formulas.isNotEmpty()) {
                after[key] =
                    formulas.mapIndexed { index, formula ->
                        if (formula.base == input.base && formula.baseValue == input.previous) {
                            val reps = revised.repsScheme?.getOrNull(index)
                            formula.copy(baseValue = input.value, pct = effectivePct(formula.pct, input.value, reps))
                        } else {
                            formula
                        }
                    }
            }
            revised
        }
    if (items == block.items && after == before) return block
    if (items.isEmpty() || (block.kind == BlockKind.KOMPLEKS && items.size != block.items.size)) return null
    val meta =
        if (before.isEmpty()) {
            block.meta
        } else {
            block.meta.with(MetaKeys.SET_FORMULAS, EngineJson.encodeToJsonElement(after))
        }
    return block.copy(items = items, meta = meta).syncSchemeMeta(block)
}

private fun reviseItem(
    item: GeneratedItem,
    formulas: List<SetFormula>,
    input: TrainingMaxReplanInput,
    canRaiseDose: Boolean,
): GeneratedItem? {
    val primary = item.baseCode == input.base && item.baseValue == input.previous
    if (!primary && formulas.none { it.base == input.base && it.baseValue == input.previous }) return item
    val capped = item.pct != null && item.plannedPct != null && item.pct < item.plannedPct
    val canGrow = canRaiseDose && !capped && item.substitutedFrom == null
    val reps = item.reps?.let { if (primary) reviseReps(it, item.pct, input, canGrow) else it }
    val scheme =
        item.repsScheme?.mapIndexed { index, count ->
            val formula = formulas.getOrNull(index)
            when {
                formula != null && formula.base == input.base && formula.baseValue == input.previous ->
                    reviseReps(count, formula.pct, input, canGrow && formula.pct >= formula.plannedPct)
                formula == null && primary -> reviseReps(count, null, input, canGrow)
                else -> count
            }
        }
    if (reps == 0 || scheme?.any { it == 0 } == true) return null
    return item.copy(
        baseValue = if (primary) input.value else item.baseValue,
        pct = if (primary) item.pct?.let { effectivePct(it, input.value, reps) } else item.pct,
        reps = reps,
        repsScheme = scheme,
    )
}

private fun reviseReps(
    reps: Int,
    pct: Double?,
    input: TrainingMaxReplanInput,
    canRaiseDose: Boolean,
): Int {
    if (input.increasing && !canRaiseDose) return reps
    if (input.previous == 0) return pct?.let { ceilSafe(it * input.value) } ?: reps
    // An already capped dose scales from its actual prescription instead of reopening the template dose.
    val rawFormula = pct?.takeIf { ceilSafe(it * input.previous) == reps }
    return rawFormula?.let {
        val target = it * input.value
        if (!canRaiseDose) floor(target).toInt() else ceilSafe(target)
    } ?: (reps.toLong() * input.value / input.previous).toInt()
}

private fun effectivePct(
    pct: Double,
    value: Int,
    reps: Int?,
): Double =
    if (value > 0 && reps != null && reps < ceilSafe(pct * value)) {
        minOf(pct, floor(reps.toDouble() / value * 10_000) / 10_000)
    } else {
        pct
    }

private fun capGrowth(
    before: List<GeneratedDay>,
    after: List<GeneratedDay>,
    constraints: SafetyConstraints,
    config: RuleConfig,
): List<GeneratedDay>? {
    val changed =
        before.zip(after).filter { (old, day) -> day.weekKind == WeekKind.TRENING && old.blocks != day.blocks }
    val originals = PlanDraft(changed.map { (old, _) -> old.toDraft() })
    val candidate = PlanDraft(changed.map { (_, day) -> day.toDraft() })
    val validated = validatePlan(candidate, constraints, config, originals)
    if (validated.verdicts.isNotEmpty()) return null
    val cappedByDate = validated.draft.days.associate { it.date.toString() to it.blocks }
    return before.zip(after).map { (old, day) ->
        val capped = cappedByDate[day.date] ?: return@map day
        if (constraints != SafetyConstraints()) return@map day.copy(blocks = capped)
        // Ordinary rounding applies only to the revised prescription. Unrelated legacy doses are already saved.
        val oldBlocks = old.blocks.associateBy { it.position }
        val submitted = day.blocks.associateBy { it.position }
        day.copy(
            blocks =
                capped.map { cap ->
                    val previous = oldBlocks.getValue(cap.position)
                    if (submitted.getValue(cap.position) == previous) previous else cap
                },
        )
    }
}

private fun growthAllowed(
    before: List<GeneratedDay>,
    after: List<GeneratedDay>,
    input: TrainingMaxReplanInput,
    config: RuleConfig,
): Boolean {
    val originalWeeks = before.groupBy { it.weekIndex }
    val first = after.firstOrNull { LocalDate.parse(it.date) >= input.from }?.weekIndex
    val tolerated = input.toleratedWeek?.let { countBudget(it).weekly }
    val fraction = config.elbow.weeklyGrowthCapFraction
    return after.groupBy { it.weekIndex }.all { (index, days) ->
        val week = days.first().weekKind
        if (week != WeekKind.TRENING) return@all true
        val previous = originalWeeks.getValue(index).toWeekBudget()
        val proposed = days.toWeekBudget()
        withinWeeklyIncrease(previous, proposed, fraction) &&
            (index != first || tolerated == null || withinWeeklyIncrease(tolerated, proposed, fraction, previous))
    }
}

private fun withinWeeklyIncrease(
    basis: BudgetSummary,
    revised: BudgetSummary,
    fraction: Double,
    previous: BudgetSummary = basis,
): Boolean =
    revised.byExercise.all { (exercise, dose) ->
        val before = previous.byExercise[exercise]?.reps ?: 0
        dose.reps <= before || dose.reps <= floor((basis.byExercise[exercise]?.reps ?: 0) * (1 + fraction)).toInt()
    } &&
        revised.byFamily.all { (family, dose) ->
            val before = previous.byFamily[family]?.reps ?: 0
            dose.reps <= before || dose.reps <= floor((basis.byFamily[family]?.reps ?: 0) * (1 + fraction)).toInt()
        }

private fun List<GeneratedDay>.toWeekBudget(): BudgetSummary {
    val first = first()
    return countBudget(WeekDraft(first.weekIndex, first.weekKind, first.templateWeek, map { it.toDraft() })).weekly
}

private fun GeneratedDay.toDraft(): DraftDay =
    DraftDay(
        date = LocalDate.parse(date),
        weekIndex = weekIndex,
        weekKind = weekKind,
        dayType = dayType,
        templateWeek = templateWeek,
        templateDay = templateDay,
        elbowPhase = elbowPhase,
        dipsPhase = dipsPhase,
        blocks = blocks,
        title = title,
        notes = notes,
    )
