package dev.trening.app.feature.podesavanja

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.trening.app.R
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.theme.TgTheme

/** Test tag ekrana Podešavanja; [route] je ime rute (`Podesavanja`, `Bezbednost`…). */
internal fun podesavanjaScreenTag(route: String): String = "podesavanja_screen_$route"

/**
 * Okvir ekrana Podešavanja: dugme "Nazad" (osim na hubu, koji je koren taba), naslov i sadržaj u koloni
 * koja se skroluje. Nema horizontalnog skrolovanja; tekst se prelama pri većem fontu.
 */
@Composable
internal fun PodesavanjaPage(
    title: String,
    routeName: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .testTag(podesavanjaScreenTag(routeName))
                .verticalScroll(rememberScrollState())
                .padding(TgTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        if (onBack != null) {
            TgButton(
                text = stringResource(R.string.common_back),
                variant = TgButtonVariant.Ghost,
                onClick = onBack,
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
        content()
    }
}

/** Podnaslov sekcije unutar ekrana. */
@Composable
internal fun PodesavanjaSectionHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.fillMaxWidth().semantics { heading() },
    )
}

/** Pomoćni tekst ispod naslova sekcije. */
@Composable
internal fun PodesavanjaBody(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
