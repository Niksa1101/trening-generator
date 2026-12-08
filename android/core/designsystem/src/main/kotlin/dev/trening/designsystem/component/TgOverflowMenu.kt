package dev.trening.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.R
import dev.trening.designsystem.theme.TgTheme

/** Test tag dugmeta ⋮ u [TgOverflowMenu]. */
const val TG_OVERFLOW_MENU_TAG = "tg_overflow_menu"

/** Stavka menija ⋮: uvek tekst; [destructive] boji tekst crveno (npr. "Prekini ciklus"). */
@Immutable
data class TgMenuItem(
    val label: String,
    val onClick: () -> Unit,
    val destructive: Boolean = false,
    val enabled: Boolean = true,
    val testTag: String? = null,
)

/**
 * Dugme ⋮ (48dp, "Još opcija") sa menijem tekstualnih stavki od najmanje 56dp. Dodir na stavku prvo
 * zatvara meni. Bez stavki se ne prikazuje.
 */
@Composable
fun TgOverflowMenu(
    items: List<TgMenuItem>,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    val description = stringResource(R.string.tg_menu_more)
    val scheme = MaterialTheme.colorScheme
    Box(modifier = modifier) {
        TgControlSurface(
            onClick = { expanded = true },
            modifier =
                Modifier
                    .size(TgTheme.spacing.touchTarget)
                    .semantics {
                        contentDescription = description
                        testTag = TG_OVERFLOW_MENU_TAG
                    },
        ) {
            val dots = scheme.onSurface
            // Tri tačke se crtaju: nema nove ikonice, a font ne mora da ima znak ⋮.
            Canvas(Modifier.size(24.dp)) {
                listOf(-1, 0, 1).forEach { i ->
                    drawCircle(dots, radius = 2.dp.toPx(), center = Offset(center.x, center.y + i * 6.dp.toPx()))
                }
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = scheme.surfaceContainerHighest,
            shape = MaterialTheme.shapes.medium,
        ) {
            items.forEach { item ->
                val tag = item.testTag
                DropdownMenuItem(
                    text = {
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = if (item.destructive) scheme.error else scheme.onSurface,
                        )
                    },
                    onClick = {
                        expanded = false
                        item.onClick()
                    },
                    enabled = item.enabled,
                    modifier =
                        Modifier
                            .heightIn(min = TgTheme.spacing.primaryAction)
                            .then(if (tag != null) Modifier.semantics { testTag = tag } else Modifier),
                )
            }
        }
    }
}
