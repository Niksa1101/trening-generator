package dev.trening.app.feature.podesavanja

import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import dev.trening.app.R
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.FeatureContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

/** Ruta `StanjeIOgranicenja` (T081, PRD F11, F13.3). */
@Serializable
data object StanjeIOgranicenja : AppRoute

/** Ruta `TolerisanaDoza` (T081, PRD F7.4). */
@Serializable
data object TolerisanaDoza : AppRoute

/** Ruta `RehabPrehab` (T081, PRD F9). */
@Serializable
data object RehabPrehab : AppRoute

/** Ruta `Podaci` (TECH 5.5). */
@Serializable
data object Podaci : AppRoute

/** Ruta `OAplikaciji` (TECH 5.5). */
@Serializable
data object OAplikaciji : AppRoute

/**
 * Destinacije feature-a; registruje ih `buildAppGraph` (`nav/AppShell.kt`). Vlasnik (T056) je hub,
 * Bezbednost, Zvuk i vibracija, Podaci i O aplikaciji; ostali ekrani su placeholderi kasnijih tiketa.
 * Nova ruta feature-a se dodaje ovde (i jednom linijom u `buildAppGraph` samo ako mora u drugi graf).
 */
fun NavGraphBuilder.podesavanjaDestinations(context: FeatureContext) {
    val dependencies = PodesavanjaDependencies(context.app, context.session)
    composable<Podesavanja> {
        // Čita se pri svakom povratku na hub, pa se vidi i backup napravljen na ekranu "Backup".
        val backup by produceState<BackupHubStatus?>(null) {
            val snapshot = withContext(Dispatchers.IO) { context.app.backupStatus.read() }
            value = backupHubStatus(snapshot, context.app.clock.now(), context.app.clock.zone())
        }
        PodesavanjaHubScreen(
            title = stringResource(R.string.podesavanja_title),
            backup = backup,
            onOpen = { route -> context.navigator.navigate(route) },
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
            onOpen = { route -> context.navigator.navigate(route) },
        )
    }
    composable<Oprema> {
        OpremaScreen(
            dependencies = dependencies,
            title = stringResource(R.string.podesavanja_oprema_title),
            onBack = { context.navigator.back() },
            onOpen = { route -> context.navigator.navigate(route) },
        )
    }
    composable<Prioriteti> {
        PrioritetiScreen(
            dependencies = dependencies,
            title = stringResource(R.string.podesavanja_prioriteti_title),
            onBack = { context.navigator.back() },
            onOpen = { route -> context.navigator.navigate(route) },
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
    composable<StanjeIOgranicenja> {
        StanjeScreen(
            dependencies = dependencies,
            title = stringResource(R.string.trening_settings_stanje_title),
            onBack = { context.navigator.back() },
            onOpen = { route -> context.navigator.navigate(route) },
        )
    }
    composable<TolerisanaDoza> {
        TolerisanaDozaScreen(
            dependencies = dependencies,
            title = stringResource(R.string.trening_settings_tolerisano_title),
            onBack = { context.navigator.back() },
        )
    }
    composable<RehabPrehab> {
        RehabPrehabScreen(
            dependencies = dependencies,
            title = stringResource(R.string.trening_settings_rehab_title),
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
