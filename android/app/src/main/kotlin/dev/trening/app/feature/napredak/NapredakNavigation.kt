package dev.trening.app.feature.napredak

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import dev.trening.app.R
import dev.trening.app.feature.istorija.Istorija
import dev.trening.app.feature.lakat.Lakat
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.FeatureContext
import kotlinx.serialization.Serializable

/** Ruta `Napredak` (TECH 5.5). */
@Serializable
data object Napredak : AppRoute

/**
 * Destinacije feature-a; registruje ih `buildAppGraph` (`nav/AppShell.kt`). Vlasnik (T066)
 * menja ekran i ovu funkciju. Nova ruta feature-a se dodaje ovde (i jednom linijom u
 * `buildAppGraph` samo ako mora u drugi graf).
 */
fun NavGraphBuilder.napredakDestinations(context: FeatureContext) {
    val dependencies = NapredakDependencies(context.app, context.session)
    composable<Napredak> {
        NapredakScreen(
            dependencies = dependencies,
            title = stringResource(R.string.napredak_title),
            onOpenHistory = { context.navigator.navigate(Istorija) },
            onOpenElbow = { context.navigator.navigate(Lakat) },
        )
    }
}
