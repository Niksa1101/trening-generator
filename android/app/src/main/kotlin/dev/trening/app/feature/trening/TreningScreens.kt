package dev.trening.app.feature.trening

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.trening.app.ui.PlaceholderScreen

/** Placeholder za `Trening` (T016); T054, T062 ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun TreningScreen(
    route: Trening,
    dependencies: TreningDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "Trening",
        title = title,
        modifier = modifier,
        details = "dayDate: ${route.dayDate}",
        onBack = onBack,
    )
}
