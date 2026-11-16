package dev.trening.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.theme.TgTheme

/**
 * Segmentirani tabovi (shadcn Tabs): jedan red jednako širokih segmenata. Izabrani segment je
 * naglašen pozadinom, ivicom i debljim fontom (ne samo bojom) i izlaže `selected` TalkBack-u.
 * Svaki segment je visok najmanje 48dp i prelama tekst pri većem fontu.
 */
@Composable
fun TgTabs(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val outerShape = MaterialTheme.shapes.medium
    val innerShape = MaterialTheme.shapes.small
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(outerShape)
                .background(scheme.surfaceContainer)
                .border(BorderStroke(1.dp, scheme.outlineVariant), outerShape)
                .padding(TgTheme.spacing.xs)
                .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = TgTheme.spacing.touchTarget)
                        .clip(innerShape)
                        .then(
                            if (selected) {
                                Modifier
                                    .background(scheme.surfaceContainerHighest)
                                    .border(BorderStroke(1.dp, scheme.outline), innerShape)
                            } else {
                                Modifier
                            },
                        ).selectable(selected = selected, role = Role.Tab, onClick = { onSelect(index) })
                        .padding(horizontal = TgTheme.spacing.sm, vertical = TgTheme.spacing.sm),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
