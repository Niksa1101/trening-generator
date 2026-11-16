package dev.trening.app.feature.test

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.trening.app.ui.PlaceholderScreen

/** Placeholder za `TestDan` (T016); T063, T082 ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun TestDanScreen(
    route: TestDan,
    dependencies: TestDanDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "TestDan",
        title = title,
        modifier = modifier,
        details = "date: ${route.date}",
        onBack = onBack,
    )
}
