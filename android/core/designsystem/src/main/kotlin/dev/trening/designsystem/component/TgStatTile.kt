package dev.trening.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import dev.trening.designsystem.theme.TgRadius
import dev.trening.designsystem.theme.TgTheme

/** Od ovog `fontScale` naviše oblik stanja ide iznad oznake, da se duga reč ne lomi. */
private const val STACKED_MARKER_FONT_SCALE = 1.3f

/**
 * Pločica statistike: krupan broj gore, oznaka ispod; [status] dodaje oblik pored oznake.
 * Popunjava zadatu širinu. Za dve kolone na `fontScale` > 1,3 preporučena je jedna kolona.
 */
@Composable
fun TgStatTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    status: TgStatus? = null,
) {
    Surface(
        modifier = modifier.semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(TgRadius.card),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(TgTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs),
        ) {
            Text(text = value, style = TgTheme.type.dose)
            val marker: @Composable () -> Unit = {
                if (status != null) TgStatusMarker(status, contentDescription = null)
            }
            val text: @Composable () -> Unit = {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (LocalDensity.current.fontScale > STACKED_MARKER_FONT_SCALE) {
                marker()
                text()
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
                ) {
                    marker()
                    text()
                }
            }
        }
    }
}
