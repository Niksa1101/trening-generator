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
    val cycleId: Long = 0,
) : AppRoute {
    constructor(date: LocalDate) : this(date.toString())

    /** Datum iz rute (ISO `YYYY-MM-DD`). */
    val localDate: LocalDate get() = LocalDate.parse(date)
}

/** Registruje pregled sačuvanog plana u tabu Plan. */
fun NavGraphBuilder.planDestinations(context: FeatureContext) {
    val dependencies = PlanDependencies(context.session)
    val onWeek: (Long, Int) -> Unit = { cycleId, index -> context.navigator.navigate(PlanWeek(cycleId, index)) }
    composable<Plan> {
        PlanCycleScreen(
            title = stringResource(R.string.plan_title),
            state = planContent("activePlan", source = { dependencies.repository.observeCycle() }),
            onWeek = onWeek,
            routeName = "Plan",
        )
    }
    composable<PlanCycle> { entry ->
        val route = entry.toRoute<PlanCycle>()
        PlanCycleScreen(
            title = stringResource(R.string.plan_cycle_title),
            state = planContent("planCycle:${route.id}", source = { dependencies.repository.observeCycle(route.id) }),
            onWeek = onWeek,
            onBack = { context.navigator.back() },
        )
    }
    composable<PlanWeek> { entry ->
        val route = entry.toRoute<PlanWeek>()
        PlanWeekScreen(
            state =
                planContent("planWeek:${route.cycleId}:${route.index}", source = {
                    dependencies.repository.observeWeek(route.cycleId, route.index)
                }),
            onDay = { context.navigator.navigate(it) },
            onBack = { context.navigator.back() },
        )
    }
    composable<PlanDay> { entry ->
        val route = entry.toRoute<PlanDay>()
        PlanDayScreen(
            state =
                planContent("planDay:${route.cycleId}:${route.date}", source = {
                    dependencies.repository.observeDay(route.localDate, route.cycleId.takeIf { it > 0 })
                }),
            onBack = { context.navigator.back() },
        )
    }
}
