package dev.trening.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.theme.TgIcon
import dev.trening.designsystem.theme.TgTheme

/** Varijante značke (TECH 9.4). [Warning] je za lakat/oprez oznake i oznaku "Izmenjeno" (D234). */
enum class TgBadgeVariant { Default, Secondary, Outline, Warning, Destructive }

private const val BADGE_BORDER_ALPHA = 0.4f

/**
 * Značka sa tekstom (shadcn Badge). Značenje uvek nosi [text]; [leadingIcon] je samo dekoracija.
 * Nije interaktivna, pa nema minimalnu metu od 48dp.
 */
@Composable
fun TgBadge(
    text: String,
    modifier: Modifier = Modifier,
    variant: TgBadgeVariant = TgBadgeVariant.Default,
    @DrawableRes leadingIcon: Int? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val tg = TgTheme.colors
    val container: Color
    val content: Color
    val border: BorderStroke?
    when (variant) {
        TgBadgeVariant.Default -> {
            container = scheme.surfaceContainerHighest
            content = scheme.onSurface
            border = BorderStroke(1.dp, scheme.outline)
        }
        TgBadgeVariant.Secondary -> {
            container = scheme.secondaryContainer
            content = scheme.onSecondaryContainer
            border = null
        }
        TgBadgeVariant.Outline -> {
            container = Color.Transparent
            content = scheme.onSurface
            border = BorderStroke(1.dp, scheme.outline)
        }
        TgBadgeVariant.Warning -> {
            container = tg.warningContainer
            content = tg.onWarningContainer
            border = BorderStroke(1.dp, tg.warning.copy(alpha = BADGE_BORDER_ALPHA))
        }
        TgBadgeVariant.Destructive -> {
            container = scheme.errorContainer
            content = scheme.onErrorContainer
            border = BorderStroke(1.dp, scheme.error.copy(alpha = BADGE_BORDER_ALPHA))
        }
    }
    Surface(
        modifier = modifier.semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(percent = 50),
        color = container,
        contentColor = content,
        border = border,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = TgTheme.spacing.md - 2.dp, vertical = TgTheme.spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                TgIcon(icon = leadingIcon, contentDescription = null, size = 14.dp)
            }
            Text(text = text, style = MaterialTheme.typography.labelMedium)
        }
    }
}
