package dev.trening.app.nav

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.navigation.FloatingWindow
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.createGraph
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.backup.backupDestinations
import dev.trening.app.feature.checkin.checkinDestinations
import dev.trening.app.feature.danas.Danas
import dev.trening.app.feature.danas.danasDestinations
import dev.trening.app.feature.evaluacija.evaluacijaDestinations
import dev.trening.app.feature.istorija.istorijaDestinations
import dev.trening.app.feature.kljuc.kljucDestinations
import dev.trening.app.feature.lakat.lakatDestinations
import dev.trening.app.feature.napredak.Napredak
import dev.trening.app.feature.napredak.napredakDestinations
import dev.trening.app.feature.plan.Plan
import dev.trening.app.feature.plan.planDestinations
import dev.trening.app.feature.podesavanja.Podesavanja
import dev.trening.app.feature.podesavanja.podesavanjaDestinations
import dev.trening.app.feature.retest.retestDestinations
import dev.trening.app.feature.test.testDestinations
import dev.trening.app.feature.trening.treningDestinations
import dev.trening.app.feature.wizard.Wizard
import dev.trening.app.feature.wizard.wizardDestinations

/** Prvi korak wizarda (D103, `wizard_step`); T057 ga može zameniti svojom konstantom. */
private const val WIZARD_FIRST_STEP = "goals"

/**
 * Okvir posle kapije (TECH 5.5): `Scaffold` sa donjom trakom (samo unutar grafova tabova) i
 * NavHost sa svim rutama. Sesija dolazi iz `LockGate`-a.
 */
@Composable
fun AppShell(
    app: AppContainer,
    session: SessionContainer,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    /** Ruta koja se otvara odmah posle prvog prikaza (npr. restore posle "Imam backup", T034). */
    startRoute: AppRoute? = null,
    onConsumeStartRoute: () -> Unit = {},
) {
    val navigator = remember(navController) { AppNavigator(navController) }
    val context = remember(app, session, navigator) { FeatureContext(app, session, navigator) }
    val graph = remember(navController, context) { buildAppGraph(navController, context) }
    val consumeStartRoute by rememberUpdatedState(onConsumeStartRoute)
    val remindersRequested by app.reminderCoordinator.openRequested.collectAsState()
    LaunchedEffect(startRoute) {
        if (startRoute != null) {
            navigator.navigate(startRoute)
            consumeStartRoute()
        }
    }
    LaunchedEffect(remindersRequested, startRoute) {
        if (remindersRequested && startRoute == null) {
            navigator.openTab(TopLevelTab.DANAS)
            app.reminderCoordinator.clearOpenRequest()
        }
    }

    // Dijalog/sheet (CheckIn, PostWorkout) ne skriva traku: gleda se poslednji ekran ispod njega.
    val visibleEntries by navController.visibleEntries.collectAsState()
    val screenDestination =
        visibleEntries.lastOrNull { it.destination !is FloatingWindow }?.destination
    val selectedTab = screenDestination?.let(::tabOf)

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (selectedTab != null) {
                AppBottomBar(selected = selectedTab, onSelect = navigator::openTab)
            }
        },
    ) { padding ->
        NavHost(navController = navController, graph = graph, modifier = Modifier.padding(padding))
    }
}

/** Tab čiji graf sadrži [destination], ili `null` (ekran bez donje trake). */
internal fun tabOf(destination: NavDestination): TopLevelTab? =
    TopLevelTab.entries.firstOrNull { tab -> destination.hierarchy.any { it.hasRoute(tab.graph::class) } }

/**
 * Ceo graf: grafovi tabova (sa donjom trakom), ugnežden wizard i ekrani preko celog prozora.
 * Feature-i registruju svoje destinacije kroz `<x>Destinations(context)`; ovde se menja samo
 * kad feature mora u drugi graf.
 */
internal fun buildAppGraph(
    navController: NavHostController,
    context: FeatureContext,
): NavGraph =
    navController.createGraph(startDestination = DanasGraph) {
        navigation<DanasGraph>(startDestination = Danas) { danasDestinations(context) }
        navigation<PlanGraph>(startDestination = Plan) {
            planDestinations(context)
            istorijaDestinations(context)
        }
        navigation<NapredakGraph>(startDestination = Napredak) { napredakDestinations(context) }
        navigation<PodesavanjaGraph>(startDestination = Podesavanja) {
            podesavanjaDestinations(context)
            backupDestinations(context)
        }
        navigation<WizardGraph>(startDestination = Wizard(step = WIZARD_FIRST_STEP)) { wizardDestinations(context) }
        checkinDestinations(context)
        treningDestinations(context)
        testDestinations(context)
        retestDestinations(context)
        lakatDestinations(context)
        evaluacijaDestinations(context)
        kljucDestinations(context)
    }
