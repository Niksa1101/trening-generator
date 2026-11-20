package dev.trening.app.feature.kljuc

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.trening.app.ui.PlaceholderScreen

/** Placeholder za `KljucNevazi` (T016); T070 ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun KljucNevaziScreen(
    dependencies: KljucNevaziDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "KljucNevazi",
        title = title,
        modifier = modifier,
        details = null,
        onBack = onBack,
    )
}
