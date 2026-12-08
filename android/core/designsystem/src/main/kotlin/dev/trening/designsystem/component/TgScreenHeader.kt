package dev.trening.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.R
import dev.trening.designsystem.theme.TgTheme

/** Od ovog `fontScale` naviše naslov ekrana sa "Nazad" prelazi u svoj red. */
private const val STACKED_FONT_SCALE = 1.3f

private const val DISABLED_ALPHA = 0.38f

/**
 * Zaglavlje ekrana: "Nazad" (kad ima [onBack]), naslov i akcije desno (npr. [TgOverflowMenu]).
 * Nema horizontalni padding: ekran ga daje kroz [modifier] ili roditelja (`TgTheme.spacing.gutter`).
 * [backModifier] služi za test tag postojećeg dugmeta "Nazad". Pri većem fontu naslov je ispod dugmadi.
 * [backLabel] menja tekst tog dugmeta (npr. "Zatvori"), a [backEnabled] ga gasi dok traje radnja.
 */
@Composable
fun TgScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    backModifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    backLabel: String? = null,
    backEnabled: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val stacked = onBack != null && LocalDensity.current.fontScale > STACKED_FONT_SCALE
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = TgTheme.spacing.primaryAction),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs),
        ) {
            if (onBack != null) {
                BackButton(onBack, backLabel ?: stringResource(R.string.tg_header_back), backEnabled, backModifier)
            }
            if (stacked) {
                Spacer(Modifier.weight(1f))
            } else {
                HeaderTitle(title, Modifier.weight(1f))
            }
            actions()
        }
        if (stacked) HeaderTitle(title, Modifier.fillMaxWidth().padding(bottom = TgTheme.spacing.xs))
    }
}

@Composable
private fun HeaderTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.headlineSmall,
        modifier = modifier.semantics { heading() },
    )
}

@Composable
private fun BackButton(
    onBack: () -> Unit,
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val color = MaterialTheme.colorScheme.onSurface
    TgControlSurface(
        onClick = onBack,
        enabled = enabled,
        modifier = modifier.widthIn(min = 64.dp).heightIn(min = TgTheme.spacing.touchTarget),
    ) {
        Text(
            text = label,
            color = if (enabled) color else color.copy(alpha = DISABLED_ALPHA),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.padding(horizontal = TgTheme.spacing.sm, vertical = TgTheme.spacing.xs),
        )
    }
}
