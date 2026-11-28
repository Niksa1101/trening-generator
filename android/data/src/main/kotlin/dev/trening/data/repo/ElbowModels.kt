package dev.trening.data.repo

import dev.trening.engine.elbow.PhaseProposal
import dev.trening.engine.injury.ElbowExitCheck
import dev.trening.engine.injury.MissingEvidence
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.PhaseTrigger
import dev.trening.engine.model.RomStatus
import dev.trening.engine.model.Side
import java.time.LocalDate

// Ugovor bol loga, ekrana Lakat i odluka o fazi (T080, PRD F7.7-F7.11, DB 3.7). Zdravstvene vrednosti se nikad
// ne loguju; ovi tipovi idu samo između `:data` i ekrana.

/** Jedno od četiri merenja (F7.7): lakat (levi/desni) × strana (spolja/unutra). */
data class PainCellKey(
    val side: Side,
    val location: PainLocation,
) {
    companion object {
        /** Redosled forme: levi spolja, levi unutra, desni spolja, desni unutra. */
        val ALL: List<PainCellKey> =
            listOf(
                PainCellKey(Side.LEVI, PainLocation.SPOLJA),
                PainCellKey(Side.LEVI, PainLocation.UNUTRA),
                PainCellKey(Side.DESNI, PainLocation.SPOLJA),
                PainCellKey(Side.DESNI, PainLocation.UNUTRA),
            )
    }
}

/**
 * Unos bola za trening na [date]: [moment] je `tokom` (unos posle treninga: najjači bol tokom treninga) ili
 * `sutradan` (jutro posle treninga). [scores] ima sve četiri ćelije, 0-10.
 */
data class PainEntry(
    val date: LocalDate,
    val moment: PainMoment,
    val scores: Map<PainCellKey, Int>,
    val rom: RomStatus? = null,
    val functionLoss: FunctionLoss? = null,
    val exercise: ExerciseCode? = null,
    val note: String? = null,
)

/** Zašto se unos ne prima. */
enum class PainNotAllowed {
    /** Lakat režim nije uključen. */
    NO_ELBOW_MODE,

    /** Jutarnji unos za trening koji je danas ili u budućnosti (DB 3.7). */
    MORNING_TOO_EARLY,

    /** Datum je u budućnosti ili predaleko u prošlosti. */
    OUT_OF_RANGE,

    /** Moment koji ovaj ekran ne pita. */
    WRONG_MOMENT,
}

/** Šta forma pita za [date] i [moment] i šta je već sačuvano. */
data class PainEntrySetup(
    val date: LocalDate,
    val moment: PainMoment,
    val notAllowed: PainNotAllowed?,
    val saved: PainEntry?,
    /** Vežbe iz treninga tog dana (opcioni izbor vežbe); prazno kad trening nema snapshot. */
    val exercises: List<ExerciseCode>,
    /** Postoji odrađena sesija tog dana. */
    val trained: Boolean,
    /** Značajan gubitak funkcije u ovom unosu zaustavlja rad (D229), pa ekran upozorava pre čuvanja. */
    val lossStopsWork: Boolean,
)

/** Ishod procene faze posle unosa. */
data class PhaseEvaluation(
    /** Vrste faze kojima je odmah primenjeno vraćanje (bez potvrde, F17). */
    val regressed: List<PhaseKind> = emptyList(),
    /** Vrste faze za koje čeka predlog (napred ili ponovi) sa potvrdom. */
    val proposed: List<PhaseKind> = emptyList(),
    /** Šta nedostaje za napredovanje (AT12: jutarnji unos). */
    val missing: List<MissingEvidence> = emptyList(),
    /** Procena nije uspela; unos je ipak sačuvan. */
    val failed: Boolean = false,
)

sealed interface PainSaveOutcome {
    data class Saved(
        val evaluation: PhaseEvaluation,
        /** Hard stop zbog značajnog gubitka funkcije (D229); `null` kad ga unos ne traži. */
        val safetyStop: ReportOutcome? = null,
    ) : PainSaveOutcome

    data class NotAllowed(
        val reason: PainNotAllowed,
    ) : PainSaveOutcome
}

/** Aktivna epizoda lakta za ekran. */
data class ElbowEpisode(
    val id: Long,
    val version: Int,
    val status: InjuryStatus,
    val activatedOn: LocalDate,
    val elbow: ElbowPhase,
    val dips: DipsPhase,
    val elbowSince: LocalDate?,
    val dipsSince: LocalDate?,
)

/** Potvrđena odluka o fazi (istorija po datumu). */
data class PhaseHistoryRow(
    val date: LocalDate,
    val kind: PhaseKind,
    val from: String?,
    val to: String,
    val decision: PhaseDecisionKind,
    val trigger: PhaseTrigger,
)

/** Otvoren predlog faze; [planVersionId] je otvorena revizija plana koja ga sprovodi ("Potvrdi promenu"). */
data class OpenPhaseProposal(
    val id: Long,
    val version: Int,
    val kind: PhaseKind,
    val from: String?,
    val to: String,
    val decision: PhaseDecisionKind,
    val proposal: PhaseProposal?,
    val explanation: String?,
    val planVersionId: Long?,
)

/** Unos koji se čeka: jutarnji za juče/prekjuče, ili posle treninga za danas/juče. */
data class PendingPainLog(
    val date: LocalDate,
    val moment: PainMoment,
)

data class ElbowOverview(
    val today: LocalDate,
    val episode: ElbowEpisode?,
    val history: List<PhaseHistoryRow>,
    val proposals: List<OpenPhaseProposal>,
    val pending: List<PendingPainLog>,
    val missing: List<MissingEvidence>,
    /** Kriterijumi engine-a; [canTurnOff] dodaje i to da nema otvorenog predloga. */
    val exit: ElbowExitCheck?,
    /** Drugi otvoreni predlog plana mora da se reši pre formiranja revizije faze. */
    val blockingPlanVersionId: Long? = null,
) {
    val canTurnOff: Boolean get() = episode != null && exit?.met == true && proposals.isEmpty()
}

sealed interface PhaseDecisionResult {
    data object Applied : PhaseDecisionResult

    /** Stanje se promenilo (nova verzija epizode ili predloga): ekran se učitava ponovo. */
    data object Stale : PhaseDecisionResult

    data object Missing : PhaseDecisionResult
}

sealed interface TurnOffResult {
    data object Done : TurnOffResult

    /** Kriterijumi nisu ispunjeni (ili čeka predlog); režim ostaje. */
    data object NotAllowed : TurnOffResult

    data object Stale : TurnOffResult
}

/** Srpsko obrazloženje predloga (`phase_decision.explanation`, revizija); piše ga `:app`. */
fun interface PhaseExplainer {
    fun explain(
        proposal: PhaseProposal,
        today: LocalDate,
    ): String
}
