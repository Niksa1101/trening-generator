package dev.trening.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.trening.designsystem.theme.TgIcon
import dev.trening.designsystem.theme.TgTheme

/** Varijante dugmeta kao u shadcn-u (TECH 9.4). */
enum class TgButtonVariant { Default, Secondary, Outline, Ghost, Destructive }

/** [Default] je 48dp, [Large] 56dp za glavnu akciju (npr. "Počni trening", TECH 9.5). */
enum class TgButtonSize { Default, Large }

private const val DISABLED_CONTAINER_ALPHA = 0.12f
private const val DISABLED_CONTENT_ALPHA = 0.38f

/**
 * Dugme sa tekstom (tekst je uvek prisutan; [leadingIcon] je samo dekoracija). Visina je najmanje 48dp
 * ([TgButtonSize.Default]) odnosno 56dp ([TgButtonSize.Large]) i raste sa veličinom fonta.
 */
@Composable
fun TgButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: TgButtonVariant = TgButtonVariant.Default,
    size: TgButtonSize = TgButtonSize.Default,
    enabled: Boolean = true,
    @DrawableRes leadingIcon: Int? = null,
) {
    val spacing = TgTheme.spacing
    val minHeight = if (size == TgButtonSize.Large) spacing.primaryAction else spacing.touchTarget
    val scheme = MaterialTheme.colorScheme
    val border =
        if (variant == TgButtonVariant.Outline) {
            BorderStroke(1.dp, if (enabled) scheme.outline else scheme.outlineVariant)
        } else {
            null
        }
    val textStyle =
        if (size == TgButtonSize.Large) {
            MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        } else {
            MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
        }
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = minHeight).widthIn(min = spacing.touchTarget),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        colors = tgButtonColors(variant),
        border = border,
        elevation = null,
        contentPadding =
            PaddingValues(
                horizontal = if (size == TgButtonSize.Large) spacing.xl else spacing.lg,
                vertical = spacing.sm,
            ),
    ) {
        if (leadingIcon != null) {
            TgIcon(icon = leadingIcon, contentDescription = null, size = 20.dp)
            Spacer(Modifier.width(spacing.sm))
        }
        Text(text = text, style = textStyle, textAlign = TextAlign.Center)
    }
}

@Composable
private fun tgButtonColors(variant: TgButtonVariant): ButtonColors {
    val scheme = MaterialTheme.colorScheme
    val disabledContainer =
        if (variant == TgButtonVariant.Ghost || variant == TgButtonVariant.Outline) {
            Color.Transparent
        } else {
            scheme.onSurface.copy(alpha = DISABLED_CONTAINER_ALPHA)
        }
    val disabledContent = scheme.onSurface.copy(alpha = DISABLED_CONTENT_ALPHA)
    val (container, content) =
        when (variant) {
            TgButtonVariant.Default -> scheme.primary to scheme.onPrimary
            TgButtonVariant.Secondary -> scheme.secondaryContainer to scheme.onSecondaryContainer
            TgButtonVariant.Outline, TgButtonVariant.Ghost -> Color.Transparent to scheme.onSurface
            TgButtonVariant.Destructive -> scheme.error to scheme.onError
        }
    return ButtonDefaults.buttonColors(
        containerColor = container,
        contentColor = content,
        disabledContainerColor = disabledContainer,
        disabledContentColor = disabledContent,
    )
}
