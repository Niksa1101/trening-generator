package dev.trening.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.theme.TgTheme

/**
 * Zakačena zona za glavnu akciju na dnu ekrana (van skrola): puna širina, boja pozadine, gutter.
 * Sadržaj se slaže jedan ispod drugog (glavno dugme `TgButtonSize.Large` sa `fillMaxWidth()`).
 * Sistemske uvlake ne dodaje; to radi koren ekrana ili donja traka.
 */
@Composable
fun TgBottomAction(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = TgTheme.spacing.gutter)
                .padding(top = TgTheme.spacing.sm, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        content = content,
    )
}
