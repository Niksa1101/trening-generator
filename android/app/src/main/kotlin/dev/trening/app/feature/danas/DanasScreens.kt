package dev.trening.app.feature.danas

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.trening.app.ui.PlaceholderScreen

/** Placeholder za `Danas` (T016); T060 ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun DanasScreen(
    dependencies: DanasDependencies,
    title: String,
    modifier: Modifier = Modifier,
) {
    PlaceholderScreen(
        routeName = "Danas",
        title = title,
        modifier = modifier,
        details = null,
    )
}
