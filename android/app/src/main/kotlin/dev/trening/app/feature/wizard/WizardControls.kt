package dev.trening.app.feature.wizard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.trening.designsystem.theme.TgTheme

/** Test tagovi okvira wizarda. */
const val WIZARD_SCREEN_TAG = "wizard_screen"
const val WIZARD_NEXT_TAG = "wizard_next"
const val WIZARD_BACK_TAG = "wizard_back"
const val WIZARD_ELBOW_DISCLAIMER_TAG = "wizard_elbow_disclaimer"
const val WIZARD_PRIORITIES_SUMMARY_TAG = "wizard_priorities_summary"

fun wizardStepTag(step: String): String = "wizard_step_$step"

/** Naslov odeljka unutar koraka (zvuci kao naslov za TalkBack). */
@Composable
internal fun WizardSectionTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.semantics { heading() },
    )
}

@Composable
internal fun WizardBodyText(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/** Grupa izbora gde je tacno jedan aktivan; svaki red je cela dodirna meta (>= 48dp) sa tekstom. */
@Composable
internal fun WizardChoiceGroup(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth().selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs),
    ) {
        content()
    }
}

@Composable
internal fun WizardChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = TgTheme.spacing.touchTarget)
                .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
                .padding(vertical = TgTheme.spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
    }
}
