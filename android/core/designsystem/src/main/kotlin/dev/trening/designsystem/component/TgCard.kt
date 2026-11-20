package dev.trening.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import dev.trening.designsystem.theme.TgTheme

/**
 * Kartica (shadcn Card): ravna, sa ivicom `outlineVariant` (bez senke). [header], sadržaj i [footer]
 * se slažu jedan ispod drugog sa razmakom; [onClick] pravi celu karticu dodirljivom (min. 48dp).
 */
@Composable
fun TgCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    header: (@Composable ColumnScope.() -> Unit)? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val border = BorderStroke(1.dp, scheme.outlineVariant)
    val body: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth().padding(TgTheme.spacing.lg),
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
            shape = MaterialTheme.shapes.medium,
            color = scheme.surfaceContainer,
            contentColor = scheme.onSurface,
            border = border,
            content = body,
        )
    } else {
        Surface(
            modifier = modifier,
            shape = MaterialTheme.shapes.medium,
            color = scheme.surfaceContainer,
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
