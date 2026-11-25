package dev.trening.app.feature.podesavanja

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.trening.app.feature.podesavanja.trening.FormulaToggle
import dev.trening.app.feature.podesavanja.trening.TrainingSettingsKind
import dev.trening.app.feature.podesavanja.trening.TrainingSettingsScreen
import dev.trening.app.nav.AppRoute
import dev.trening.app.ui.PlaceholderScreen
import kotlinx.coroutines.launch

/** `Raspored` (T081): podešavanje treninga sa pregledom posledica. */
@Composable
fun RasporedScreen(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onOpen: (AppRoute) -> Unit = {},
) {
    TrainingSettingsScreen(
        kind = TrainingSettingsKind.RASPORED,
        title = title,
        routeName = "Raspored",
        actions = dependencies.trainingSettings,
        modifier = modifier,
        onBack = onBack,
        onOpen = onOpen,
    )
}

/** `Oprema` (T081): podešavanje treninga sa pregledom posledica. */
@Composable
fun OpremaScreen(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onOpen: (AppRoute) -> Unit = {},
) {
    TrainingSettingsScreen(
        kind = TrainingSettingsKind.OPREMA,
        title = title,
        routeName = "Oprema",
        actions = dependencies.trainingSettings,
        modifier = modifier,
        onBack = onBack,
        onOpen = onOpen,
    )
}

/** `Prioriteti` (T081): podešavanje treninga sa pregledom posledica. */
@Composable
fun PrioritetiScreen(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onOpen: (AppRoute) -> Unit = {},
) {
    TrainingSettingsScreen(
        kind = TrainingSettingsKind.PRIORITETI,
        title = title,
        routeName = "Prioriteti",
        actions = dependencies.trainingSettings,
        modifier = modifier,
        onBack = onBack,
        onOpen = onOpen,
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

/** `Napredno` (T081): pragovi heuristika (`RuleOverrides`) i prikaz formula. */
@Composable
fun NaprednoScreen(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    val showFormulas by dependencies.preferences.showFormulas.collectAsStateWithLifecycle(null)
    val scope = rememberCoroutineScope()
    TrainingSettingsScreen(
        kind = TrainingSettingsKind.NAPREDNO,
        title = title,
        routeName = "Napredno",
        actions = dependencies.trainingSettings,
        modifier = modifier,
        onBack = onBack,
        formulas =
            FormulaToggle(showFormulas) { value ->
                scope.launch { dependencies.preferences.setShowFormulas(value) }
            },
    )
}

/** `StanjeIOgranicenja` (T081): trenutno stanje i ograničenja, direktno bez ponavljanja wizarda (PRD F13.3). */
@Composable
fun StanjeScreen(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onOpen: (AppRoute) -> Unit = {},
) {
    TrainingSettingsScreen(
        kind = TrainingSettingsKind.STANJE,
        title = title,
        routeName = "StanjeIOgranicenja",
        actions = dependencies.trainingSettings,
        modifier = modifier,
        onBack = onBack,
        onOpen = onOpen,
    )
}

/** `TolerisanaDoza` (T081): tolerisana doza (PRD F7.4). */
@Composable
fun TolerisanaDozaScreen(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onOpen: (AppRoute) -> Unit = {},
) {
    TrainingSettingsScreen(
        kind = TrainingSettingsKind.TOLERISANO,
        title = title,
        routeName = "TolerisanaDoza",
        actions = dependencies.trainingSettings,
        modifier = modifier,
        onBack = onBack,
        onOpen = onOpen,
    )
}

/** `RehabPrehab` (T081): rehab i prehab (PRD F9). */
@Composable
fun RehabPrehabScreen(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onOpen: (AppRoute) -> Unit = {},
) {
    TrainingSettingsScreen(
        kind = TrainingSettingsKind.REHAB,
        title = title,
        routeName = "RehabPrehab",
        actions = dependencies.trainingSettings,
        modifier = modifier,
        onBack = onBack,
        onOpen = onOpen,
    )
}
