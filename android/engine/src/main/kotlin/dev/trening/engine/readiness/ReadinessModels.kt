@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.readiness

import dev.trening.engine.elbow.ProjectionWeek
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.Side
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

// Ugovor `evaluateReadiness` (PRD F16).
// `CheckIn` i `SessionTolerance` deli i `evaluateRetestReadiness` (RetestModels.kt).

/** Lokalni bol po regiji (0-10), nezavisna kontrola od readiness-a (F16.2). */
@Serializable
data class RegionPain(
    val region: BodyRegion,
    val side: Side,
    val score: Int,
)

/** Dnevni check-in pre treninga (F16.1); null polje = nije uneto. */
@Serializable
data class CheckIn(
    val date: LocalDate,
    /** Sati sna (h). */
    val sleepHours: Double? = null,
    /** Kvalitet sna, energija, umor, stres: skala 1-5. */
    val sleepQuality: Int? = null,
    val energy: Int? = null,
    val fatigue: Int? = null,
    val stress: Int? = null,
    val pain: List<RegionPain> = emptyList(),
    val newSymptoms: List<SafetySymptom> = emptyList(),
    /** Jutarnji puls (otkucaja/min), opciono. */
    val restingHeartRate: Int? = null,
    val restingHeartRateReliable: Boolean = false,
    val unusualFatigue: Boolean = false,
    val functionLoss: FunctionLoss? = null,
)

/** Uslovi u kojima je meren jedan pokret. Null označava da uslov nije primenljiv na taj pokret. */
@Serializable
data class MovementConditions(
    val exercise: ExerciseCode,
    val band: String? = null,
    val supportHeightCm: Int? = null,
    val tempo: String? = null,
    val variantCode: String? = null,
    val loadG: Int? = null,
)

/** Potpis uporedive sesije. Pokreti su u redosledu iz plana; nepotpun potpis se izostavlja. */
@Serializable
data class SessionComparisonKey(
    val templateVersion: String,
    val templateDay: Int,
    val movements: List<MovementConditions>,
)

/** Tolerancija jednog relevantnog treninga (F16.3 trend). */
@Serializable
data class SessionTolerance(
    val date: LocalDate,
    val toleratedWell: Boolean,
    /** Session RPE 1-10. */
    val sessionRpe: Int? = null,
    /** Ostvareno / uporedivo planirano (1.0 = plan); null kad poredjenje nije uporedivo. */
    val performanceRatio: Double? = null,
    /** Namerno modifikovana sesija se ne racuna kao neuspeh (F16.3 PK). */
    val intentionallyModified: Boolean = false,
    val comparison: SessionComparisonKey? = null,
    /** Ostvareni RIR je lošiji od ciljnog pod istim uslovima. */
    val worseRir: Boolean = false,
)

/** Potvrđena istorija faza i nedelje plana: iz njih sledi nedelja u fazi sačuvanog dana, kao u generatoru. */
@Serializable
data class PhaseTimeline(
    val history: List<PhaseHistoryEntry> = emptyList(),
    val calendar: List<ProjectionWeek> = emptyList(),
)

@Serializable
data class ReadinessInput(
    val checkIn: CheckIn? = null,
    /** Planirani dan (baseline ili odobrena revizija); null za dan odmora. */
    val plannedDay: DraftDay? = null,
    val recentSessions: List<SessionTolerance> = emptyList(),
    val safety: SafetyConstraints? = null,
    val comparison: SessionComparisonKey? = null,
    val recentCheckIns: List<CheckIn> = emptyList(),
    val activeInjuryRegions: List<BodyRegion> = emptyList(),
    val phaseTimeline: PhaseTimeline = PhaseTimeline(),
)

@Serializable
data class ReadinessOutcome(
    val status: ReadinessStatus,
    /** Prilagodjen dan (session snapshot), vec proveren validatorom. */
    val adjustedDay: DraftDay? = null,
    /** Trend trazi predlog reaktivnog deloada (uz potvrdu). */
    val proposeReactiveDeload: Boolean = false,
    val reasons: List<ReasonCode> = emptyList(),
    val modifications: List<Modification> = emptyList(),
    val stamp: EngineStamp,
    val proposeTrainingMaxRevision: Boolean = false,
    val requiresSafetyCheck: Boolean = false,
)
