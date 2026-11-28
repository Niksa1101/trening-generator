package dev.trening.engine.safety

import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.Dose
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.Scope
import dev.trening.engine.model.WeekKind
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.week.CyclePlanInput
import dev.trening.engine.week.buildCyclePlan
import java.time.LocalDate

internal data class SafetyDayRebuild(
    val days: List<GeneratedDay>,
    val modifications: List<Modification>,
)

/** Pozajmljuje eksplicitne zamene iz novog plana uz važeći raspored i dozu kao gornju granicu. */
internal fun rebuildSafetyDays(
    existing: List<GeneratedDay>,
    source: CyclePlanInput,
    config: RuleConfig,
    on: LocalDate,
    limits: (GeneratedDay) -> SafetyConstraints,
): SafetyDayRebuild {
    val alternatives = mutableMapOf<SafetyConstraints, Map<TemplateDayKey, List<GeneratedDay>>>()
    val modifications = mutableListOf<Modification>()
    val days =
        existing.map { day ->
            val key = day.templateKey() ?: return@map day
            val constraints = limits(day)
            val matches =
                alternatives
                    .getOrPut(
                        constraints,
                    ) { alternativesFor(source, constraints, config, on) }[key]
                    .orEmpty()
            val rebuilt =
                matches.firstOrNull { it.date == day.date } ?: matches.singleOrNull() ?: return@map day
            val candidates = rebuilt.blocks.associateBy { it.position }
            day.copy(
                blocks =
                    day.blocks.map block@{ stored ->
                        val candidate = candidates[stored.position] ?: return@block stored
                        val replacement = replaceBlock(stored, candidate, constraints) ?: return@block stored
                        modifications += substitution(day, stored, replacement, config, modifications.size + 1)
                        replacement
                    },
            )
        }
    return SafetyDayRebuild(days, modifications)
}

private fun alternativesFor(
    source: CyclePlanInput,
    constraints: SafetyConstraints,
    config: RuleConfig,
    on: LocalDate,
): Map<TemplateDayKey, List<GeneratedDay>> {
    val previous = source.cycle.startPhases
    val phases =
        ElbowPhases(
            constraints.elbowPhase ?: previous?.elbow ?: ElbowPhase.L0,
            constraints.dipsPhase ?: previous?.dips ?: DipsPhase.P0,
        )
    val input =
        source.copy(
            cycle = source.cycle.copy(elbowMode = true, startPhases = phases),
            safety = constraints,
            phaseHistory = emptyList(),
        )
    return try {
        buildCyclePlan(input, config, on)
            .plan.days
            .mapNotNull { day -> day.templateKey()?.let { it to day } }
            .groupBy({ it.first }, { it.second })
    } catch (_: EngineException) {
        emptyMap()
    }
}

private data class TemplateDayKey(
    val weekKind: WeekKind,
    val templateWeek: Int,
    val templateDay: Int,
    val dayType: DayType,
)

private fun GeneratedDay.templateKey(): TemplateDayKey? {
    val week = templateWeek ?: return null
    val day = templateDay ?: return null
    return TemplateDayKey(weekKind, week, day, dayType)
}

/** Jednostavne serije čuvaju merljivu dozu. Složene šeme i promena jedinice idu u postojeći validator. */
private fun replaceBlock(
    stored: GeneratedBlock,
    candidate: GeneratedBlock,
    constraints: SafetyConstraints,
): GeneratedBlock? {
    if (stored.kind != BlockKind.RAVNE || candidate.kind != stored.kind || candidate.restKind != stored.restKind) {
        return null
    }
    val sets = minOf(stored.sets ?: return null, candidate.sets ?: return null)
    val before = stored.items.singleOrNull() ?: return null
    val after = candidate.items.singleOrNull() ?: return null
    if (after.position != before.position || after.substitutedFrom != before.exerciseCode ||
        after.exerciseCode == before.exerciseCode || after.exerciseCode == before.substitutedFrom ||
        !constraints.forbids(before.exerciseCode, stored.kind) ||
        constraints.forbids(after.exerciseCode, candidate.kind) || !doseWithinStored(before, after)
    ) {
        return null
    }
    return stored.copy(
        sets = sets,
        label = candidate.label,
        restSec = listOfNotNull(stored.restSec, candidate.restSec).maxOrNull(),
        restPerRepSec = listOfNotNull(stored.restPerRepSec, candidate.restPerRepSec).maxOrNull(),
        items = listOf(after.copy(targetRir = listOfNotNull(before.targetRir, after.targetRir).maxOrNull())),
    )
}

private fun doseWithinStored(
    before: GeneratedItem,
    after: GeneratedItem,
): Boolean {
    val beforePct = before.pct
    val afterPct = after.pct
    if (before.repsScheme != null || after.repsScheme != null || before.perLeg != after.perLeg ||
        before.unilateral != after.unilateral || before.band != after.band || before.tempo != after.tempo ||
        before.supportHeightCm != after.supportHeightCm || before.variantCode != after.variantCode ||
        before.role != after.role || before.repRangeMin != after.repRangeMin ||
        before.repRangeMax != after.repRangeMax || (after.loadG ?: 0) > (before.loadG ?: 0) ||
        (beforePct != null && afterPct != null && afterPct > beforePct)
    ) {
        return false
    }
    val beforeReps = before.reps
    val afterReps = after.reps
    val beforeDuration = before.durationSec
    val afterDuration = after.durationSec
    return when {
        beforeReps != null && afterReps != null -> afterReps <= beforeReps
        beforeDuration != null && afterDuration != null -> afterDuration <= beforeDuration
        else -> false
    }
}

private fun substitution(
    day: GeneratedDay,
    stored: GeneratedBlock,
    replacement: GeneratedBlock,
    config: RuleConfig,
    sequence: Int,
): Modification {
    val item = replacement.items.single()
    return Modification(
        seq = sequence,
        stage = PipelineStage.INJURY,
        reason = ReasonCode.INJURY_SUBSTITUTION,
        source = RuleRef(config.id, "injury.elbowSubstitution"),
        target =
            ItemRef(
                date = LocalDate.parse(day.date),
                weekIndex = day.weekIndex,
                blockIndex = stored.position,
                itemIndex = item.position,
                exercise = item.exerciseCode,
            ),
        before = stored.dose(),
        after = replacement.dose(),
        scope = Scope.SESSION,
        requiresConfirmation = false,
        action = AdjustmentAction.SUBSTITUTE,
    )
}

private fun GeneratedBlock.dose(): Dose {
    val item = items.single()
    return Dose(
        sets = sets,
        reps = item.reps,
        durationSec = item.durationSec,
        pct = item.pct,
        restSec = restSec,
        rir = item.targetRir,
        loadG = item.loadG,
        exercise = item.exerciseCode,
        supportHeightCm = item.supportHeightCm,
    )
}
