package dev.trening.data.repo

import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.RomStatus
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.SafetySymptom
import kotlinx.serialization.Serializable
import java.time.LocalDate

// Ugovor toka "Prijavi problem" (T079, PRD F7.1, F17, DB 5.5). Tekst na srpskom gradi `:app`; ovde su samo kodovi.

/** Šta je korisnik prijavio. */
sealed interface ProblemReport {
    /** Simptomi sa hard stop liste (PRD F17); nikad nemaju override (AT11). [region] važi za lokalne simptome. */
    data class HardStop(
        val symptoms: Set<SafetySymptom>,
        val region: BodyRegion?,
    ) : ProblemReport {
        init {
            require(symptoms.isNotEmpty()) { "Hard stop traži bar jedan simptom" }
        }
    }

    /** "Imam bol / ograničenje" u laktu: uključuje ili pooštrava lakat režim odmah (F7.1). */
    data class Limitation(
        val rom: RomStatus? = null,
        val functionLoss: FunctionLoss? = null,
    ) : ProblemReport
}

/** Kako se promenio lakat režim. */
enum class ElbowChangeKind {
    /** Režim je uključen (L0/P0 ili bezbedan prenos poslednje potvrđene faze). */
    ACTIVATED,

    /** Aktivan režim je pooštren (faza jednu nazad). */
    TIGHTENED,

    /** Režim je već najstroži (L0 i P0); ograničenja važe i dalje. */
    UNCHANGED,
}

@Serializable
data class ElbowChange(
    val kind: ElbowChangeKind,
    val fromElbow: ElbowPhase? = null,
    val fromDips: DipsPhase? = null,
    val elbow: ElbowPhase,
    val dips: DipsPhase,
    /** Aktivacija je nastavila poslednju potvrđenu fazu prethodne epizode (F7.2), umesto L0/P0. */
    val carriedOver: Boolean = false,
)

/** Ishod preračuna budućih dana (bezbednosna revizija, DB 5.5 korak 3). */
@Serializable
sealed interface ReplanOutcome {
    /** Revizija je upisana i potvrđena odmah, važi od [from]. */
    @Serializable
    data class Revised(
        val planVersionId: Long,
        val from: String,
    ) : ReplanOutcome

    /** Lakat režim se nije menjao ili nema aktivnog režima. */
    @Serializable
    data object NotNeeded : ReplanOutcome

    /** Nema ciklusa u toku ili sačuvanog plana: buduće dane će napraviti generator sa istim ograničenjima. */
    @Serializable
    data object NoPlan : ReplanOutcome

    /** Plan već poštuje ograničenja ili nema dana koji se sme zameniti. */
    @Serializable
    data object NothingToRevise : ReplanOutcome

    /** Stanje se promenilo usred računanja; posao ostaje na čekanju i ponavlja se. */
    @Serializable
    data object Pending : ReplanOutcome
}

/** Ishod prijave; ponovljena prijava sa istim ključem vraća isti ishod ([repeated] = true) i ništa ne upisuje. */
@Serializable
data class ReportOutcome(
    val safetyEventId: Long? = null,
    /** Najstroža akcija hard stop-a; `null` za "Imam bol / ograničenje". */
    val action: SafetyAction? = null,
    val elbow: ElbowChange? = null,
    /** Broj stavki današnjeg treninga u toku kojima su preostale serije prekinute. */
    val stoppedItems: Int = 0,
    /** Trening u toku je zatvoren (`end_reason = safety_stop`). */
    val sessionClosed: Boolean = false,
    /** Današnji trening koji nije počeo je preskočen (razlog `safety`). */
    val todaySkipped: Boolean = false,
    val replan: ReplanOutcome = ReplanOutcome.NotNeeded,
    val repeated: Boolean = false,
)

/** Hard stop koji još nije rešen: uputstvo ostaje na ekranu i na "Danas" (D101 pravilo 1). */
data class SafetyEventView(
    val id: Long,
    val localDate: LocalDate,
    val symptoms: List<SafetySymptom>,
    val region: BodyRegion?,
    val action: SafetyAction,
    val acknowledged: Boolean,
    /** Rešavanje je moguće tek narednog dana (nema override-a istog dana, AT11). */
    val canResolve: Boolean,
)

/** Šta ekran "Prijavi problem" prikazuje pre prijave. */
data class ProblemState(
    val today: LocalDate,
    val unresolved: List<SafetyEventView>,
    /** Faze aktivnog lakat režima, ili `null` kad režim nije uključen. */
    val elbow: ElbowPhases?,
    val sessionInProgress: Boolean,
)
