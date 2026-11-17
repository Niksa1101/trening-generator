package dev.trening.engine.rules

import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.SafetySymptom
import kotlinx.serialization.Serializable

// Verzionisana konfiguracija pravila (TECH 4.8). Vrednosti se nikad ne menjaju na mestu: nova vrednost = nov id
// u `RuleConfigs`. Append-only za kasnije tikete (README 5): novo polje ide na kraj svoje grupe, sa
// podrazumevanom vrednoscu, i menja pinovan hes v1 dok aplikacija nema stvarnih podataka (D126-engine, T009).
//
// Jedinice su u imenu i u KDoc-u: `Fraction` je razlomak (0.15 = 15%), `Hours`/`Sec`/`Weeks`/`Days` su
// vreme, skale 1-5 i 0-10 su ocene iz check-in-a.

/** Prag i akcija dnevne spremnosti (PRD F16.2). */
@Serializable
data class ReadinessRules(
    /** Zuto kad je san ispod ovoliko sati (h). */
    val sleepHoursYellowBelow: Double,
    /** Zuto kad je energija najvise ovoliko (skala 1-5). */
    val energyYellowAtMost: Int,
    /** Zuto kad je umor bar ovoliko (skala 1-5). */
    val fatigueYellowAtLeast: Int,
    /** Zuto kad je stres bar ovoliko (skala 1-5). */
    val stressYellowAtLeast: Int,
    /** Vise zutih signala: najmanje smanjenje planiranog volumena (razlomak). */
    val yellowMultiReductionMinFraction: Double,
    /** Vise zutih signala: najvece smanjenje planiranog volumena (razlomak). */
    val yellowMultiReductionMaxFraction: Double,
    /** Broj zutih signala od kog vazi "vise signala" (broj signala). */
    val yellowMultiSignals: Int,
    /** Dani licne baze; dok je manje, vaze konzervativni default-i (dani, F16.2 "prvih 7-14 dana"). */
    val personalBaselineMinDays: Int,
)

/** Trend i eskalacija (PRD F16.3). */
@Serializable
data class TrendRules(
    /** Prozor relevantnih treninga (broj treninga). */
    val windowSessions: Int,
    /** Lose tolerisanih treninga u prozoru za predlog (broj treninga; 2 od 3). */
    val badSessionsInWindow: Int,
    /** Pad standardizovanih performansi ispod uporedivog plana (razlomak). */
    val performanceDropFraction: Double,
)

/** Training max (PRD F19.2, F19.3). */
@Serializable
data class TrainingMaxRules(
    /** Najveci rast po odobrenoj reviziji (razlomak TM-a). */
    val revisionMaxIncreaseFraction: Double,
    /** Alternativni najveci rast po reviziji (ponavljanja), samo ako ne krsi ostale plafone. */
    val revisionMaxIncreaseReps: Int,
    /** Konzervativni faktor za TM iz pouzdanog maksimalnog testa bez povrede (mnozilac; 1.0 = bez faktora). */
    val conservativeFactor: Double,
)

/** Planirani deload, taper i prelaz (PRD 3.1, F18.1). */
@Serializable
data class DeloadRules(
    /** Planirani deload: najmanje smanjenje volumena (razlomak). */
    val plannedReductionMinFraction: Double,
    /** Planirani deload: najvece smanjenje volumena (razlomak). */
    val plannedReductionMaxFraction: Double,
    /** Podrazumevan broj prelaznih nedelja pred retest (nedelje). */
    val transitionWeeksDefault: Int,
)

/** Raspon jedne vezbe specijalizacije (PRD F20.2, F20.3). */
@Serializable
data class AccessoryRange(
    /** Radne serije po izlozenosti (serije). */
    val setsMin: Int,
    val setsMax: Int,
    /** Ponavljanja po seriji (ponavljanja). */
    val repsMin: Int,
    val repsMax: Int,
    /** Ciljani RIR (ponavljanja u rezervi). */
    val rirMin: Int,
    val rirMax: Int,
    /** Pauza izmedju serija (s). */
    val restSecMin: Int,
    val restSecMax: Int,
    /** Pocetni broj izlozenosti nedeljno (broj treninga). */
    val exposuresPerWeek: Int,
)

/** Specijalizacija (PRD F20). */
@Serializable
data class SpecializationRules(
    /** Smanjenje pomocnog incline volumena u normalnom rezimu, najmanje (razlomak; preferencija, ne kvota). */
    val inclineReductionMinFraction: Double,
    /** Smanjenje pomocnog incline volumena, najvise (razlomak). */
    val inclineReductionMaxFraction: Double,
    /** Decline sklek: 1-2 serije, 8-15 ponavljanja, 2-4 RIR, 90-150 s. */
    val decline: AccessoryRange,
    /** Odrucenje bucicama: 1-2 serije, 12-20 ponavljanja, 3-4 RIR, 60-90 s, 2 puta nedeljno. */
    val lateralRaise: AccessoryRange,
    /** Double progression: skok opterecenja tek kad su sve serije na gornjoj granici u ovoliko uporedivih izlozenosti (PRD F20.3). */
    val progressionExposuresAtTop: Int,
    /** Najvise izlozenosti nedeljno po dodatnoj vezbi (PRD F20.3: treca tek pri dobroj toleranciji; DB check 0-3). */
    val exposuresPerWeekMax: Int,
)

/** Lakat rezim (PRD F7.4, F7.8, F7.10, D6). */
@Serializable
data class ElbowRules(
    /** Najveci nedeljni rast po vezbi (razlomak; plafon, ne cilj). */
    val weeklyGrowthCapFraction: Double,
    /** Najkrace trajanje L/P faze pre predloga promene (nedelje). */
    val minPhaseWeeks: Int,
    /** Lakat deload posle ovoliko razvojnih nedelja (nedelje). */
    val deloadAfterDevelopmentWeeks: Int,
    /** Predlog faze: najmanji prozor od poslednje potvrdjene promene (dani). */
    val proposalMinDays: Int,
    /** Predlog faze: najmanje treninga u prozoru (broj treninga). */
    val proposalMinTrainings: Int,
)

/** Finalni validator (TECH 4.6). */
@Serializable
data class ValidatorRules(
    /** Najvise prolaza validator + zaokruzivanje do fiksne tacke (broj prolaza). */
    val maxFixpointPasses: Int,
)

/** Hard stop pravilo (PRD F17): simptom i obavezne akcije. Nema override (AT11). */
@Serializable
data class HardStopRule(
    val symptom: SafetySymptom,
    val actions: List<SafetyAction>,
)

/**
 * Par nezavisnih redukcija koje se smeju kombinovati (TECH 4.5 `combinable`). Ostale redukcije iste dimenzije
 * se ne mnoze: vazi najstroza. Par je neuredjen; `RuleConfig.isCombinable` ga proverava u oba smera.
 */
@Serializable
data class CombinablePair(
    val first: ReasonCode,
    val second: ReasonCode,
)

/** Granica korisnickog praga (`RuleOverrides`), ukljucivo. */
@Serializable
data class OverrideBound(
    val min: Double,
    val max: Double,
)

/** Sve inicijalne heuristike PRD v2 (TECH 4.8) pod jednim id-jem. */
@Serializable
data class RuleConfig(
    /** Id iz `RuleConfigs.byId`, npr. `rules-2026.11-v1`. */
    val id: String,
    val readiness: ReadinessRules,
    val trend: TrendRules,
    val trainingMax: TrainingMaxRules,
    val deload: DeloadRules,
    val specialization: SpecializationRules,
    val elbow: ElbowRules,
    val validator: ValidatorRules,
    /** Hard stop po simptomu (PRD F17); bez override kljuca. */
    val hardStop: List<HardStopRule>,
    val combinable: List<CombinablePair>,
    /** Opseg svakog `RuleOverrideKey` (po `code`). */
    val overrideBounds: Map<String, OverrideBound>,
) {
    /** Da li se dve redukcije smeju kombinovati (redosled nije bitan). */
    fun isCombinable(
        a: ReasonCode,
        b: ReasonCode,
    ): Boolean = combinable.any { (it.first == a && it.second == b) || (it.first == b && it.second == a) }

    /** Akcije za simptom; prazno ako simptom nije hard stop. */
    fun hardStopActions(symptom: SafetySymptom): List<SafetyAction> =
        hardStop.firstOrNull { it.symptom == symptom }?.actions.orEmpty()
}
