package dev.trening.app.feature.test

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import dev.trening.app.R
import dev.trening.app.feature.checkin.CheckIn
import dev.trening.app.feature.lakat.PrijaviProblem
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.FeatureContext
import kotlinx.serialization.Serializable
import java.time.LocalDate

/** Ruta `TestDan` (TECH 5.5); datumi su ISO stringovi, id-jevi su Room `Long`. */
@Serializable
data class TestDan(
    val date: String,
    val review: Boolean = false,
) : AppRoute {
    constructor(date: LocalDate) : this(date.toString())

    /** Datum iz rute (ISO `YYYY-MM-DD`). */
    val localDate: LocalDate get() = LocalDate.parse(date)
}

/**
 * Destinacije feature-a; registruje ih `buildAppGraph` (`nav/AppShell.kt`). Vlasnik (T063, T082)
 * menja ekrane i ovu funkciju. "Prijavi bol" vodi na `PrijaviProblem` (placeholder do T079).
 * Nova ruta feature-a se dodaje ovde (i jednom linijom u `buildAppGraph` samo ako mora u drugi graf).
 */
fun NavGraphBuilder.testDestinations(context: FeatureContext) {
    val dependencies = TestDanDependencies(context.app, context.session)
    composable<TestDan> { entry ->
        val route = entry.toRoute<TestDan>()
        TestDanScreen(
            route = route,
            dependencies = dependencies,
            title = stringResource(R.string.test_dan_title),
            onBack = { context.navigator.back() },
            onSafetyStop = { context.navigator.navigate(PrijaviProblem) },
            onPlanReady = { context.navigator.back() },
            onCheckIn = { context.navigator.navigate(CheckIn) },
            onReview = { context.navigator.navigate(route.copy(review = true)) },
        )
    }
}
