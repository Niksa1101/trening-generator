package dev.trening.app.feature.istorija

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import dev.trening.app.feature.plan.PlanCycle
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.FeatureContext
import kotlinx.serialization.Serializable

/**
 * Ruta `Istorija` (T065, F10). Registrovana je u grafu taba Plan, a dugme "Istorija ciklusa" je na vrhu Plana;
 * isti ekran se otvara iz Napredaka ovom rutom.
 */
@Serializable
data object Istorija : AppRoute

/** Registruje listu završenih ciklusa. Stari ciklus se otvara kroz ekrane Plana sa `readOnly = true`. */
fun NavGraphBuilder.istorijaDestinations(context: FeatureContext) {
    val dependencies = IstorijaDependencies(context.session)
    composable<Istorija> {
        val model =
            viewModel<IstorijaViewModel>(key = "istorija") {
                IstorijaViewModel(dependencies.repository.observeOverview())
            }
        val state by model.content.collectAsStateWithLifecycle()
        IstorijaScreen(
            state = state,
            onCycle = { context.navigator.navigate(PlanCycle(it, readOnly = true)) },
            onBack = { context.navigator.back() },
        )
    }
}
