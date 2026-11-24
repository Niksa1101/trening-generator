package dev.trening.app.format

import dev.trening.data.repo.ReactiveExplainer
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.recovery.ReactiveRecoveryPlan

/**
 * Objašnjenje uz predlog reaktivnog rasterećenja (T076, PRD F16.3, F18.1): upisuje se u `plan_version.explanation`
 * i prikazuje na listu "Potvrdi promenu" ispod razloga. Bez zdravstvenih vrednosti, samo šta se menja i zašto.
 */
object ReactiveDeloadText : ReactiveExplainer {
    override fun explain(plan: ReactiveRecoveryPlan): String =
        when {
            plan.type == RecoveryPhaseType.PAUSE ->
                "Dva od tri poslednja treninga su ti teško pala, a nema nedelje koju si dobro podneo da posluži " +
                    "kao oslonac. Sledeća nedelja je pauza. Posle nje nastavljaš plan tamo gde si stao: ništa se " +
                    "ne preskače i ne nadoknađuje, a ciklus je duži za nedelju dana."
            plan.repeatsToleratedWeek ->
                "Dva od tri poslednja treninga su ti teško pala. Sledeća nedelja je lakša: oko pola dosadašnjeg " +
                    "volumena, bez rada do otkaza. Zatim ponavljaš nedelju koju si dobro podneo, pa nastavljaš plan. " +
                    "Veliki volumen se ne vraća odjednom, ništa se ne nadoknađuje, a ciklus je duži za dve nedelje."
            else ->
                "Dva od tri poslednja treninga su ti teško pala. Sledeća nedelja je lakša: oko pola dosadašnjeg " +
                    "volumena, bez rada do otkaza. Posle nje nastavljaš plan. Ništa se ne nadoknađuje, a ciklus " +
                    "je duži za nedelju dana."
        }
}
