package dev.trening.app.feature.plan

import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import dev.trening.app.R
import dev.trening.app.feature.istorija.Istorija
import dev.trening.app.feature.lakat.PrijaviProblem
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.FeatureContext
import dev.trening.data.repo.PlanRepository
import dev.trening.data.repo.StoredPlanDay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.Serializable
import java.time.LocalDate

/** Ruta `Plan` (TECH 5.5): mesečni kalendar makrociklusa (D235-plan). */
@Serializable
data object Plan : AppRoute

/** Svi ciklusi: vremenska linija makrociklusa sa akcijama izmene (bivši koren taba Plan, D235-plan). */
@Serializable
data object PlanCiklusi : AppRoute

/** Ruta `PlanCycle` (TECH 5.5); datumi su ISO stringovi, id-jevi su Room `Long`. */
@Serializable
data class PlanCycle(
    val id: Long,
    /** Arhivski prikaz (Istorija, T065): bez akcija izmene. */
    val readOnly: Boolean = false,
) : AppRoute

/** Ruta `PlanWeek` (TECH 5.5); datumi su ISO stringovi, id-jevi su Room `Long`. */
@Serializable
data class PlanWeek(
    val cycleId: Long,
    val index: Int,
    val readOnly: Boolean = false,
) : AppRoute

/** Ruta `PlanDay` (TECH 5.5); datumi su ISO stringovi, id-jevi su Room `Long`. */
@Serializable
data class PlanDay(
    val date: String,
    val cycleId: Long = 0,
    val readOnly: Boolean = false,
    /** Ciklus se traži po datumu (strelice za susedne dane i ulazi koji ne znaju ciklus, D240-plan). */
    val resolveCycle: Boolean = false,
) : AppRoute {
    constructor(date: LocalDate) : this(date.toString())

    /** Datum iz rute (ISO `YYYY-MM-DD`). */
    val localDate: LocalDate get() = LocalDate.parse(date)
}

/** Registruje pregled sačuvanog plana u tabu Plan. */
fun NavGraphBuilder.planDestinations(context: FeatureContext) {
    val dependencies = PlanDependencies(context.app, context.session)

    fun onWeek(readOnly: Boolean): (Long, Int) -> Unit =
        { cycleId, index -> context.navigator.navigate(PlanWeek(cycleId, index, readOnly)) }
    composable<Plan> {
        PlanCalendarRoute(
            dependencies = dependencies,
            onDay = { context.navigator.navigate(it) },
            onCycles = { context.navigator.navigate(PlanCiklusi) },
            onHistory = { context.navigator.navigate(Istorija) },
        )
    }
    composable<PlanCiklusi> {
        PlanTimelineRoute(
            dependencies = dependencies,
            onOpenCycle = { context.navigator.navigate(PlanCycle(it)) },
            onHistory = { context.navigator.navigate(Istorija) },
            onBack = { context.navigator.back() },
        )
    }
    composable<PlanCycle> { entry ->
        val route = entry.toRoute<PlanCycle>()
        PlanCycleScreen(
            title = stringResource(R.string.plan_cycle_title),
            state = planContent("planCycle:${route.id}", source = { dependencies.repository.observeCycle(route.id) }),
            onWeek = onWeek(route.readOnly),
            onBack = { context.navigator.back() },
            readOnly = route.readOnly,
        )
    }
    composable<PlanWeek> { entry ->
        val route = entry.toRoute<PlanWeek>()
        PlanWeekScreen(
            state =
                planContent("planWeek:${route.cycleId}:${route.index}", source = {
                    dependencies.repository.observeWeek(route.cycleId, route.index)
                }),
            onDay = { context.navigator.navigate(it.copy(readOnly = route.readOnly)) },
            onBack = { context.navigator.back() },
            readOnly = route.readOnly,
        )
    }
    composable<PlanDay> { entry ->
        val route = entry.toRoute<PlanDay>()
        PlanDayScreen(
            date = route.localDate,
            today = dependencies.timeline.today(),
            state =
                planContent("planDay:${route.cycleId}:${route.date}:${route.resolveCycle}", source = {
                    dayContent(dependencies.repository, route)
                }),
            onBack = { context.navigator.back() },
            onStep = {
                context.navigator.replace(PlanDay(it.toString(), readOnly = route.readOnly, resolveCycle = true))
            },
            onReport = { context.navigator.navigate(PrijaviProblem) },
            onToday = { context.navigator.openStart() },
            readOnly = route.readOnly,
            showFormulas =
                context.app.preferences.showFormulas
                    .collectAsStateWithLifecycle(true)
                    .value,
        )
    }
}

/** Dan rute; uz `resolveCycle` prvo nalazi ciklus datuma, a bez njega važi aktivni ciklus kao i do sada. */
private fun dayContent(
    repository: PlanRepository,
    route: PlanDay,
): Flow<StoredPlanDay?> {
    val date = route.localDate
    if (!route.resolveCycle) return repository.observeDay(date, route.cycleId.takeIf { it > 0 })
    return flow { emitAll(repository.observeDay(date, repository.cycleIdOn(date))) }
}
