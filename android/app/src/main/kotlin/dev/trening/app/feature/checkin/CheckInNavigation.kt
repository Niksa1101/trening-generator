package dev.trening.app.feature.checkin

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.dialog
import androidx.navigation.toRoute
import dev.trening.app.R
import dev.trening.app.feature.lakat.LakatBol
import dev.trening.app.feature.lakat.PrijaviProblem
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.FeatureContext
import dev.trening.engine.model.PainMoment
import kotlinx.serialization.Serializable
import java.time.LocalDate

/** Ruta `CheckIn` (TECH 5.5). */
@Serializable
data object CheckIn : AppRoute

/** Ruta `PostWorkout` (TECH 5.5); datumi su ISO stringovi, id-jevi su Room `Long`. */
@Serializable
data class PostWorkout(
    val dayDate: String,
) : AppRoute {
    constructor(dayDate: LocalDate) : this(dayDate.toString())

    /** Datum iz rute (ISO `YYYY-MM-DD`). */
    val localDate: LocalDate get() = LocalDate.parse(dayDate)
}

/**
 * Destinacije feature-a; registruje ih `buildAppGraph` (`nav/AppShell.kt`). Vlasnik (T071, T076)
 * menja placeholder ekrane i ovu funkciju. Nova ruta feature-a se dodaje ovde (i jednom linijom u
 * `buildAppGraph` samo ako mora u drugi graf).
 */
fun NavGraphBuilder.checkinDestinations(context: FeatureContext) {
    val dependencies = CheckInDependencies(context.app, context.session)
    dialog<CheckIn>(dialogProperties = DialogProperties(usePlatformDefaultWidth = false)) {
        CheckInScreen(
            dependencies = dependencies,
            title = stringResource(R.string.checkin_title),
            onBack = { context.navigator.back() },
            onReport = { context.navigator.navigate(PrijaviProblem) },
        )
    }
    dialog<PostWorkout> { entry ->
        val route = entry.toRoute<PostWorkout>()
        PostWorkoutScreen(
            route = route,
            dependencies = dependencies,
            title = stringResource(R.string.checkin_post_workout_title),
            onBack = { context.navigator.back() },
            onElbowPain = {
                context.navigator.back()
                context.navigator.navigate(LakatBol(route.localDate, PainMoment.TOKOM))
            },
        )
    }
}
