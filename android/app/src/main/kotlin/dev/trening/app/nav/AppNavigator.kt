package dev.trening.app.nav

import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer

/**
 * Marker za type-safe rute (`@Serializable` objekti/klase u `feature/<x>/`). Svaka ruta ga
 * implementira, pa [AppNavigator.navigate] ne prima proizvoljan objekat.
 */
interface AppRoute

/** Navigacija koju feature-i koriste umesto direktnog `NavController`-a. */
class AppNavigator(
    private val navController: NavHostController,
) {
    fun navigate(route: AppRoute) {
        navController.navigate(route)
    }

    /**
     * Nazad; vraća `false` ako nema kuda (prvi ekran) i tada ništa ne menja. Prazan stek bi
     * ostavio crn ekran, pa se `popBackStack` zove samo kad postoji prethodni ekran.
     */
    fun back(): Boolean = navController.previousBackStackEntry != null && navController.popBackStack()

    /**
     * Prelaz na tab donje trake: čuva stanje taba koji se napušta i vraća stanje cilja,
     * bez gomilanja kopija na steku.
     */
    fun openTab(tab: TopLevelTab) {
        navController.navigate(tab.graph) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
}

/**
 * Sve što feature dobija pri registraciji svojih destinacija. Fabrika zavisnosti feature-a
 * (`<X>Dependencies`) se pravi iz [app] i [session]; ekran dobija samo nju i [navigator].
 */
class FeatureContext(
    val app: AppContainer,
    val session: SessionContainer,
    val navigator: AppNavigator,
)
