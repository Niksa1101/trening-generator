@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.injury

import dev.trening.engine.elbow.PainLogEntry
import dev.trening.engine.elbow.PhaseProposal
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
)

@Serializable
data class InjuryOutcome(
    val constraints: SafetyConstraints,
    val proposals: List<PhaseProposal> = emptyList(),
    val assessmentRequired: Boolean = false,
    val reasons: List<ReasonCode> = emptyList(),
    val modifications: List<Modification> = emptyList(),
    val stamp: EngineStamp,
)
