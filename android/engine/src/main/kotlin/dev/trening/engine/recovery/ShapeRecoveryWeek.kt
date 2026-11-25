package dev.trening.engine.recovery

import dev.trening.engine.catalog.getExercise
import dev.trening.engine.elbow.byWeek
import dev.trening.engine.elbow.dipsParams
import dev.trening.engine.elbow.elbowParams
import dev.trening.engine.elbow.pullCapFor
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.Dose
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.Modification
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.Scope
import dev.trening.engine.model.WeekDraft
import dev.trening.engine.model.duration
import dev.trening.engine.model.outerSets
import dev.trening.engine.model.repetitions
import dev.trening.engine.model.schemeUsesSets
import dev.trening.engine.model.setFormulas
import dev.trening.engine.model.syncSchemeMeta
import dev.trening.engine.model.trimScheme
import dev.trening.engine.rules.RuleConfig
import kotlin.math.floor

private val noFailureKinds =
    setOf(
        BlockKind.PENALTY,
        BlockKind.MYO,
        BlockKind.TOP_BACKOFF,
        BlockKind.PIRAMIDA_SILAZNA,
        BlockKind.PIRAMIDA_PUNA,
        BlockKind.LESTVICA,
        BlockKind.LADDER,
    )

/**
 * Podrazumevana ogranicenja prelazne faze (PRD F18.1): planirani deload cilja sredinu konfigurisanog raspona,
 * reaktivni i povredni 50%, taper 80% volumena; bez otkaza, EMOM interval najmanje 60 s, taper bez HIIT-a.
 */
fun defaultRecoveryLimits(
    type: RecoveryPhaseType,
    config: RuleConfig,
): RecoveryLimits {
    val fraction =
        when (type) {
            RecoveryPhaseType.TAPER -> 0.80
            RecoveryPhaseType.REACTIVE_DELOAD, RecoveryPhaseType.INJURY_DELOAD -> 0.50
            else ->
                1.0 -
                    (config.deload.plannedReductionMinFraction + config.deload.plannedReductionMaxFraction) / 2.0
        }
    return RecoveryLimits(
        volumeFraction = fraction,
        forbiddenKinds = noFailureKinds + if (type == RecoveryPhaseType.TAPER) setOf(BlockKind.HIIT) else emptySet(),
        minEmomIntervalSec = 60,
    )
}

/**
 * Korak 7 pipeline-a. Polazni nacrt je vec prosao injury/specialization; završni validator se poziva posle
 * ovog koraka. Ne objavljuje deload bez reprezentativne stvarno izvedene i tolerisane nedelje.
 */
fun shapeRecoveryWeek(
    draft: WeekDraft,
    phases: List<RecoveryPhase>,
    actualWeeks: List<ExecutedWeek>,
    safety: SafetyConstraints,
    config: RuleConfig,
    taperAllowed: Boolean = true,
): RecoveryOutcome {
    val first = draft.days.minOfOrNull { it.date } ?: return RecoveryOutcome(draft, null, RecoveryDisposition.APPLIED)
    val last = draft.days.maxOf { it.date }
    val active = mergeRecoveryPhases(phases.filter { !it.start.isAfter(last) && !it.end.isBefore(first) })
    if (active.isEmpty()) return RecoveryOutcome(draft, null, RecoveryDisposition.APPLIED)
    // Dve razdvojene faze mogu da zahvate razlicite dane iste nedelje: za celu nedelju vazi strozi spoj.
    val phase =
        active.drop(1).fold(active.first()) { prior, next ->
            prior.copy(
                type = stricterType(prior.type, next.type),
                end = maxOf(prior.end, next.end),
                limits = stricter(prior.limits, next.limits),
                elbowDeload = prior.elbowDeload || next.elbowDeload,
                mergedIds = (prior.mergedIds + next.id + next.mergedIds).distinct(),
            )
        }
    if (phase.type == RecoveryPhaseType.PAUSE || safety.hardStop ||
        (phase.type == RecoveryPhaseType.TAPER && !taperAllowed)
    ) {
        return RecoveryOutcome(null, phase, RecoveryDisposition.POSTPONED)
    }
    val actual =
        actualWeeks
            .asSequence()
            .filter {
                it.actual.weekIndex < draft.weekIndex && it.completed && it.tolerated && it.representative
            }.maxByOrNull { it.actual.weekIndex }
            ?: return RecoveryOutcome(null, phase, RecoveryDisposition.NEEDS_TOLERATED_WEEK)
    val limits = stricter(phase.limits, defaultRecoveryLimits(phase.type, config))
    require(limits.volumeFraction != null && limits.volumeFraction in 0.0..1.0)
    val actualVolume =
        actual.actual.days
            .flatMap { it.blocks }
            .flatMap { block ->
                block.items.map { item -> volumeKey(item) to units(block, item, block.outerSets(item)) }
            }.groupBy({ it.first }, { it.second })
            .mapValues { (_, volumes) -> volumes.sum() }
    val budgets =
        actualVolume.mapValues { (key, volume) ->
            val pattern = getExercise(key.exercise).pattern
            val phaseFraction =
                if (phase.elbowDeload) {
                    when (pattern) {
                        Pattern.VUCA ->
                            minOf(
                                safety.phaseCaps.pullVolumeFactor ?: 1.0,
                                safety.elbowPhase?.let { elbowParams(it).volume.vuca } ?: 1.0,
                                elbowParams(ElbowPhase.L1).volume.vuca,
                            )
                        Pattern.POTISAK ->
                            minOf(
                                safety.phaseCaps.pushVolumeFactor ?: 1.0,
                                safety.elbowPhase?.let { elbowParams(it).volume.potisak } ?: 1.0,
                                elbowParams(ElbowPhase.L1).volume.potisak,
                            )
                        else -> 1.0
                    }
                } else {
                    1.0
                }
            floor(volume * minOf(limits.volumeFraction, phaseFraction)).toInt()
        }
    val remaining = budgets.toMutableMap()
    val observedRest =
        actual.actual.days
            .flatMap { it.blocks }
            .flatMap { block ->
                block.items.mapNotNull { item -> block.restSec?.let { item.exerciseCode to it } }
            }.groupBy({ it.first }, { it.second })
            .mapValues { (_, rest) -> rest.max() }
    val observedRestPerRep =
        actual.actual.days
            .flatMap { it.blocks }
            .flatMap { block ->
                block.items.mapNotNull { item -> block.restPerRepSec?.let { item.exerciseCode to it } }
            }.groupBy({ it.first }, { it.second })
            .mapValues { (_, rest) -> rest.max() }
    val observedInterval =
        actual.actual.days
            .flatMap { it.blocks }
            .flatMap { block ->
                block.items.mapNotNull { item -> block.emomIntervalSec?.let { item.exerciseCode to it } }
            }.groupBy({ it.first }, { it.second })
            .mapValues { (_, interval) -> interval.max() }
    val changes = mutableListOf<Modification>()
    val reason = if (phase.mergedIds.isNotEmpty()) ReasonCode.DELOAD_MERGE else phaseReason(phase.type)

    fun record(
        day: DraftDay,
        block: GeneratedBlock,
        item: GeneratedItem?,
        action: AdjustmentAction,
        before: Dose?,
        after: Dose?,
        key: String,
    ) {
        changes +=
            Modification(
                seq = (draft.modifications.maxOfOrNull { it.seq } ?: 0) + changes.size + 1,
                stage = PipelineStage.RECOVERY,
                reason = reason,
                source = RuleRef(config.id, "recovery.$key"),
                target =
                    ItemRef(
                        day.date,
                        day.weekIndex,
                        block.position,
                        item?.position,
                        exercise = item?.exerciseCode,
                    ),
                before = before,
                after = after,
                scope = Scope.WEEK,
                requiresConfirmation = false,
                action = action,
            )
    }

    val days =
        draft.days.map { day ->
            val usedToday = mutableMapOf<ExerciseCode, Int>()
            val blocks =
                day.blocks.mapNotNull { block ->
                    fun omit(): GeneratedBlock? {
                        record(day, block, null, AdjustmentAction.REMOVE_BLOCK, Dose(sets = block.sets), null, "omit")
                        return null
                    }
                    if (block.kind in limits.forbiddenKinds ||
                        block.items.any { safety.forbids(it.exerciseCode, block.kind) }
                    ) {
                        return@mapNotNull omit()
                    }
                    if (block.items.isEmpty()) return@mapNotNull block
                    val items =
                        block.items.map { item ->
                            val exercised = getExercise(item.exerciseCode)
                            val tolerated = safety.tolerated.firstOrNull { it.exercise == item.exerciseCode }
                            val key = volumeKey(item)
                            val available = remaining[key] ?: 0
                            val sessionAvailable =
                                if (key.unit == VolumeUnit.REPS) {
                                    tolerated?.totalPerSession?.minus(usedToday[item.exerciseCode] ?: 0)
                                        ?: Int.MAX_VALUE
                                } else {
                                    Int.MAX_VALUE
                                }
                            val pctCap =
                                if (phase.elbowDeload) {
                                    when (exercised.pattern) {
                                        Pattern.VUCA ->
                                            minOf(
                                                safety.phaseCaps.pullPct ?: 1.0,
                                                safety.elbowPhase?.let { pullCapFor(it, 0) } ?: 1.0,
                                                pullCapFor(ElbowPhase.L1, 0),
                                            )
                                        Pattern.POTISAK ->
                                            minOf(
                                                safety.phaseCaps.pushPct ?: 1.0,
                                                safety.elbowPhase?.let { elbowParams(it).pushCap } ?: 1.0,
                                                elbowParams(ElbowPhase.L1).pushCap,
                                            )
                                        else -> 1.0
                                    }
                                } else {
                                    1.0
                                }
                            val dipsCap =
                                if (exercised.family == ExerciseFamily.PROPADANJE) {
                                    minOf(
                                        safety.phaseCaps.dipsPct ?: 1.0,
                                        safety.dipsPhase?.let { phase -> dipsParams(phase).cap?.let { byWeek(it, 0) } }
                                            ?: 1.0,
                                    )
                                } else {
                                    1.0
                                }
                            val externalPct = minOf(limits.maxPct ?: 1.0, pctCap, dipsCap)
                            val cappedPct = item.pct?.let { minOf(it, externalPct) }
                            val baseCap =
                                if (item.baseValue != null &&
                                    cappedPct != null
                                ) {
                                    floor(item.baseValue * cappedPct).toInt()
                                } else {
                                    Int.MAX_VALUE
                                }
                            val repCap =
                                minOf(
                                    limits.maxRepsPerSet ?: Int.MAX_VALUE,
                                    tolerated?.repsPerSet ?: Int.MAX_VALUE,
                                    baseCap,
                                )
                            val formulas = block.meta.setFormulas?.get(item.position.toString())
                            val scheme =
                                item.repsScheme?.mapIndexed { index, reps ->
                                    val base = formulas?.getOrNull(index)?.baseValue ?: item.baseValue
                                    val pctLimit =
                                        if (base != null &&
                                            externalPct < 1.0
                                        ) {
                                            floor(base * externalPct).toInt()
                                        } else {
                                            Int.MAX_VALUE
                                        }
                                    minOf(
                                        reps,
                                        pctLimit,
                                        limits.maxRepsPerSet ?: Int.MAX_VALUE,
                                        tolerated?.repsPerSet ?: Int.MAX_VALUE,
                                    )
                                }
                            val capped =
                                item.copy(
                                    pct = cappedPct,
                                    reps = item.reps?.let { minOf(it, repCap) },
                                    repsScheme = scheme,
                                    targetRir = maxOf(item.targetRir ?: 0, 2),
                                )
                            val siblings = block.items.count { volumeKey(it) == key }
                            ItemAllowance(capped, minOf(available, sessionAvailable).coerceAtLeast(0) / siblings)
                        }
                    var sets = minOf(items.minOf { block.outerSets(it.item) }, limits.maxSets ?: Int.MAX_VALUE)
                    sets = minOf(sets, items.minOf { it.available })
                    if (sets <= 0) return@mapNotNull omit()
                    val doseCapped =
                        items.map { allowance ->
                            val item = allowance.item
                            allowance.copy(
                                item =
                                    item.copy(
                                        reps = item.reps?.let { minOf(it, allowance.available / sets) },
                                        durationSec = item.durationSec?.let { minOf(it, allowance.available / sets) },
                                    ),
                            )
                        }
                    if (doseCapped.any { allowance ->
                            val item = allowance.item
                            item.reps == 0 || item.durationSec == 0 ||
                                (!block.kind.schemeUsesSets && item.repsScheme?.any { it <= 0 } == true)
                        }
                    ) {
                        return@mapNotNull omit()
                    }
                    for (allowance in doseCapped) {
                        val item = allowance.item
                        val maxSets =
                            if (item.repsScheme != null && block.kind.schemeUsesSets) {
                                var sum = 0
                                item.repsScheme
                                    .take(sets)
                                    .takeWhile { dose ->
                                        if (dose <= 0 || sum + dose > allowance.available) {
                                            false
                                        } else {
                                            sum += dose
                                            true
                                        }
                                    }.size
                            } else {
                                val each = units(block, item, 1)
                                if (each == 0) sets else allowance.available / each
                            }
                        sets = minOf(sets, maxSets)
                    }
                    for ((key, group) in doseCapped.groupBy { volumeKey(it.item) }) {
                        val tolerated = safety.tolerated.firstOrNull { it.exercise == key.exercise }
                        val available =
                            minOf(
                                remaining[key] ?: 0,
                                if (key.unit == VolumeUnit.REPS) {
                                    tolerated?.totalPerSession?.minus(usedToday[key.exercise] ?: 0) ?: Int.MAX_VALUE
                                } else {
                                    Int.MAX_VALUE
                                },
                            )
                        while (sets > 0 && group.sumOf { units(block, it.item, sets) } > available) sets--
                    }
                    if (sets <= 0) return@mapNotNull omit()
                    val adjustedItems =
                        doseCapped.map { allowance ->
                            val item = allowance.item
                            val next = block.trimScheme(item, sets)
                            val used = units(block, next, sets)
                            val key = volumeKey(next)
                            remaining[key] = (remaining[key] ?: 0) - used
                            if (key.unit == VolumeUnit.REPS) {
                                usedToday[next.exerciseCode] = (usedToday[next.exerciseCode] ?: 0) + used
                            }
                            next
                        }
                    val restFromActual = block.items.mapNotNull { observedRest[it.exerciseCode] }.maxOrNull()
                    val restPerRepFromActual =
                        block.items
                            .mapNotNull { observedRestPerRep[it.exerciseCode] }
                            .maxOrNull()
                    val intervalFromActual = block.items.mapNotNull { observedInterval[it.exerciseCode] }.maxOrNull()
                    val next =
                        block
                            .copy(
                                sets = if (block.sets == null) null else sets,
                                restSec =
                                    block.restSec?.let { listOfNotNull(it, limits.minRestSec, restFromActual).max() },
                                restPerRepSec =
                                    block.restPerRepSec?.let { listOfNotNull(it, restPerRepFromActual).max() },
                                emomIntervalSec =
                                    if (block.kind == BlockKind.EMOM) {
                                        listOfNotNull(
                                            block.emomIntervalSec,
                                            limits.minEmomIntervalSec,
                                            intervalFromActual,
                                        ).maxOrNull()
                                    } else {
                                        block.emomIntervalSec
                                    },
                                items = adjustedItems,
                            ).syncSchemeMeta(block)
                    if (next.sets != block.sets) {
                        record(
                            day,
                            block,
                            null,
                            AdjustmentAction.REDUCE_SETS,
                            Dose(sets = block.sets),
                            Dose(sets = next.sets),
                            "volume",
                        )
                    }
                    if (next.restSec != block.restSec || next.restPerRepSec != block.restPerRepSec ||
                        next.emomIntervalSec != block.emomIntervalSec
                    ) {
                        record(
                            day,
                            block,
                            null,
                            AdjustmentAction.EXTEND_REST,
                            Dose(restSec = block.restSec ?: block.restPerRepSec ?: block.emomIntervalSec),
                            Dose(restSec = next.restSec ?: next.restPerRepSec ?: next.emomIntervalSec),
                            "density",
                        )
                    }
                    block.items.zip(next.items).forEach { (before, after) ->
                        if (before.reps != after.reps || before.repsScheme != after.repsScheme ||
                            before.durationSec != after.durationSec
                        ) {
                            record(
                                day,
                                block,
                                before,
                                AdjustmentAction.REDUCE_REPS,
                                Dose(
                                    reps = before.reps,
                                    repsScheme = before.repsScheme,
                                    durationSec = before.durationSec,
                                ),
                                Dose(
                                    reps = after.reps,
                                    repsScheme = after.repsScheme,
                                    durationSec = after.durationSec,
                                ),
                                "volume",
                            )
                        }
                        if (before.pct != after.pct) {
                            record(
                                day,
                                block,
                                before,
                                AdjustmentAction.REDUCE_PCT,
                                Dose(pct = before.pct),
                                Dose(pct = after.pct),
                                "pct",
                            )
                        }
                        if (before.targetRir != after.targetRir) {
                            record(
                                day,
                                block,
                                before,
                                AdjustmentAction.CHANGE_LOAD,
                                Dose(rir = before.targetRir),
                                Dose(rir = after.targetRir),
                                "effort",
                            )
                        }
                    }
                    next
                }
            day.copy(blocks = blocks)
        }
    val all = draft.modifications + changes
    return RecoveryOutcome(draft.copy(days = days, modifications = all), phase, RecoveryDisposition.APPLIED, changes)
}

private data class ItemAllowance(
    val item: GeneratedItem,
    val available: Int,
)

private enum class VolumeUnit { REPS, SECONDS, NONE }

private data class VolumeKey(
    val exercise: ExerciseCode,
    val unit: VolumeUnit,
)

private fun volumeKey(item: GeneratedItem): VolumeKey =
    VolumeKey(
        item.exerciseCode,
        when {
            item.reps != null || item.repsScheme != null -> VolumeUnit.REPS
            item.durationSec != null -> VolumeUnit.SECONDS
            else -> VolumeUnit.NONE
        },
    )

private fun units(
    block: GeneratedBlock,
    item: GeneratedItem,
    sets: Int,
): Int = block.repetitions(item, sets) + block.duration(item, sets)

private fun phaseReason(type: RecoveryPhaseType): ReasonCode =
    when (type) {
        RecoveryPhaseType.REACTIVE_DELOAD -> ReasonCode.REACTIVE_DELOAD
        RecoveryPhaseType.INJURY_DELOAD -> ReasonCode.INJURY_DELOAD
        RecoveryPhaseType.TAPER -> ReasonCode.TAPER
        else -> ReasonCode.PLANNED_DELOAD
    }
