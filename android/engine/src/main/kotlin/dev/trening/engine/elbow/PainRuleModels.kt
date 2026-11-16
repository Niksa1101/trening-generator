package dev.trening.engine.elbow

import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.Side
import kotlinx.serialization.Serializable

// Ugovor `proposePhase` (Sistem 13.4, TS elbow/pain-rule.ts). Stub (T009); T022 ga portuje i sme da doda polja.
// Datumi su ISO stringovi kao u ostalim legacy modelima (T004).

/** Jedan `pain_log` unos + datum treninga na koji se odnosi (TS `PainLogEntry`). */
@Serializable
data class PainLogEntry(
    val id: String,
    val planDayId: String,
    /** Datum treninga (`YYYY-MM-DD`). */
    val date: String,
    val moment: PainMoment,
    /** TS `arm`. */
    val arm: Side,
    /** TS `side` (spolja / unutra). */
    val side: PainLocation,
    /** Bol 0-10. */
    val score: Int,
    val exerciseCode: ExerciseCode? = null,
)

/** Opcije predloga (TS `ProposeOptions`). */
@Serializable
data class ProposeOptions(
    /** Prvi dan ciklusa: od njega se broji prozor ako nema potvrdjene promene. */
    val startDate: String,
)

/** Najgori trening u prozoru (TS `worst`). */
@Serializable
data class WorstTraining(
    val planDayId: String,
    val date: String,
    val during: Int? = null,
    val nextDay: Int? = null,
)

/** Predlog promene L ili P faze (TS `PhaseProposal`); `from`/`to` su kodovi faze (`L1`, `P2`). */
@Serializable
data class PhaseProposal(
    val kind: PhaseKind,
    val from: String,
    val to: String,
    val decision: PhaseDecisionKind,
    /** `pain_log` id-jevi koji su odlucili. */
    val evidence: List<String>,
    val worst: WorstTraining,
    val windowStart: String,
    val trainings: Int,
)
