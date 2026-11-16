package dev.trening.app.feature.plan

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.trening.app.ui.PlaceholderScreen

/** Placeholder za `Plan` (T016); T052, T067 ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun PlanScreen(
    dependencies: PlanDependencies,
    title: String,
    modifier: Modifier = Modifier,
) {
    PlaceholderScreen(
        routeName = "Plan",
        title = title,
        modifier = modifier,
        details = null,
    )
}

/** Placeholder za `PlanCycle` (T016); T052, T067 ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun PlanCycleScreen(
    route: PlanCycle,
    dependencies: PlanDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "PlanCycle",
        title = title,
        modifier = modifier,
        details = "id: ${route.id}",
        onBack = onBack,
    )
}

/** Placeholder za `PlanWeek` (T016); T052, T067 ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun PlanWeekScreen(
    route: PlanWeek,
    dependencies: PlanDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "PlanWeek",
        title = title,
        modifier = modifier,
        details = "cycleId: ${route.cycleId}, index: ${route.index}",
        onBack = onBack,
    )
}

/** Placeholder za `PlanDay` (T016); T052, T067 ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun PlanDayScreen(
    route: PlanDay,
    dependencies: PlanDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "PlanDay",
        title = title,
        modifier = modifier,
        details = "date: ${route.date}",
        onBack = onBack,
    )
}
