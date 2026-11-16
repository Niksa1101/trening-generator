package dev.trening.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.R
import dev.trening.designsystem.theme.TgIcon
import dev.trening.designsystem.theme.TgIcons
import dev.trening.designsystem.theme.TgTheme

/** [Default] je informacija/predlog/izmena dana, [Warning] oprez, [Destructive] greška ili stop. */
enum class TgAlertVariant { Default, Warning, Destructive }

private const val ALERT_BORDER_ALPHA = 0.4f

/**
 * Baner (shadcn Alert): izmena dana, predlog, upozorenje. [title] je obavezan tekst (boja i ikona
 * nikad nisu jedini nosilac značenja). [action] je opcioni slot za dugme; [onDismiss] prikazuje
 * dugme za zatvaranje (48dp, sa opisom za TalkBack).
 */
@Composable
fun TgAlert(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    variant: TgAlertVariant = TgAlertVariant.Default,
    action: (@Composable () -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val tg = TgTheme.colors
    val container: Color
    val content: Color
    val accent: Color
    val borderColor: Color

    @DrawableRes val icon: Int
    when (variant) {
        TgAlertVariant.Default -> {
            container = scheme.surfaceContainer
            content = scheme.onSurface
            accent = tg.primaryEmphasis
            borderColor = scheme.outlineVariant
            icon = TgIcons.info
        }
        TgAlertVariant.Warning -> {
            container = tg.warningContainer
            content = tg.onWarningContainer
            accent = tg.warning
            borderColor = tg.warning.copy(alpha = ALERT_BORDER_ALPHA)
            icon = TgIcons.warning
        }
        TgAlertVariant.Destructive -> {
            container = scheme.errorContainer
            content = scheme.onErrorContainer
            accent = scheme.error
            borderColor = scheme.error.copy(alpha = ALERT_BORDER_ALPHA)
            icon = TgIcons.warning
        }
    }
    Surface(
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        shape = MaterialTheme.shapes.medium,
        color = container,
        contentColor = content,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier =
                Modifier.padding(
                    start = TgTheme.spacing.lg,
                    top = TgTheme.spacing.md,
                    bottom = TgTheme.spacing.md,
                ),
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
        ) {
            TgIcon(
                icon = icon,
                contentDescription = null,
                tint = accent,
                size = 20.dp,
                modifier = Modifier.padding(top = 2.dp),
            )
            Column(
                modifier = Modifier.weight(1f).padding(end = if (onDismiss == null) TgTheme.spacing.lg else 0.dp),
                verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                if (description != null) {
                    Text(text = description, style = MaterialTheme.typography.bodyMedium)
                }
                if (action != null) {
                    Box(Modifier.padding(top = TgTheme.spacing.xs)) { action() }
                }
            }
            if (onDismiss != null) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(TgTheme.spacing.touchTarget)) {
                    TgIcon(
                        icon = TgIcons.close,
                        contentDescription = stringResource(R.string.tg_alert_dismiss),
                        size = 20.dp,
                    )
                }
            }
        }
    }
}
