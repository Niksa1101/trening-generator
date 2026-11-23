package dev.trening.app.feature.wizard

import dev.trening.engine.model.WizardStep
import dev.trening.engine.model.fromCode
import java.time.LocalDate

/**
 * Redosled i pravila koraka wizarda (D103). Brojanje ("Korak N od M") uvek racuna sve korake koji vaze za
 * trenutne odgovore, ukljucujuci one koje dodaju T064 i T075, pa se brojevi kasnije ne menjaju.
 */
object WizardFlow {
    /** Koraci koje ovaj ekran vec crta; ostali prikazuju napomenu (T064, T075). */
    private val drawn: Set<WizardStep> =
        setOf(
            WizardStep.GOALS,
            WizardStep.PRIORITIES,
            WizardStep.STATE,
            WizardStep.TOLERATED,
            WizardStep.EQUIPMENT,
            WizardStep.MUSCLES,
            WizardStep.SCHEDULE,
            WizardStep.HORIZON,
            WizardStep.PROPOSAL,
            WizardStep.BACKUP,
        )

    val first: WizardStep = WizardStep.GOALS

    /** Korak iz koda rute; nepoznat kod je prvi korak. */
    fun parse(code: String?): WizardStep = code?.let { fromCode<WizardStep>(it) } ?: first

    /** Koraci koji vaze za [payload]: `tolerated` samo uz lakat rezim (D103). */
    fun steps(payload: WizardPayload): List<WizardStep> =
        WizardStep.entries.filter { it != WizardStep.TOLERATED || payload.state.elbowInjury }

    /** Redni broj (od 1) koraka [step]; korak koji ne vazi (npr. `tolerated` bez lakta) se broji kao sledeci koji vazi. */
    fun position(
        step: WizardStep,
        payload: WizardPayload,
    ): Int =
        WizardStep.entries
            .filter { it.ordinal <= step.ordinal }
            .count { it in steps(payload) }
            .coerceAtLeast(1)

    fun total(payload: WizardPayload): Int = steps(payload).size

    fun next(
        step: WizardStep,
        payload: WizardPayload,
    ): WizardStep? = steps(payload).firstOrNull { it.ordinal > step.ordinal }

    fun previous(
        step: WizardStep,
        payload: WizardPayload,
    ): WizardStep? = steps(payload).lastOrNull { it.ordinal < step.ordinal }

    fun isDrawn(step: WizardStep): Boolean = step in drawn

    /** "Dalje" je dostupno samo kad su odgovori koraka ispravni; neispravni se vide kao tekst greske na ekranu. */
    fun canProceed(
        step: WizardStep,
        payload: WizardPayload,
        today: LocalDate,
    ): Boolean =
        when (step) {
            WizardStep.GOALS ->
                payload.goals.allAnswered &&
                    TargetDate.parse(payload.goals.targetDateText, today).let {
                        it is TargetDate.None ||
                            it is TargetDate.Valid
                    }
            WizardStep.PRIORITIES, WizardStep.STATE, WizardStep.TOLERATED -> true
            // Oprema i misicne grupe su opcioni; raspored i datum moraju biti ispravni (PRD F3.4, F13.3).
            WizardStep.EQUIPMENT, WizardStep.MUSCLES -> true
            WizardStep.SCHEDULE -> ScheduleCheck.problems(payload.schedule, payload.state.elbowInjury).isEmpty()
            WizardStep.HORIZON -> payload.horizon.isValid(today)
            else -> false
        }
}
