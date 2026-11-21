package dev.trening.app.feature.podesavanja

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.trening.app.ui.PlaceholderScreen

/** Placeholder za `Raspored` (T016); njegov tiket ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun RasporedScreen(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "Raspored",
        title = title,
        modifier = modifier,
        details = null,
        onBack = onBack,
    )
}

/** Placeholder za `Oprema` (T016); njegov tiket ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun OpremaScreen(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "Oprema",
        title = title,
        modifier = modifier,
        details = null,
        onBack = onBack,
    )
}

/** Placeholder za `Prioriteti` (T016); njegov tiket ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun PrioritetiScreen(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "Prioriteti",
        title = title,
        modifier = modifier,
        details = null,
        onBack = onBack,
    )
}

/** Placeholder za `MisicneGrupe` (T016); njegov tiket ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun MisicneGrupeScreen(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "MisicneGrupe",
        title = title,
        modifier = modifier,
        details = null,
        onBack = onBack,
    )
}

/** Placeholder za `Podsetnici` (T016); njegov tiket ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun PodsetniciScreen(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "Podsetnici",
        title = title,
        modifier = modifier,
        details = null,
        onBack = onBack,
    )
}

/** Placeholder za `Napredno` (T016); njegov tiket ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun NaprednoScreen(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "Napredno",
        title = title,
        modifier = modifier,
        details = null,
        onBack = onBack,
    )
}
