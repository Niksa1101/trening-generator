package dev.trening.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.trening.app.R
import dev.trening.designsystem.theme.TgTheme

/** Test tag placeholder ekrana rute [routeName] (ime klase rute, npr. `PlanDay`). */
fun placeholderTag(routeName: String): String = "placeholder:$routeName"

/**
 * Privremeni ekran rute dok je feature tiket ne zameni (T016). Prikazuje naslov, napomenu i
 * argumente rute (nikad zdravstvene podatke), a ekrani bez donje trake imaju dugme "Nazad".
 */
@Composable
fun PlaceholderScreen(
    routeName: String,
    title: String,
    modifier: Modifier = Modifier,
    details: String? = null,
    onBack: (() -> Unit)? = null,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(TgTheme.spacing.gutter)
                .testTag(placeholderTag(routeName)),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(R.string.common_placeholder_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (details != null) {
            Text(
                text = details,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onBack != null) {
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.heightIn(min = TgTheme.spacing.touchTarget),
            ) {
                Text(text = stringResource(R.string.common_back))
            }
        }
    }
}
