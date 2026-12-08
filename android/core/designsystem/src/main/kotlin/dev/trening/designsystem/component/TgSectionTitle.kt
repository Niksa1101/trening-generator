package dev.trening.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import dev.trening.designsystem.theme.TgTheme
import java.util.Locale

/**
 * Naslov sekcije: mala podebljana velika slova u sporednoj boji. Velika slova su samo izgled:
 * TalkBack i testovi dobijaju [text] kako je zadat, kao naslov (`heading`).
 */
@Composable
fun TgSectionTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    val original = AnnotatedString(text)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .clearAndSetSemantics {
                    this.text = original
                    heading()
                }.padding(start = TgTheme.spacing.xs, end = TgTheme.spacing.xs, top = TgTheme.spacing.sm),
    ) {
        Text(
            text = text.uppercase(Locale.ROOT),
            style =
                MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.06.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
