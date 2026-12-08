package dev.trening.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.theme.TgIcon
import dev.trening.designsystem.theme.TgIcons
import dev.trening.designsystem.theme.TgTheme

private const val DISABLED_ALPHA = 0.38f

/**
 * Prekidač sa tekstom: ceo red je jedna meta (min. 48dp, Role.Switch), pa se uključuje dodirom na
 * naslov. Stanje se vidi i bez boje (ikona kvačice u palcu), a TalkBack ga čita iz semantike.
 */
@Composable
fun TgSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val contentColor = if (enabled) scheme.onSurface else scheme.onSurface.copy(alpha = DISABLED_ALPHA)
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Row(
            modifier =
                modifier
                    .fillMaxWidth()
                    .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
                    .heightIn(min = TgTheme.spacing.touchTarget)
                    .padding(vertical = TgTheme.spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = label, style = MaterialTheme.typography.bodyLarge)
                if (description != null) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                thumbContent =
                    if (checked) {
                        { TgIcon(icon = TgIcons.check, contentDescription = null, size = 16.dp) }
                    } else {
                        null
                    },
                colors =
                    SwitchDefaults.colors(
                        // Uključeno je svetlo, ne zeleno (zelena = glavno dugme i "urađeno").
                        checkedThumbColor = scheme.background,
                        checkedTrackColor = scheme.onSurface,
                        checkedBorderColor = scheme.onSurface,
                        checkedIconColor = scheme.onSurface,
                        uncheckedThumbColor = scheme.onSurfaceVariant,
                        uncheckedTrackColor = scheme.surfaceVariant,
                        uncheckedBorderColor = scheme.outline,
                    ),
            )
        }
    }
}
