package dev.trening.engine.injury

import dev.trening.engine.catalog.Tissue
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.elbow.azAllowed
import dev.trening.engine.elbow.byWeek
import dev.trening.engine.elbow.dipsParams
import dev.trening.engine.elbow.elbowParams
import dev.trening.engine.elbow.pullCapFor
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.SafetyAction
import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal fun injuryConstraints(
    input: InjuryInput,
    elbow: ElbowPhase?,
    dips: DipsPhase?,
    actions: List<SafetyAction>,
    on: LocalDate,
    /** Nedelja u fazi kada je pozivalac zna iz projekcije; inace se racuna od sidra iz istorije. */
    elbowWeek: Int? = null,
    dipsWeek: Int? = null,
): SafetyConstraints {
    for (r in input.userRestrictions) {
        if (r.limit != null && r.limit < 0) throw EngineException("invalid_input", "Ogranicenje ne sme biti negativno")
    }
    val lWeek = elbowWeek ?: elbow?.let { weekInPhase(input, PhaseKind.L, it.code, on) } ?: 0
    val pWeek = dipsWeek ?: dips?.let { weekInPhase(input, PhaseKind.P, it.code, on) } ?: 0
    val restrictions = mutableListOf<Restriction>()
    restrictions += input.userRestrictions
    if (dips != null && dips != DipsPhase.P4) {
        restrictions +=
            Restriction(
                RestrictionKind.FORBID_FAMILY,
                family = ExerciseFamily.PROPADANJE,
                reason = ReasonCode.INJURY_FORBIDDEN_FAMILY,
            )
    }
    if (elbow != null) {
        for (code in ExerciseCode.entries) {
            val exercise = getExercise(code)
            val unstableEntry =
                exercise.entryStableWeeks > 0 &&
                    (
                        (elbow == exercise.allowedElbowPhases.firstOrNull() && lWeek < exercise.entryStableWeeks) ||
                            (dips == exercise.allowedDipsPhases.firstOrNull() && pWeek < exercise.entryStableWeeks)
                    )
            if (!exercise.isAllowedIn(elbow, dips) || unstableEntry ||
                (code == ExerciseCode.APSOLUTNI_ZGIB && !azAllowed(elbow, lWeek))
            ) {
                restrictions +=
                    Restriction(
                        RestrictionKind.FORBID_EXERCISE,
                        exercise = code,
                        reason = ReasonCode.INJURY_FORBIDDEN_FAMILY,
                    )
            }
        }
    }
    if (SafetyAction.STOP_AFFECTED in actions && SafetyAction.STOP_SESSION !in actions) {
        val affected =
            when (input.region) {
                BodyRegion.ELBOW, BodyRegion.SHOULDER, BodyRegion.WRIST -> listOf(Pattern.VUCA, Pattern.POTISAK)
                BodyRegion.KNEE -> listOf(Pattern.NOGE)
                BodyRegion.LOWER_BACK, BodyRegion.OTHER -> Pattern.entries
            }
        restrictions +=
            affected.map { pattern ->
                Restriction(RestrictionKind.FORBID_PATTERN, pattern = pattern, reason = ReasonCode.SAFETY_STOP)
            }
        val tissues =
            when (input.region) {
                BodyRegion.ELBOW -> setOf(Tissue.ELBOW_OUTER, Tissue.ELBOW_INNER, Tissue.ELBOW_POSTERIOR)
                BodyRegion.SHOULDER -> setOf(Tissue.SHOULDER)
                BodyRegion.WRIST -> setOf(Tissue.WRIST_GRIP)
                BodyRegion.KNEE -> setOf(Tissue.KNEE)
                BodyRegion.LOWER_BACK -> setOf(Tissue.LOWER_BACK)
                BodyRegion.OTHER -> emptySet()
            }
        val stopHangs = input.region in setOf(BodyRegion.ELBOW, BodyRegion.SHOULDER, BodyRegion.WRIST)
        if (stopHangs) {
            restrictions += Restriction(RestrictionKind.FORBID_HANG, reason = ReasonCode.SAFETY_STOP)
        }
        // For an acute stop every catalogued load on the affected tissue counts, including LOW.
        restrictions +=
            ExerciseCode.entries.mapNotNull { code ->
                val exercise = getExercise(code)
                if (exercise.pattern !in affected && !(stopHangs && exercise.hang) &&
                    exercise.tissues.any { it.tissue in tissues }
                ) {
                    Restriction(RestrictionKind.FORBID_EXERCISE, exercise = code, reason = ReasonCode.SAFETY_STOP)
                } else {
                    null
                }
            }
    }
    val l = elbow?.let(::elbowParams)
    val p = dips?.let(::dipsParams)
    val caps =
        PhaseCaps(
            pullPct = elbow?.let { pullCapFor(it, lWeek) },
            pushPct = l?.pushCap,
            dipsPct = p?.cap?.let { byWeek(it, pWeek) },
            pullVolumeFactor = l?.volume?.vuca,
            pushVolumeFactor = l?.volume?.potisak,
            maxPullDays = l?.maxPullDays,
            restFactor = listOfNotNull(l?.restFactor, p?.restFactor).maxOrNull(),
            minEmomIntervalSec = if (elbow != null && elbow.ordinal <= ElbowPhase.L2.ordinal) 60 else null,
        )
    val blocks =
        if (elbow == null) {
            emptyList()
        } else {
            buildList {
                add(BlockKind.PENALTY)
                if (elbow.ordinal <= ElbowPhase.L2.ordinal) {
                    add(BlockKind.TOP_BACKOFF)
                    add(BlockKind.MYO)
                }
            }
        }
    return SafetyConstraints(
        elbowPhase = elbow,
        dipsPhase = dips,
        restrictions =
            restrictions.distinct().sortedWith(
                compareBy(
                    { it.kind.code },
                    { it.exercise?.code ?: "" },
                    { it.family?.code ?: "" },
                    { it.pattern?.code ?: "" },
                ),
            ),
        hardStop = actions.isNotEmpty(),
        actions = actions,
        tolerated = input.tolerated.sortedBy { it.exercise.code },
        phaseCaps = caps,
        forbiddenBlockKinds = blocks,
    )
}

private fun weekInPhase(
    input: InjuryInput,
    kind: PhaseKind,
    code: String,
    on: LocalDate,
): Int = (ChronoUnit.DAYS.between(phaseAnchor(input, kind, code, on), on).coerceAtLeast(0) / 7).toInt()
