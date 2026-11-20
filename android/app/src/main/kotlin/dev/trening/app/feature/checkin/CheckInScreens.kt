package dev.trening.app.feature.checkin

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.trening.app.ui.PlaceholderScreen

/** Placeholder za `CheckIn` (T016); T071, T076 ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun CheckInScreen(
    dependencies: CheckInDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "CheckIn",
        title = title,
        modifier = modifier,
        details = null,
        onBack = onBack,
    )
}

/** Placeholder za `PostWorkout` (T016); T071, T076 ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun PostWorkoutScreen(
    route: PostWorkout,
    dependencies: CheckInDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "PostWorkout",
        title = title,
        modifier = modifier,
        details = "dayDate: ${route.dayDate}",
        onBack = onBack,
    )
}
