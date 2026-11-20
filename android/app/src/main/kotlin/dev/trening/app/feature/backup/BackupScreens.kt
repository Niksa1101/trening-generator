package dev.trening.app.feature.backup

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.trening.app.ui.PlaceholderScreen

/** Placeholder za `Backup` (T016); T053, T061, T069 ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun BackupScreen(
    dependencies: BackupDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "Backup",
        title = title,
        modifier = modifier,
        details = null,
        onBack = onBack,
    )
}

/** Placeholder za `Restore` (T016); T053, T061, T069 ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun RestoreScreen(
    dependencies: BackupDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "Restore",
        title = title,
        modifier = modifier,
        details = null,
        onBack = onBack,
    )
}
