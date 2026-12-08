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

    /** Zamenjuje trenutni ekran (npr. susedni dan plana), da "Nazad" ne prolazi kroz sve pregledane. */
    fun replace(route: AppRoute) {
        navController.popBackStack()
        navController.navigate(route)
    }

    /**
     * Povratak na početni ekran (Danas). [openTab] to ne može kad je ekran otvoren pravo sa Danas pre prvog
     * prelaska na neki tab: tada bi `restoreState` odmah vratio upravo skinuti ekran.
     */
    fun openStart() {
        val start = navController.graph.findStartDestination().id
        if (!navController.popBackStack(start, inclusive = false)) openTab(TopLevelTab.DANAS)
    }

    /**
     * Prelaz na tab donje trake: čuva stanje taba koji se napušta i vraća stanje cilja,
     * bez gomilanja kopija na steku. Tab Danas nema svoje podekrane i ništa ne vraća (D236): inače bi
     * ekran otvoren pravo sa Danas ostao sačuvan kao stanje tog taba i odmah se vratio.
     */
    fun openTab(tab: TopLevelTab) {
        navController.navigate(tab.graph) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = tab != TopLevelTab.DANAS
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
