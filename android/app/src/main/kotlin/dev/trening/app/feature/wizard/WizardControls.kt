package dev.trening.app.feature.wizard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.theme.TgIcon
import dev.trening.designsystem.theme.TgIcons
import dev.trening.designsystem.theme.TgTheme

/** Test tagovi okvira wizarda. */
const val WIZARD_SCREEN_TAG = "wizard_screen"
const val WIZARD_NEXT_TAG = "wizard_next"
const val WIZARD_BACK_TAG = "wizard_back"
const val WIZARD_ELBOW_DISCLAIMER_TAG = "wizard_elbow_disclaimer"
const val WIZARD_PRIORITIES_SUMMARY_TAG = "wizard_priorities_summary"
const val WIZARD_SCHEDULE_PREVIEW_TAG = "wizard_schedule_preview"
const val WIZARD_SCHEDULE_PROBLEMS_TAG = "wizard_schedule_problems"
const val WIZARD_DUMBBELL_INPUT_TAG = "wizard_dumbbell_input"
const val WIZARD_DUMBBELL_ADD_TAG = "wizard_dumbbell_add"
const val WIZARD_BAND_INPUT_TAG = "wizard_band_input"
const val WIZARD_BAND_ADD_TAG = "wizard_band_add"
const val WIZARD_SUPPORT_ADD_TAG = "wizard_support_add"
const val WIZARD_START_DATE_TAG = "wizard_start_date"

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

/**
 * Izbor jedne opcije kao cipovi u redu koji se prelama (do 4 opcije). Izabrani cip ima kvacicu i tekst, ne samo
 * boju; svaki cip ima opis "[group]: [opcija]" za TalkBack; dodirna meta je >= 48dp.
 */
@Composable
internal fun <T> WizardChipChoice(
    options: List<T>,
    selected: T?,
    optionLabel: @Composable (T) -> String,
    groupLabel: String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs),
    ) {
        options.forEach { option ->
            val label = optionLabel(option)
            val isSelected = option == selected
            WizardChip(
                label = label,
                selected = isSelected,
                onClick = { onSelect(option) },
                description = "$groupLabel: $label",
            )
        }
    }
}

/** Red spiska sa tekstom i dugmetom "Ukloni" (tekst je uvek prisutan; opis dugmeta imenuje stavku). */
@Composable
internal fun WizardRemovableRow(
    text: String,
    removeDescription: String,
    removeLabel: String,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        TgButton(
            text = removeLabel,
            onClick = onRemove,
            variant = TgButtonVariant.Ghost,
            modifier = Modifier.semantics { contentDescription = removeDescription },
        )
    }
}

/** Jedan cip: najmanje 48dp visine, izabran ima kvačicu i obojenu pozadinu, a tekst je uvek prisutan. */
@Composable
private fun WizardChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    description: String,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    val container = if (selected) scheme.secondaryContainer else scheme.surface
    val content = if (selected) scheme.onSecondaryContainer else scheme.onSurface
    Row(
        modifier =
            Modifier
                .heightIn(min = TgTheme.spacing.touchTarget)
                .clip(shape)
                .background(container)
                .border(1.dp, if (selected) scheme.secondary else scheme.outline, shape)
                .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
                .semantics { contentDescription = description }
                .padding(horizontal = TgTheme.spacing.md, vertical = TgTheme.spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected) TgIcon(icon = TgIcons.check, contentDescription = null, tint = content, size = CHIP_ICON)
        Text(text = label, style = MaterialTheme.typography.bodyLarge, color = content)
    }
}

private val CHIP_ICON = 18.dp
