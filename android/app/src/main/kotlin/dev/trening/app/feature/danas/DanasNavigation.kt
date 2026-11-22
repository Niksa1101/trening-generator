package dev.trening.app.feature.danas

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import dev.trening.app.R
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.FeatureContext
import kotlinx.serialization.Serializable

/** Ruta `Danas` (TECH 5.5). */
@Serializable
data object Danas : AppRoute

/**
 * Destinacije feature-a; registruje ih `buildAppGraph` (`nav/AppShell.kt`). Vlasnik (T060)
 * menja ekran i ovu funkciju. Nova ruta feature-a se dodaje ovde (i jednom linijom u
 * `buildAppGraph` samo ako mora u drugi graf).
 */
fun NavGraphBuilder.danasDestinations(context: FeatureContext) {
    val dependencies = DanasDependencies(context.app, context.session)
    composable<Danas> {
        DanasScreen(
            dependencies = dependencies,
            title = stringResource(R.string.danas_title),
            onOpen = { destination ->
                when (destination) {
                    is DanasDestination.Route -> context.navigator.navigate(destination.route)
                    is DanasDestination.Tab -> context.navigator.openTab(destination.tab)
                    is DanasDestination.Revision -> Unit // list otvara sam ekran (DanasScreen)
                }
            },
        )
    }
}
