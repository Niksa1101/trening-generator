package dev.trening.app.feature.plan

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import dev.trening.app.R
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.FeatureContext
import kotlinx.serialization.Serializable
import java.time.LocalDate

/** Ruta `Plan` (TECH 5.5). */
@Serializable
data object Plan : AppRoute

/** Ruta `PlanCycle` (TECH 5.5); datumi su ISO stringovi, id-jevi su Room `Long`. */
@Serializable
data class PlanCycle(
    val id: Long,
) : AppRoute

/** Ruta `PlanWeek` (TECH 5.5); datumi su ISO stringovi, id-jevi su Room `Long`. */
@Serializable
data class PlanWeek(
    val cycleId: Long,
    val index: Int,
) : AppRoute

/** Ruta `PlanDay` (TECH 5.5); datumi su ISO stringovi, id-jevi su Room `Long`. */
@Serializable
data class PlanDay(
    val date: String,
) : AppRoute {
    constructor(date: LocalDate) : this(date.toString())

    /** Datum iz rute (ISO `YYYY-MM-DD`). */
    val localDate: LocalDate get() = LocalDate.parse(date)
}

/**
 * Destinacije feature-a; registruje ih `buildAppGraph` (`nav/AppShell.kt`). Vlasnik (T052, T067)
 * menja placeholder ekrane i ovu funkciju. Nova ruta feature-a se dodaje ovde (i jednom linijom u
 * `buildAppGraph` samo ako mora u drugi graf).
 */
fun NavGraphBuilder.planDestinations(context: FeatureContext) {
    val dependencies = PlanDependencies(context.app, context.session)
    composable<Plan> {
        PlanScreen(
            dependencies = dependencies,
            title = stringResource(R.string.plan_title),
        )
    }
    composable<PlanCycle> { entry ->
        PlanCycleScreen(
            route = entry.toRoute<PlanCycle>(),
            dependencies = dependencies,
            title = stringResource(R.string.plan_cycle_title),
            onBack = { context.navigator.back() },
        )
    }
    composable<PlanWeek> { entry ->
        PlanWeekScreen(
            route = entry.toRoute<PlanWeek>(),
            dependencies = dependencies,
            title = stringResource(R.string.plan_week_title),
            onBack = { context.navigator.back() },
        )
    }
    composable<PlanDay> { entry ->
        PlanDayScreen(
            route = entry.toRoute<PlanDay>(),
            dependencies = dependencies,
            title = stringResource(R.string.plan_day_title),
            onBack = { context.navigator.back() },
        )
    }
}
