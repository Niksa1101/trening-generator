@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.specialization

import dev.trening.engine.model.AccessoryState
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.rules.AccessoryRange
import dev.trening.engine.rules.RuleConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate
import kotlin.math.floor

/** Completed sets and next-day response from one exposure under consistent conditions. */
@Serializable
data class AccessoryExposure(
    val date: LocalDate,
    val repsBySet: List<Int>,
    val rirBySet: List<Int>,
    val goodTechnique: Boolean,
    val toleratedNextDay: Boolean? = null,
    val loadG: Int? = null,
    val supportHeightCm: Int? = null,
    val variantCode: String = "std",
    val tempo: String? = null,
    val band: String? = null,
    val unilateral: Boolean = false,
)

@Serializable
data class AccessoryProgressionInput(
    val exercise: ExerciseCode,
    val current: AccessoryProgress? = null,
    val exposures: List<AccessoryExposure> = emptyList(),
    val availableLoadsG: List<Int> = emptyList(),
    val availableSupportHeightsCm: List<Int> = emptyList(),
    /** Candidate parameters previously rejected by the user or safety policy. */
    val rejectedSteps: List<Int> = emptyList(),
    /** Work sets allowed at this exercise's target range, after other work. */
    val setsAllowed: Int = 0,
    val recovery: RecoveryPhaseType? = null,
    val provokingSymptoms: Boolean = false,
)

@Serializable
data class AccessoryProgression(
    val next: AccessoryProgress,
    val reason: ReasonCode? = null,
    val requiresConfirmation: Boolean = false,
)

/**
 * Evaluates lateral raise or decline progression from observed sets, independently of cycle and template.
 * Any increase is a proposal. Publishing a week uses the confirmed prescription instead.
 */
fun evaluateAccessoryProgression(
    input: AccessoryProgressionInput,
    config: RuleConfig,
): AccessoryProgression {
    val lateral = input.exercise == ExerciseCode.ODRUCENJE_BUCICAMA
    require(lateral || input.exercise == ExerciseCode.DECLINE_SKLEK)
    val range = if (lateral) config.specialization.lateralRaise else config.specialization.decline
    val previous = input.current
    require(previous == null || previous.exercise == input.exercise)
    val base =
        previous
            ?: AccessoryProgress(
                input.exercise,
                AccessoryState.CALIBRATING,
                reps = range.repsMax,
                targetReps = range.repsMin,
            )
    val equipment =
        (if (lateral) input.availableLoadsG else input.availableSupportHeightsCm)
            .filter {
                it > 0
            }.distinct()
            .sorted()
    if (input.provokingSymptoms) return base.pause(ReasonCode.ACCESSORY_REDUCE)
    if (equipment.isEmpty()) return base.pause(ReasonCode.SPEC_NO_EQUIPMENT)
    if (input.setsAllowed < range.setsMin) return base.pause(ReasonCode.SPEC_NO_BUDGET)

    val currentParameter = if (lateral) base.loadG else base.supportHeightCm
    if (currentParameter in input.rejectedSteps) return base.pause(ReasonCode.ACCESSORY_REDUCE)
    val sets = (base.sets ?: range.setsMin).coerceIn(range.setsMin, range.setsMax)
    val planned =
        base.copy(
            sets = minOf(sets, input.setsAllowed),
            reps = (base.reps ?: range.repsMax).coerceIn(range.repsMin, range.repsMax),
            targetReps = (base.targetReps ?: range.repsMin).coerceIn(range.repsMin, range.repsMax),
        )
    val comparable = matchingExposures(input.exposures, planned, sets)
    val latest = comparable.lastOrNull()
    if (latest?.toleratedNextDay == false) return planned.pause(ReasonCode.ACCESSORY_REDUCE)
    val recovery = input.recovery
    if (recovery != null) {
        if (recovery in setOf(RecoveryPhaseType.PAUSE, RecoveryPhaseType.BRIDGE) ||
            currentParameter !in equipment || base.state == AccessoryState.CALIBRATING
        ) {
            return planned.pause(ReasonCode.ACCESSORY_REDUCE)
        }
        val kept = floor(requireNotNull(planned.sets) * (1 - config.deload.plannedReductionMinFraction)).toInt()
        if (kept < range.setsMin) return planned.pause(ReasonCode.ACCESSORY_REDUCE)
        return AccessoryProgression(
            planned.copy(state = AccessoryState.REDUCED, sets = kept, targetReps = range.repsMin),
            ReasonCode.ACCESSORY_REDUCE,
        )
    }

    if (currentParameter !in equipment || base.state == AccessoryState.CALIBRATING) {
        return calibrateAccessory(input.exposures, planned, lateral, range, equipment, input.rejectedSteps)
    }
    if (planned.sets != sets) {
        return AccessoryProgression(planned.copy(state = AccessoryState.REDUCED), ReasonCode.SPEC_NO_BUDGET)
    }

    val current = requireNotNull(currentParameter)

    val top = requireNotNull(planned.reps)
    val target = requireNotNull(planned.targetReps).coerceAtMost(top)
    val required = config.specialization.progressionExposuresAtTop.coerceAtLeast(1)
    val recent = comparable.takeLast(required)
    val atTop = recent.size == required && recent.all { it.tolerated(range, top, top) }
    val holding = planned.copy(state = AccessoryState.HOLDING, targetReps = target)
    if (atTop) {
        val nextStep = equipment.firstOrNull { it > current }
        if (nextStep != null && nextStep !in input.rejectedSteps) {
            return progressed(
                holding.withParameter(nextStep, lateral).copy(targetReps = range.repsMin),
                ReasonCode.ACCESSORY_LOAD_UP,
            )
        }
        if (nextStep == null && sets < minOf(input.setsAllowed, range.setsMax)) {
            return progressed(holding.copy(sets = sets + 1, targetReps = range.repsMin), ReasonCode.ACCESSORY_SET_UP)
        }
    }
    if (target < top && latest?.tolerated(range, target) == true) {
        return progressed(holding.copy(targetReps = target + 1), ReasonCode.ACCESSORY_REPS_UP)
    }
    return AccessoryProgression(holding)
}

private fun AccessoryProgress.pause(reason: ReasonCode) =
    AccessoryProgression(copy(state = AccessoryState.PAUSED, sets = 0), reason)

private fun progressed(
    progress: AccessoryProgress,
    reason: ReasonCode,
) = AccessoryProgression(progress.copy(state = AccessoryState.PROGRESSING), reason, requiresConfirmation = true)

private fun calibrateAccessory(
    exposures: List<AccessoryExposure>,
    planned: AccessoryProgress,
    lateral: Boolean,
    range: AccessoryRange,
    equipment: List<Int>,
    rejectedSteps: List<Int>,
): AccessoryProgression {
    val calibrated =
        exposures
            .sortedBy { it.date }
            .filter { exposure -> exposure.matchesConditions(planned) }
            .mapNotNull { exposure ->
                val parameter = if (lateral) exposure.loadG else exposure.supportHeightCm
                parameter?.takeIf { it in equipment }?.let { it to exposure }
            }.groupBy({ it.first }, { it.second })
            .filterValues { it.last().tolerated(range, range.repsMin) }
            .keys
            .filterNot { it in rejectedSteps }
            .minOrNull()
    val start = planned.copy(sets = range.setsMin, targetReps = range.repsMin)
    return if (calibrated == null) {
        AccessoryProgression(start.withParameter(null, lateral).copy(state = AccessoryState.CALIBRATING))
    } else {
        progressed(start.withParameter(calibrated, lateral), ReasonCode.INITIAL_PLAN)
    }
}

private fun AccessoryProgress.withParameter(
    value: Int?,
    lateral: Boolean,
): AccessoryProgress =
    if (lateral) copy(loadG = value, supportHeightCm = null) else copy(loadG = null, supportHeightCm = value)

internal fun matchingExposures(
    exposures: List<AccessoryExposure>,
    planned: AccessoryProgress,
    sets: Int,
): List<AccessoryExposure> =
    exposures
        .filter {
            it.matchesConditions(planned) &&
                it.loadG == planned.loadG &&
                it.supportHeightCm == planned.supportHeightCm &&
                it.repsBySet.size == sets
        }.sortedBy { it.date }
        .groupBy { it.date }
        .values
        .mapNotNull { it.singleOrNull() }

private fun AccessoryExposure.matchesConditions(planned: AccessoryProgress): Boolean =
    variantCode == (planned.variantCode ?: "std") && tempo == planned.tempo && band == planned.band &&
        unilateral == (planned.unilateral ?: false)

internal fun AccessoryExposure.tolerated(
    range: AccessoryRange,
    reps: Int,
    ceiling: Int = range.repsMax,
): Boolean =
    goodTechnique && toleratedNextDay == true && repsBySet.isNotEmpty() &&
        repsBySet.size == rirBySet.size && repsBySet.all { it in reps..ceiling } &&
        rirBySet.all { it in range.rirMin..range.rirMax }
