package dev.trening.app.feature.wizard

import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer

/**
 * Fabrika zavisnosti feature-a (D105): use case-ovi feature-a se prave ovde iz [session]
 * (baza, repozitorijumi) i [app] (sat, preferences), a ViewModel ih dobija kroz
 * `viewModel { ... }`. Pravi se jednom po otvorenoj sesiji (`wizardDestinations`).
 *
 * Vlasnik: T057, T064, T075. Primer: `val nesto by lazy { NestoUseCase(session.repo, app.clock) }`.
 */
class WizardDependencies(
    val app: AppContainer,
    val session: SessionContainer,
) {
    /** Autosave wizarda (T057); T075 dodaje završetak u istoj fabrici. */
    val draftRepository by lazy { session.wizardDraftRepository(app.clock::now) }
}
