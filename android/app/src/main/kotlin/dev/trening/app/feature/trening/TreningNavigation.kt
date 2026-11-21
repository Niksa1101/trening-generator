package dev.trening.app.feature.trening

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import dev.trening.app.R
import dev.trening.app.feature.checkin.PostWorkout
import dev.trening.app.feature.lakat.PrijaviProblem
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.FeatureContext
import kotlinx.serialization.Serializable
import java.time.LocalDate

/** Ruta `Trening` (TECH 5.5); datumi su ISO stringovi, id-jevi su Room `Long`. */
@Serializable
data class Trening(
    val dayDate: String,
) : AppRoute {
    constructor(dayDate: LocalDate) : this(dayDate.toString())

    /** Datum iz rute (ISO `YYYY-MM-DD`). */
    val localDate: LocalDate get() = LocalDate.parse(dayDate)
}

/**
 * Destinacije feature-a; registruje ih `buildAppGraph` (`nav/AppShell.kt`). Vlasnik (T054, T062)
 * menja ekrane i ovu funkciju. Bezbednosni stop i "Prijavi bol" vode na `PrijaviProblem` (placeholder do T079).
 * Nova ruta feature-a se dodaje ovde (i jednom linijom u `buildAppGraph` samo ako mora u drugi graf).
 */
fun NavGraphBuilder.treningDestinations(context: FeatureContext) {
    val dependencies = TreningDependencies(context.app, context.session)
    composable<Trening> { entry ->
        TreningScreen(
            route = entry.toRoute<Trening>(),
            dependencies = dependencies,
            title = stringResource(R.string.trening_title),
            onBack = { context.navigator.back() },
            onSafetyStop = { context.navigator.navigate(PrijaviProblem) },
            onPostWorkout = { context.navigator.navigate(PostWorkout(entry.toRoute<Trening>().localDate)) },
        )
    }
}
