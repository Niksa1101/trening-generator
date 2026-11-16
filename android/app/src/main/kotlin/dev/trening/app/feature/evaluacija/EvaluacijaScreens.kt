package dev.trening.app.feature.evaluacija

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.trening.app.ui.PlaceholderScreen

/** Placeholder za `Evaluacija` (T016); T087 ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun EvaluacijaScreen(
    route: Evaluacija,
    dependencies: EvaluacijaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "Evaluacija",
        title = title,
        modifier = modifier,
        details = "cycleId: ${route.cycleId}",
        onBack = onBack,
    )
}
