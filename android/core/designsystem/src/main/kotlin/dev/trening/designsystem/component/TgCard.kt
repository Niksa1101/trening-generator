package dev.trening.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.theme.TgRadius
import dev.trening.designsystem.theme.TgTheme

/**
 * Nivo kartice (D234): [Default] površina 1 (obična), [Elevated] površina 2 (istaknuta),
 * [Highlight] površina 2 sa tankim okvirom i više prostora gore (današnji dan, glavni sadržaj ekrana).
 */
enum class TgCardTone { Default, Elevated, Highlight }

/**
 * Kartica: ravna, bez senke; slojevi se razlikuju površinom ([tone]). [header], sadržaj i [footer]
 * se slažu jedan ispod drugog sa razmakom; [onClick] pravi celu karticu dodirljivom (min. 48dp).
 */
@Composable
fun TgCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    header: (@Composable ColumnScope.() -> Unit)? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    tone: TgCardTone = TgCardTone.Default,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val container = if (tone == TgCardTone.Default) scheme.surfaceContainerLow else scheme.surfaceContainerHigh
    val border = if (tone == TgCardTone.Highlight) BorderStroke(1.dp, scheme.outlineVariant) else null
    val shape = RoundedCornerShape(TgRadius.card)
    val top = if (tone == TgCardTone.Highlight) TgTheme.spacing.lg else TgTheme.spacing.md
    val body: @Composable () -> Unit = {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TgTheme.spacing.md)
                    .padding(top = top, bottom = TgTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
        ) {
            header?.invoke(this)
            content()
            footer?.invoke(this)
        }
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.semantics { role = Role.Button },
            shape = shape,
            color = container,
            contentColor = scheme.onSurface,
            border = border,
            content = body,
        )
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = container,
            contentColor = scheme.onSurface,
            border = border,
            content = body,
        )
    }
}

/** Naslov kartice sa opisom i opcionim desnim elementom (npr. [TgBadge]). */
@Composable
fun TgCardHeader(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        trailing?.invoke()
    }
}
