package dev.trening.app.feature.test

import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.trening.TreningTimers

/**
 * Fabrika zavisnosti feature-a (D105): use case-ovi feature-a se prave ovde iz [session]
 * (baza, repozitorijumi) i [app] (sat, preferences), a ViewModel ih dobija kroz
 * `viewModel { ... }`. Pravi se jednom po otvorenoj sesiji (`testDestinations`).
 *
 * Vlasnik: T063, T082. [timers] je isti procesni tajmer kao na ekranu Trening (beep test, T062).
 */
class TestDanDependencies(
    val app: AppContainer,
    val session: SessionContainer,
) {
    internal val repository by lazy { TestDayRepository(session, app.clock) }

    internal val timers by lazy { TreningTimers(app.timerController) }
}
