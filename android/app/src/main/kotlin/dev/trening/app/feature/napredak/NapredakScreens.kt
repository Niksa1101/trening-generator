package dev.trening.app.feature.napredak

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.trening.app.ui.PlaceholderScreen

/** Placeholder za `Napredak` (T016); T066 ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun NapredakScreen(
    dependencies: NapredakDependencies,
    title: String,
    modifier: Modifier = Modifier,
) {
    PlaceholderScreen(
        routeName = "Napredak",
        title = title,
        modifier = modifier,
        details = null,
    )
}
