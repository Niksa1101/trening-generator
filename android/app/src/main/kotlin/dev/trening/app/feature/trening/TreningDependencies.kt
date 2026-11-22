package dev.trening.app.feature.trening

import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer

/**
 * Fabrika zavisnosti feature-a (D105): use case-ovi feature-a se prave ovde iz [session]
 * (baza, repozitorijumi) i [app] (sat, preferences), a ViewModel ih dobija kroz
 * `viewModel { ... }`. Pravi se jednom po otvorenoj sesiji (`treningDestinations`).
 *
 * Vlasnik: T054, T062. [setChecked] je kuka za tajmer pauze: T062 prosledjuje svoj [SetCheckedListener].
 */
class TreningDependencies(
    val app: AppContainer,
    val session: SessionContainer,
    val setChecked: SetCheckedListener = SetCheckedListener.None,
) {
    val recordSet get() = session.recordSet

    internal val repository by lazy { TreningRepository(session, app.clock) }

    /** Veza sa procesnim tajmerom i odlaganjem zakljucavanja (T062). */
    internal val timers by lazy { TreningTimers(app.timerController) }
}
