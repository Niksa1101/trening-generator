package dev.trening.app.feature.lakat

import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.dialog
import androidx.navigation.toRoute
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.FeatureContext
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.fromCode
import kotlinx.serialization.Serializable
import java.time.LocalDate

/** Ruta unosa bola lakta (T080): ISO datum treninga i `pain_moment` kod (`tokom` ili `sutradan`). */
@Serializable
data class LakatBol(
    val dayDate: String,
    val moment: String,
) : AppRoute {
    constructor(date: LocalDate, moment: PainMoment) : this(date.toString(), moment.code)

    val localDate: LocalDate get() = LocalDate.parse(dayDate)

    val painMoment: PainMoment get() = fromCode<PainMoment>(moment) ?: PainMoment.SUTRADAN
}

/** Dijalog preko celog ekrana za unos bola; registruje ga `lakatDestinations`. */
internal fun NavGraphBuilder.lakatPainDestination(
    context: FeatureContext,
    dependencies: LakatDependencies,
) {
    dialog<LakatBol>(dialogProperties = DialogProperties(usePlatformDefaultWidth = false)) { entry ->
        PainEntryScreen(
            route = entry.toRoute<LakatBol>(),
            dependencies = dependencies,
            onBack = { context.navigator.back() },
            onReport = { context.navigator.navigate(PrijaviProblem) },
        )
    }
}
