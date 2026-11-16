package dev.trening.app.feature.wizard

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import dev.trening.app.R
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.FeatureContext
import kotlinx.serialization.Serializable

/** Ruta `Wizard` (TECH 5.5); datumi su ISO stringovi, id-jevi su Room `Long`. */
@Serializable
data class Wizard(
    val step: String,
) : AppRoute

/**
 * Destinacije feature-a; registruje ih `buildAppGraph` (`nav/AppShell.kt`). Vlasnik (T057, T064, T075)
 * menja placeholder ekrane i ovu funkciju. Nova ruta feature-a se dodaje ovde (i jednom linijom u
 * `buildAppGraph` samo ako mora u drugi graf).
 */
fun NavGraphBuilder.wizardDestinations(context: FeatureContext) {
    val dependencies = WizardDependencies(context.app, context.session)
    composable<Wizard> { entry ->
        WizardScreen(
            route = entry.toRoute<Wizard>(),
            dependencies = dependencies,
            title = stringResource(R.string.wizard_title),
            onBack = { context.navigator.back() },
        )
    }
}
