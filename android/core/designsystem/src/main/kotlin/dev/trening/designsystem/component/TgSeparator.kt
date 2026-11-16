package dev.trening.designsystem.component

import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Razdvajač 1dp u boji `outlineVariant` (shadcn Separator). Dekorativan, bez semantike. */
@Composable
fun TgSeparator(
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
) {
    val color = MaterialTheme.colorScheme.outlineVariant
    if (vertical) {
        VerticalDivider(modifier = modifier, thickness = 1.dp, color = color)
    } else {
        HorizontalDivider(modifier = modifier, thickness = 1.dp, color = color)
    }
}
