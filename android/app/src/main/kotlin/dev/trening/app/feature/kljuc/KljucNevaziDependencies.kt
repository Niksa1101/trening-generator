package dev.trening.app.feature.kljuc

import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer

/**
 * Fabrika zavisnosti feature-a (D105): use case-ovi feature-a se prave ovde iz [session]
 * (baza, repozitorijumi) i [app] (sat, preferences), a ViewModel ih dobija kroz
 * `viewModel { ... }`. Pravi se jednom po otvorenoj sesiji (`kljucDestinations`).
 *
 * Vlasnik: T070. Primer: `val nesto by lazy { NestoUseCase(session.repo, app.clock) }`.
 */
class KljucNevaziDependencies(
    val app: AppContainer,
    val session: SessionContainer,
)
