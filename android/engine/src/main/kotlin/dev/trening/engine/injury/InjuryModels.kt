@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.injury

import dev.trening.engine.elbow.PainLogEntry
import dev.trening.engine.elbow.PhaseProposal
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.Modification
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.RomStatus
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.ToleratedVolume
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

// Ugovor `evaluateInjury` (PRD F17). Stub (T009); T038 ga implementira i sme da doda polja.
// `SafetyConstraints` je ulaz finalnog validatora (T039) i readiness-a (T047).

/** Jedno ogranicenje (DB `user_restriction` ili izvedeno iz L/P faze). Polja koja vrsta ne koristi su null. */
@Serializable
data class Restriction(
    val kind: RestrictionKind,
    val exercise: ExerciseCode? = null,
    val family: ExerciseFamily? = null,
    val pattern: Pattern? = null,
    /** Za `limit_reps_per_set` / `limit_total_per_session` (ponavljanja). */
    val limit: Int? = null,
    val reason: ReasonCode? = null,
)

/** Plafoni faze su razlicite dimenzije; validator bira najstrozi plafon po dimenziji. */
@Serializable
data class PhaseCaps(
    val pullPct: Double? = null,
    val pushPct: Double? = null,
    val dipsPct: Double? = null,
    val pullVolumeFactor: Double? = null,
    val pushVolumeFactor: Double? = null,
    val maxPullDays: Int? = null,
    /** Najstrozi faktor pauze iz aktivnih L/P faza; veci faktor produzava pauzu. */
    val restFactor: Double? = null,
    val minEmomIntervalSec: Int? = null,
)

/** Najstroza vazeca bezbednosna ogranicenja za dan ili nedelju. */
@Serializable
data class SafetyConstraints(
    val elbowPhase: ElbowPhase? = null,
    val dipsPhase: DipsPhase? = null,
    val restrictions: List<Restriction> = emptyList(),
    /** Aktivan hard stop: pogodjeni rad (ili cela sesija) se ne izvodi. */
    val hardStop: Boolean = false,
    val actions: List<SafetyAction> = emptyList(),
    val tolerated: List<ToleratedVolume> = emptyList(),
    val phaseCaps: PhaseCaps = PhaseCaps(),
    val forbiddenBlockKinds: List<BlockKind> = emptyList(),
) {
    /** Isti upit radi za stavku bilo gde u planu, ukljucujuci ugnjezdene ABS/HIIT i active rest stavke. */
    fun forbids(
        exercise: ExerciseCode,
        blockKind: BlockKind? = null,
    ): Boolean {
        if (SafetyAction.STOP_SESSION in actions || SafetyAction.URGENT_CARE in actions) return true
        if (blockKind != null && blockKind in forbiddenBlockKinds) return true
        val def =
            dev.trening.engine.catalog
                .getExercise(exercise)
        if (!def.isAllowedIn(elbowPhase, dipsPhase)) return true
        return restrictions.any { restriction ->
            when (restriction.kind) {
                RestrictionKind.FORBID_EXERCISE -> restriction.exercise == exercise
                RestrictionKind.FORBID_FAMILY -> restriction.family == def.family
                RestrictionKind.FORBID_PATTERN -> restriction.pattern == def.pattern
                RestrictionKind.FORBID_HANG -> def.hang
                RestrictionKind.LIMIT_REPS_PER_SET, RestrictionKind.LIMIT_TOTAL_PER_SESSION -> false
            }
        }
    }
}

/** Merljive cinjenice jednog treninga, zasebno za L i P. Null znaci da podatak nije unet. */
@Serializable
data class PhaseCheck(
    val kind: PhaseKind,
    val planDayId: String,
    val plannedDoseCompleted: Boolean? = null,
    val goodTechnique: Boolean? = null,
    val functionLoss: FunctionLoss? = null,
    val rom: RomStatus? = null,
    val adverseTrend: Boolean? = null,
)

@Serializable
enum class MissingEvidenceField {
    DURING_LOG,
    MORNING_LOG,
    PHASE_CHECK,
    PLANNED_DOSE,
    TECHNIQUE,
    FUNCTION,
    ROM,
    TREND,
}

@Serializable
data class MissingEvidence(
    val kind: PhaseKind,
    val planDayId: String,
    val field: MissingEvidenceField,
)

/** Trening ([planDayId]) čiji je bol za vrstu [kind] već vratio fazu (D227). */
@Serializable
data class SpentTraining(
    val kind: PhaseKind,
    val planDayId: String,
)

@Serializable
data class InjuryInput(
    val region: BodyRegion,
    val status: InjuryStatus? = null,
    val elbowPhase: ElbowPhase? = null,
    val dipsPhase: DipsPhase? = null,
    /** Simptomi prijavljeni danas (check-in, "Prijavi problem", tokom treninga). */
    val symptoms: List<SafetySymptom> = emptyList(),
    val painLogs: List<PainLogEntry> = emptyList(),
    val phaseHistory: List<PhaseHistoryEntry> = emptyList(),
    val functionLoss: FunctionLoss? = null,
    val rom: RomStatus? = null,
    val tolerated: List<ToleratedVolume> = emptyList(),
    /** Prvi dan ciklusa (prozor predloga faze). */
    val cycleStart: LocalDate? = null,
    val phaseChecks: List<PhaseCheck> = emptyList(),
    val userRestrictions: List<Restriction> = emptyList(),
    /** Ne ulaze ponovo u pravilo bola za tu vrstu faze. */
    val spentTrainings: List<SpentTraining> = emptyList(),
)

@Serializable
data class InjuryOutcome(
    val constraints: SafetyConstraints,
    val proposals: List<PhaseProposal> = emptyList(),
    val assessmentRequired: Boolean = false,
    val reasons: List<ReasonCode> = emptyList(),
    val modifications: List<Modification> = emptyList(),
    val stamp: EngineStamp,
    val missingEvidence: List<MissingEvidence> = emptyList(),
)
