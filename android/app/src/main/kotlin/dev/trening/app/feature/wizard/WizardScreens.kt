package dev.trening.app.feature.wizard

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.trening.app.ui.PlaceholderScreen

/** Placeholder za `Wizard` (T016); T057, T064, T075 ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun WizardScreen(
    route: Wizard,
    dependencies: WizardDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "Wizard",
        title = title,
        modifier = modifier,
        details = "step: ${route.step}",
        onBack = onBack,
    )
}
