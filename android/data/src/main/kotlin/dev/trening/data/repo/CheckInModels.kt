package dev.trening.data.repo

import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DayType
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.Side
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.rules.ReadinessRules
import java.time.LocalDate

// Modeli dnevnog check-in-a (T071, PRD F16.1, DB 5.2). `:app` ih prikazuje i popunjava; engine tipovi (`CheckIn`,
// `ReadinessInput`) ostaju unutar `CheckInRepository`.

/** Bol jedne regije u check-in-u (0-10). Lakat se pita po lokaciji (`spolja`, `unutra`), ostalo kao `opste`. */
data class PainAnswer(
    val region: BodyRegion,
    val location: PainLocation,
    val score: Int,
    val side: Side = Side.OBE,
)

/**
 * Odgovori korisnika. `null` skala je neodgovorena. [symptoms] je spisak novih ili neuobičajenih simptoma (prazan =
 * "ne"); [unusualFatigue] i [functionLoss] su iz proširenog upitnika, [morningHrBpm] iz polja pod "Više".
 */
data class CheckInAnswers(
    val sleepMin: Int? = null,
    val sleepQuality: Int? = null,
    val energy: Int? = null,
    val fatigue: Int? = null,
    val stress: Int? = null,
    val pain: List<PainAnswer> = emptyList(),
    val symptoms: List<SafetySymptom> = emptyList(),
    val morningHrBpm: Int? = null,
    val unusualFatigue: Boolean = false,
    val functionLoss: FunctionLoss? = null,
)

/** Izmena dana i razlog, grupisano po razlogu (isti oblik kao na "Danas"). */
typealias CheckInChange = TodayAdjustment

/**
 * Ishod provere (DB 5.2 korak 2) onako kako ga čita ekran. [changes] su izmene današnjeg snapshot-a pre početka
 * treninga; [missingRegions] su regije aktivne povrede bez unosa bola (bezbednosna provera nedostaje).
 */
data class CheckInResult(
    val date: LocalDate,
    val status: ReadinessStatus,
    val reasons: List<ReasonCode>,
    val changes: List<CheckInChange>,
    val sessionStatus: SessionStatus?,
    /** Trening je počeo ili je dan zatvoren: odgovori i snapshot se ne menjaju. */
    val locked: Boolean,
    /** Dan ima snapshot koji se još može dodatno smanjiti ([CheckInRepository.reduceFurther]). */
    val canReduceFurther: Boolean,
    val missingRegions: List<BodyRegion>,
    val answers: CheckInAnswers,
)

sealed interface CheckInOutcome {
    data class Saved(
        val result: CheckInResult,
    ) : CheckInOutcome

    /** Sesija je počela (ili je dan zatvoren): ništa nije upisano. [result] je trenutno stanje, ako check-in postoji. */
    data class Locked(
        val result: CheckInResult?,
    ) : CheckInOutcome
}

/** Jedno pitanje o bolu: regija i lokacija; [required] za regije aktivne povrede. */
data class PainSpec(
    val region: BodyRegion,
    val location: PainLocation,
    val required: Boolean,
)

/**
 * Sve što ekran traži pre prikaza: koje regije se pitaju, pragovi za "signal problema", Hashimoto kontekst (samo
 * prikaz, F13.3) i postojeća provera za danas ([existing]).
 */
data class CheckInSetup(
    val date: LocalDate,
    val dayType: DayType?,
    val pain: List<PainSpec>,
    val rules: ReadinessRules,
    /** `null` kad profil nema Hashimoto; inače stanje (nepoznato ako nije uneto). */
    val hashimoto: ThyroidStatus?,
    val existing: CheckInResult?,
)
