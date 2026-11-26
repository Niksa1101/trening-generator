@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.specialization

import dev.trening.engine.catalog.getExercise
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.AccessoryState
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.Modification
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.WeekKind
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.validation.itemLimits
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.DayOfWeek
import java.time.LocalDate

@Serializable
data class LateralRaiseWeekInput(
    /** Exact available load per dumbbell, in grams. */
    val availableLoadsG: List<Int> = emptyList(),
    /** Remaining work sets per day after main work, assessed at the candidate dose. */
    val setsAllowedByDay: Map<LocalDate, Int> = emptyMap(),
    val exposures: List<AccessoryExposure> = emptyList(),
    val provokingSymptoms: Boolean = false,
    /** U planu aplikacije može da bude probna submaksimalna serija na najmanjoj dostupnoj bučici. */
    val offerCalibration: Boolean = false,
)

internal fun placeLateralRaise(
    days: List<DraftDay>,
    weekKind: WeekKind,
    input: SpecializationInput,
    config: RuleConfig,
    observations: MutableList<Modification>,
): List<DraftDay> {
    val exercise = ExerciseCode.ODRUCENJE_BUCICAMA
    val settings = input.lateralRaise
    val availableLoads = settings?.availableLoadsG.orEmpty().filter { it > 0 }
    val safety = input.safety ?: SafetyConstraints()
    if (settings?.provokingSymptoms == true || safety.hardStop || safety.forbids(exercise, BlockKind.RAVNE)) {
        val previousChanges = observations.size
        val reduced = removeLateralRaise(days, config, observations)
        if (observations.size == previousChanges && input.develops(MuscleGroup.DELT_SIDE) && days.isNotEmpty()) {
            observations += omittedAccessory(config, days.first().weekIndex, exercise, ReasonCode.ACCESSORY_REDUCE)
        }
        return reduced
    }
    if (weekKind != WeekKind.TRENING || !input.develops(MuscleGroup.DELT_SIDE)) return days
    val upper = days.filter { it.dayType == DayType.UPPER && it.weekKind == WeekKind.TRENING }
    if (upper.isEmpty() ||
        days.any { day -> day.blocks.any { block -> block.items.any { it.exerciseCode == exercise } } }
    ) {
        return days
    }
    val range = config.specialization.lateralRaise
    val progress =
        input.accessories.firstOrNull { it.exercise == exercise }
            ?: if (settings?.offerCalibration == true && !input.elbowMode) {
                availableLoads.minOrNull()?.let {
                    AccessoryProgress(exercise, AccessoryState.HOLDING, sets = range.setsMin, loadG = it)
                }
            } else {
                null
            }
    val sets = (progress?.sets ?: range.setsMin).coerceIn(0, range.setsMax)
    val load = progress?.loadG
    val omission =
        when {
            sets < range.setsMin -> ReasonCode.ACCESSORY_REDUCE
            !input.equipment.containsAll(getExercise(exercise).equipment) || availableLoads.isEmpty() ->
                ReasonCode.SPEC_NO_EQUIPMENT
            progress == null || load == null || load <= 0 ||
                load !in availableLoads ||
                progress.state in setOf(AccessoryState.CALIBRATING, AccessoryState.PAUSED) ->
                ReasonCode.ACCESSORY_OMITTED
            else -> null
        }
    if (omission != null) {
        observations += omittedAccessory(config, upper.first().weekIndex, exercise, omission)
        return days
    }
    checkNotNull(settings)
    checkNotNull(progress)
    val ceiling = (progress.reps ?: range.repsMax).coerceIn(range.repsMin, range.repsMax)
    val target = (progress.targetReps ?: range.repsMin).coerceIn(range.repsMin, ceiling)
    val required = config.specialization.progressionExposuresAtTop.coerceAtLeast(1)
    val weekStart = days.minOf { it.date }
    val earlier = settings.exposures.filter { it.date < weekStart }
    val recentlyTolerated = matchingExposures(earlier, progress, sets).takeLast(required)
    if (recentlyTolerated.lastOrNull()?.toleratedNextDay == false) {
        observations += omittedAccessory(config, upper.first().weekIndex, exercise, ReasonCode.ACCESSORY_REDUCE)
        return days
    }
    val stable = recentlyTolerated.size >= required && recentlyTolerated.all { it.tolerated(range, target) }
    if (range.exposuresPerWeek <= 0 || config.specialization.exposuresPerWeekMax <= 0) return days
    val placements =
        listOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY) +
            if (stable && range.exposuresPerWeek > 0) listOf(DayOfWeek.SATURDAY) else emptyList()
    val maxExposures =
        minOf(config.specialization.exposuresPerWeekMax, range.exposuresPerWeek + if (stable) 1 else 0)
    val start =
        GeneratedItem(
            position = 0,
            exerciseCode = exercise,
            role = ItemRole.ACCESSORY,
            loadG = load,
            reps = target,
            repRangeMin = range.repsMin,
            repRangeMax = ceiling,
            targetRir = range.rirMax,
            perLeg = false,
            variantCode = progress.variantCode ?: "std".takeIf { settings.offerCalibration },
            tempo = progress.tempo,
            band = progress.band,
            unilateral = progress.unilateral,
        )
    val caps = itemLimits(start, safety)
    val additions = mutableMapOf<LocalDate, GeneratedBlock>()
    val verifiedTolerance = recentlyTolerated.lastOrNull()?.tolerated(range, target) == true
    var hasSafeSlot = false
    for (weekday in placements) {
        if (additions.size >= maxExposures) break
        val day = upper.firstOrNull { it.date.dayOfWeek == weekday } ?: continue
        val elbow =
            input.elbowMode || day.elbowPhase != null || day.dipsPhase != null ||
                safety.elbowPhase != null || safety.dipsPhase != null
        if (elbow && !verifiedTolerance) continue
        hasSafeSlot = true
        val repetitions = minOf(target, caps.repsPerSet ?: Int.MAX_VALUE)
        if (repetitions < range.repsMin) continue
        val allowed =
            minOf(
                sets,
                settings.setsAllowedByDay[day.date] ?: calibrationBudget(day, range.setsMax, settings.offerCalibration),
                (caps.totalPerSession ?: Int.MAX_VALUE) / repetitions,
            )
        if (allowed < range.setsMin) continue
        val maxReps =
            minOf(ceiling, caps.repsPerSet ?: Int.MAX_VALUE, (caps.totalPerSession ?: Int.MAX_VALUE) / allowed)
        val item = start.copy(reps = repetitions, repRangeMax = maxReps)
        val block = accessoryBlock(day, item, allowed, range.restSecMax)
        additions[day.date] = block
        observations +=
            specializationChange(
                config,
                day,
                block,
                item,
                ReasonCode.SPEC_LATERAL_RAISE,
                AdjustmentAction.ADD_ITEM,
                after = accessoryDose(block, item),
            )
    }
    if (additions.isEmpty()) {
        val reason =
            if (hasSafeSlot || upper.none { it.date.dayOfWeek in placements }) {
                ReasonCode.SPEC_NO_BUDGET
            } else {
                ReasonCode.ACCESSORY_OMITTED
            }
        observations += omittedAccessory(config, upper.first().weekIndex, exercise, reason)
    }
    return days.map { day -> additions[day.date]?.let { day.copy(blocks = day.blocks + it) } ?: day }
}

private fun calibrationBudget(
    day: DraftDay,
    setsMax: Int,
    enabled: Boolean,
): Int {
    if (!enabled) return 0
    val existing =
        day.blocks.sumOf { block ->
            if (block.items.any { it.role == ItemRole.ACCESSORY }) block.sets ?: 0 else 0
        }
    return (setsMax - existing).coerceAtLeast(0)
}

private fun removeLateralRaise(
    days: List<DraftDay>,
    config: RuleConfig,
    observations: MutableList<Modification>,
): List<DraftDay> =
    days.map { day ->
        day.copy(
            blocks =
                day.blocks.mapNotNull { block ->
                    val lateral = block.items.filter { it.exerciseCode == ExerciseCode.ODRUCENJE_BUCICAMA }
                    if (lateral.isEmpty()) {
                        block
                    } else {
                        val remaining = block.items - lateral.toSet()
                        for (item in lateral) {
                            observations +=
                                specializationChange(
                                    config,
                                    day,
                                    block,
                                    item,
                                    ReasonCode.ACCESSORY_REDUCE,
                                    if (remaining.isEmpty()) {
                                        AdjustmentAction.REMOVE_BLOCK
                                    } else {
                                        AdjustmentAction.REMOVE_ITEM
                                    },
                                    before = accessoryDose(block, item),
                                )
                        }
                        remaining.takeIf { it.isNotEmpty() }?.let { block.copy(items = it).rebuildComposition() }
                    }
                },
        )
    }
