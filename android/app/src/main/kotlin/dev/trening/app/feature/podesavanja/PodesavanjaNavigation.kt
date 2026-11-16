package dev.trening.app.feature.podesavanja

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import dev.trening.app.R
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.FeatureContext
import kotlinx.serialization.Serializable

/** Ruta `Podesavanja` (TECH 5.5). */
@Serializable
data object Podesavanja : AppRoute

/** Ruta `Bezbednost` (TECH 5.5). */
@Serializable
data object Bezbednost : AppRoute

/** Ruta `ZvukIVibracija` (TECH 5.5). */
@Serializable
data object ZvukIVibracija : AppRoute

/** Ruta `Raspored` (TECH 5.5). */
@Serializable
data object Raspored : AppRoute

/** Ruta `Oprema` (TECH 5.5). */
@Serializable
data object Oprema : AppRoute

/** Ruta `Prioriteti` (TECH 5.5). */
@Serializable
data object Prioriteti : AppRoute

/** Ruta `MisicneGrupe` (TECH 5.5). */
@Serializable
data object MisicneGrupe : AppRoute

/** Ruta `Podsetnici` (TECH 5.5). */
@Serializable
data object Podsetnici : AppRoute

/** Ruta `Napredno` (TECH 5.5). */
@Serializable
data object Napredno : AppRoute

/** Ruta `Podaci` (TECH 5.5). */
@Serializable
data object Podaci : AppRoute

/** Ruta `OAplikaciji` (TECH 5.5). */
@Serializable
data object OAplikaciji : AppRoute

/**
 * Destinacije feature-a; registruje ih `buildAppGraph` (`nav/AppShell.kt`). Vlasnik (T056)
 * menja placeholder ekrane i ovu funkciju. Nova ruta feature-a se dodaje ovde (i jednom linijom u
 * `buildAppGraph` samo ako mora u drugi graf).
 */
fun NavGraphBuilder.podesavanjaDestinations(context: FeatureContext) {
    val dependencies = PodesavanjaDependencies(context.app, context.session)
    composable<Podesavanja> {
        PodesavanjaScreen(
            dependencies = dependencies,
            title = stringResource(R.string.podesavanja_title),
        )
    }
    composable<Bezbednost> {
        BezbednostScreen(
            dependencies = dependencies,
            title = stringResource(R.string.podesavanja_bezbednost_title),
            onBack = { context.navigator.back() },
        )
    }
    composable<ZvukIVibracija> {
        ZvukIVibracijaScreen(
            dependencies = dependencies,
            title = stringResource(R.string.podesavanja_zvuk_title),
            onBack = { context.navigator.back() },
        )
    }
    composable<Raspored> {
        RasporedScreen(
            dependencies = dependencies,
            title = stringResource(R.string.podesavanja_raspored_title),
            onBack = { context.navigator.back() },
        )
    }
    composable<Oprema> {
        OpremaScreen(
            dependencies = dependencies,
            title = stringResource(R.string.podesavanja_oprema_title),
            onBack = { context.navigator.back() },
        )
    }
    composable<Prioriteti> {
        PrioritetiScreen(
            dependencies = dependencies,
            title = stringResource(R.string.podesavanja_prioriteti_title),
            onBack = { context.navigator.back() },
        )
    }
    composable<MisicneGrupe> {
        MisicneGrupeScreen(
            dependencies = dependencies,
            title = stringResource(R.string.podesavanja_misicne_grupe_title),
            onBack = { context.navigator.back() },
        )
    }
    composable<Podsetnici> {
        PodsetniciScreen(
            dependencies = dependencies,
            title = stringResource(R.string.podesavanja_podsetnici_title),
            onBack = { context.navigator.back() },
        )
    }
    composable<Napredno> {
        NaprednoScreen(
            dependencies = dependencies,
            title = stringResource(R.string.podesavanja_napredno_title),
            onBack = { context.navigator.back() },
        )
    }
    composable<Podaci> {
        PodaciScreen(
            dependencies = dependencies,
            title = stringResource(R.string.podesavanja_podaci_title),
            onBack = { context.navigator.back() },
        )
    }
    composable<OAplikaciji> {
        OAplikacijiScreen(
            dependencies = dependencies,
            title = stringResource(R.string.podesavanja_o_aplikaciji_title),
            onBack = { context.navigator.back() },
        )
    }
}
