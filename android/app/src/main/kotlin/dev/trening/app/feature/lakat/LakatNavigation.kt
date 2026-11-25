package dev.trening.app.feature.lakat

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import dev.trening.app.R
import dev.trening.app.feature.problem.ProblemDependencies
import dev.trening.app.feature.problem.ReportProblemScreen
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.FeatureContext
import kotlinx.serialization.Serializable

/** Ruta `Lakat` (TECH 5.5). */
@Serializable
data object Lakat : AppRoute

/** Ruta `PrijaviProblem` (TECH 5.5). */
@Serializable
data object PrijaviProblem : AppRoute

/**
 * Destinacije feature-a; registruje ih `buildAppGraph` (`nav/AppShell.kt`). Vlasnik (T079, T080)
 * menja placeholder ekrane i ovu funkciju. Nova ruta feature-a se dodaje ovde (i jednom linijom u
 * `buildAppGraph` samo ako mora u drugi graf).
 */
fun NavGraphBuilder.lakatDestinations(context: FeatureContext) {
    val dependencies = LakatDependencies(context.app, context.session)
    composable<Lakat> {
        LakatScreen(
            dependencies = dependencies,
            title = stringResource(R.string.lakat_title),
            onBack = { context.navigator.back() },
            onPain = { date, moment -> context.navigator.navigate(LakatBol(date, moment)) },
            onReport = { context.navigator.navigate(PrijaviProblem) },
        )
    }
    // Ekran i logika su u `feature/problem` (T079); ovde ostaje samo ruta.
    val problem = ProblemDependencies(context.app, context.session)
    composable<PrijaviProblem> {
        ReportProblemScreen(
            dependencies = problem,
            title = stringResource(R.string.lakat_prijavi_problem_title),
            onBack = { context.navigator.back() },
        )
    }
    lakatPainDestination(context, dependencies)
}
