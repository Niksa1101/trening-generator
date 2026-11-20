package dev.trening.app.feature.lakat

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.trening.app.ui.PlaceholderScreen

/** Placeholder za `Lakat` (T016); T079, T080 ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun LakatScreen(
    dependencies: LakatDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "Lakat",
        title = title,
        modifier = modifier,
        details = null,
        onBack = onBack,
    )
}

/** Placeholder za `PrijaviProblem` (T016); T079, T080 ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun PrijaviProblemScreen(
    dependencies: LakatDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "PrijaviProblem",
        title = title,
        modifier = modifier,
        details = null,
        onBack = onBack,
    )
}
