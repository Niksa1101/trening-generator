package dev.trening.app.feature.napredak

import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import java.time.LocalDate

/**
 * Fabrika zavisnosti feature-a (D105): use case-ovi feature-a se prave ovde iz [session]
 * (baza, repozitorijumi) i [app] (sat, preferences), a ViewModel ih dobija kroz
 * `viewModel { ... }`. Pravi se jednom po otvorenoj sesiji (`napredakDestinations`).
 *
 * Vlasnik: T066. Napredak samo čita sačuvane zapise (`ProgressReader`) i nikad ne zove engine pipeline.
 */
class NapredakDependencies internal constructor(
    val app: AppContainer,
    val session: SessionContainer,
    private val todayOverride: (() -> LocalDate)?,
) {
    constructor(app: AppContainer, session: SessionContainer) : this(app, session, null)

    val reader by lazy { session.progressReader }

    /** Danas po satu aplikacije: nedelje koje još nisu počele se ne prikazuju. */
    fun today(): LocalDate = todayOverride?.invoke() ?: app.clock.today()
}
