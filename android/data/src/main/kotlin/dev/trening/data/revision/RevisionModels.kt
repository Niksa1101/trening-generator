package dev.trening.data.revision

import dev.trening.engine.model.AdjustmentScope
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.Modification
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TrainingDayRole
import java.time.LocalDate

// Ugovor generičkog toka revizije plana (T059, DB 5.4): engine računa, ovde se samo upisuje, potvrđuje ili odbija.
// Svi tokovi promene (TM, L/P faza, deload, podešavanja, bezbednost) pune isti `RevisionDraft`.

/** Sirov ulaz koji je engine koristio: upisuje se kao `plan_version.inputs_json` i nikad se ne parsira (DB 1.5). */
data class RevisionInputs(
    val inputsJson: String,
    /** SHA-256 kanonskog ulaza. */
    val inputsHash: String,
    val templateVersion: String,
    /** `rule_config.id` efektivne konfiguracije pravila. */
    val ruleConfigId: Long,
)

/** Entitet čiju potvrdu nosi revizija; potvrđuje se u istoj transakciji (DB 5.4 korak 9). */
sealed interface RevisionCause {
    data class Accessory(
        val progressId: Long,
    ) : RevisionCause

    /** Predlog L/P faze lakta (`phase_decision`). */
    data class Phase(
        val decisionId: Long,
    ) : RevisionCause

    /** Predlog prelazne faze: deload, taper, bridge, pauza (`recovery_phase`). */
    data class Recovery(
        val phaseId: Long,
    ) : RevisionCause
}

/**
 * Rezultat engine-a spreman za upis. [plan] nosi dane i nedelje; upisuju se samo dani `>= effective_from`.
 *
 * Predlog promene training max-a (F19.3) ne ide kroz [causes]: revizija TM-a koju plan koristi je u
 * [trainingMaxes] (`plan_version_training_max`), pa se svaka revizija sa statusom `proposed` potvrđuje zajedno
 * sa planom.
 */
data class RevisionDraft(
    val cycleId: Long,
    val plan: GeneratedPlan,
    /** `cycle.version` u trenutku računanja. */
    val basedOnVersion: Int,
    val reason: ReasonCode,
    /** `safety` revizije se potvrđuju odmah, bez koraka korisnika (DB 5.5, F17). */
    val source: ChangeSource,
    val inputs: RevisionInputs,
    val scope: AdjustmentScope = AdjustmentScope.CYCLE,
    /** Najviše 600 znakova. */
    val explanation: String? = null,
    /** Argumenti za srpski tekst razloga (`ReasonText.of(reason, args)`), čuvaju se uz sažetak razlike. */
    val reasonArgs: Map<String, String> = emptyMap(),
    /** Uloga dana po ISO datumu (slot mapper, T029); dan bez uloge dobija podrazumevanu. */
    val dayRoles: Map<String, TrainingDayRole> = emptyMap(),
    /** Izmene pipeline-a; upisuju se u `provenance_json` i kao `plan_adjustment` sažetak. */
    val modifications: List<Modification> = emptyList(),
    /** Revizija training max-a po bazi koju plan koristi (`training_max_revision.id`). */
    val trainingMaxes: Map<TestCode, Long> = emptyMap(),
    /** `recovery_phase.id` po indeksu nedelje (`plan_week.recovery_phase_id`). */
    val recoveryPhaseByWeek: Map<Int, Long> = emptyMap(),
    /** `null` = do kraja ciklusa. */
    val effectiveTo: LocalDate? = null,
    val causes: List<RevisionCause> = emptyList(),
)

/** Ishod [dev.trening.data.repo.PlanRevisionRepository.propose]. */
sealed interface ProposeResult {
    /**
     * Revizija je upisana (ili već postoji za isti ključ, [created] = `false`). [status] je `proposed`, a kod
     * `safety` revizije `confirmed`.
     */
    data class Proposed(
        val planVersionId: Long,
        val status: DecisionStatus,
        val effectiveFrom: LocalDate,
        val created: Boolean,
    ) : ProposeResult

    /** Ciklus se promenio posle računanja ([RevisionDraft.basedOnVersion]); engine računa ponovo. */
    data object Stale : ProposeResult

    /** Nema dana koji bi mogao da se zameni, ili plan nema dane od `effective_from`. */
    data object NothingToRevise : ProposeResult

    /** Ciklus nema baseline, ne postoji ili nije u toku; razlog za tekst. */
    data class NotRevisable(
        val reason: ReasonCode,
    ) : ProposeResult
}

/** Ishod potvrde ili odbijanja predloga. */
sealed interface RevisionDecision {
    /** Primenjeno (ili ponovljen poziv sa istim ključem vratio sačuvan rezultat). */
    data class Applied(
        val planVersionId: Long,
        val status: DecisionStatus,
    ) : RevisionDecision

    /**
     * Osnova predloga se promenila (ciklus, uzrok ili dan od kog važi): predlog je `obsolete`, a engine računa
     * ponovo ("Stanje se promenilo").
     */
    data object Stale : RevisionDecision

    /** Prelaz nije dozvoljen (npr. predlog je već odlučen); [reason] je kod odbijanja. */
    data class NotAllowed(
        val reason: ReasonCode,
    ) : RevisionDecision

    /** Predlog ne postoji. */
    data object Missing : RevisionDecision
}

/** Stanje predloga za ekran potvrde. */
enum class RevisionPreviewState {
    /** Otvoren i još važi: sme se potvrditi. */
    OPEN,

    /** Osnova se promenila (ili je predlog zastareo): "Stanje se promenilo", engine računa ponovo. */
    STALE,

    CONFIRMED,
    REJECTED,
}

/** Sve što ekran "Potvrdi promenu" prikazuje; razlog se pretvara u srpski tekst u `:app` (`ReasonText`). */
data class RevisionPreview(
    val planVersionId: Long,
    /** `plan_version.version`: ulazi u ključ potvrde (`confirm:plan_version:{id}:v{version}`). */
    val version: Int,
    val state: RevisionPreviewState,
    val reason: ReasonCode,
    val source: ChangeSource,
    val explanation: String?,
    val effectiveFrom: LocalDate,
    /** `null` samo kad zapis nije čitljiv (stariji zapis); ekran tada ne prikazuje "pre → posle". */
    val diff: RevisionDiff?,
)
