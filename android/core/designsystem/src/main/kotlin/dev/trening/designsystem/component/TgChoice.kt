package dev.trening.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import dev.trening.designsystem.theme.TgTheme

/**
 * Odgovor kao dugme (jedan tap po izboru): izabrano je svetlo sa tamnim tekstom, ostala su na površini 3.
 * Zelena se ne koristi (rezervisana je za glavno dugme). Semantika je obično dugme od najmanje 48dp, uz `selected`.
 */
@Composable
fun TgChoiceButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = TgTheme.spacing
    val scheme = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        // Izbor se čita i kroz TalkBack ("izabrano"), ne samo po boji (D243).
        modifier =
            modifier
                .heightIn(min = spacing.touchTarget)
                .widthIn(min = spacing.touchTarget)
                .semantics { this.selected = selected },
        shape = MaterialTheme.shapes.medium,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = if (selected) scheme.onSurface else scheme.surfaceContainerHighest,
                contentColor = if (selected) scheme.background else scheme.onSurface,
            ),
        elevation = null,
        contentPadding = PaddingValues(horizontal = spacing.sm, vertical = spacing.sm),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Jedan izbor iz liste: ceo red je meta (najmanje 48dp, `Role.RadioButton`, `selected`), izbor se vidi po
 * krugu i podlozi, a tekst se prelama pri većem fontu. Red ide unutar roditelja sa `selectableGroup()`.
 */
@Composable
fun TgRadioRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    val spacing = TgTheme.spacing
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(if (selected) scheme.surfaceContainerHighest else Color.Transparent)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .heightIn(min = spacing.touchTarget)
                .padding(horizontal = spacing.sm, vertical = spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors =
                RadioButtonDefaults.colors(
                    selectedColor = scheme.onSurface,
                    unselectedColor = scheme.onSurfaceVariant,
                ),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}
