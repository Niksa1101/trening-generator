package dev.trening.app.feature.kljuc

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import dev.trening.app.R
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.FeatureContext
import kotlinx.serialization.Serializable

/** Ruta `KljucNevazi` (TECH 5.5). */
@Serializable
data object KljucNevazi : AppRoute

/**
 * Destinacije feature-a; registruje ih `buildAppGraph` (`nav/AppShell.kt`). Vlasnik (T070)
 * menja placeholder ekrane i ovu funkciju. Nova ruta feature-a se dodaje ovde (i jednom linijom u
 * `buildAppGraph` samo ako mora u drugi graf).
 */
fun NavGraphBuilder.kljucDestinations(context: FeatureContext) {
    val dependencies = KljucNevaziDependencies(context.app, context.session)
    composable<KljucNevazi> {
        KljucNevaziScreen(
            dependencies = dependencies,
            title = stringResource(R.string.kljuc_nevazi_title),
            onBack = { context.navigator.back() },
        )
    }
}
