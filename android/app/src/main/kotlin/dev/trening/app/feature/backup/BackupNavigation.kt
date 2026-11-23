package dev.trening.app.feature.backup

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import dev.trening.app.R
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.FeatureContext
import kotlinx.serialization.Serializable

/** Ruta `Backup` (TECH 5.5). */
@Serializable
data object Backup : AppRoute

/** Ruta `Restore` (TECH 5.5). */
@Serializable
data object Restore : AppRoute

/**
 * Destinacije feature-a; registruje ih `buildAppGraph` (`nav/AppShell.kt`). Vlasnik (T053, T061, T069)
 * menja placeholder ekrane i ovu funkciju. Nova ruta feature-a se dodaje ovde (i jednom linijom u
 * `buildAppGraph` samo ako mora u drugi graf).
 */
fun NavGraphBuilder.backupDestinations(context: FeatureContext) {
    val dependencies = BackupDependencies(context.app, context.session)
    composable<Backup> {
        BackupScreen(
            dependencies = dependencies,
            title = stringResource(R.string.backup_title),
            onBack = { context.navigator.back() },
            onOpenRestore = { context.navigator.navigate(Restore) },
        )
    }
    composable<Restore> {
        RestoreScreen(
            dependencies = dependencies,
            title = stringResource(R.string.backup_restore_title),
            onBack = { context.navigator.back() },
        )
    }
}
