package dev.trening.app.feature.wizard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import dev.trening.app.R
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgNumberStepper
import dev.trening.designsystem.component.TgSectionTitle
import dev.trening.designsystem.component.TgSeparator
import dev.trening.designsystem.component.TgSwitch
import dev.trening.designsystem.component.TgTextField
import dev.trening.designsystem.theme.TgTheme

/** Korak `equipment`: sipka, razboj, niska sipka, bucice sa tacnim tezinama, gume i visine oslonca (PRD F13.3). */
@Composable
internal fun EquipmentStep(
    payload: WizardPayload,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
    modifier: Modifier = Modifier,
) {
    val equipment = payload.equipment
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.lg)) {
        WizardBodyText(stringResource(R.string.wizard_equipment_intro))
        BarsSection(equipment, onUpdate)
        TgSeparator()
        DumbbellSection(equipment, onUpdate)
        TgSeparator()
        BandSection(equipment, onUpdate)
        TgSeparator()
        SupportSection(equipment, onUpdate)
    }
}

@Composable
private fun BarsSection(
    equipment: EquipmentAnswers,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        TgSwitch(
            checked = equipment.pullupBar,
            onCheckedChange = { on -> onUpdate { it.withEquipment { copy(pullupBar = on) } } },
            label = stringResource(R.string.wizard_equipment_pullup),
        )
        TgSwitch(
            checked = equipment.dipBars,
            onCheckedChange = { on -> onUpdate { it.withEquipment { copy(dipBars = on) } } },
            label = stringResource(R.string.wizard_equipment_dips),
        )
        TgSwitch(
            checked = equipment.lowBarHeightCm != null,
            onCheckedChange = { on ->
                onUpdate { payload ->
                    payload.withEquipment {
                        copy(
                            lowBarHeightCm = if (on) EquipmentLimits.LOW_BAR_DEFAULT_CM else null,
                        )
                    }
                }
            },
            label = stringResource(R.string.wizard_equipment_lowbar),
            description = stringResource(R.string.wizard_equipment_lowbar_desc),
        )
        equipment.lowBarHeightCm?.let { height ->
            WizardBodyText(stringResource(R.string.wizard_equipment_lowbar_height))
            TgNumberStepper(
                value = height,
                onValueChange = { value -> onUpdate { it.withEquipment { copy(lowBarHeightCm = value) } } },
                label = stringResource(R.string.wizard_equipment_lowbar_height_desc),
                range = EquipmentLimits.HEIGHT_MIN_CM..EquipmentLimits.HEIGHT_MAX_CM,
                step = EquipmentLimits.HEIGHT_STEP_CM,
            )
        }
    }
}

@Composable
private fun DumbbellSection(
    equipment: EquipmentAnswers,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    val grams = DumbbellWeight.parseGrams(text)
    val error =
        when {
            text.isBlank() -> null
            grams == null -> stringResource(R.string.wizard_dumbbell_malformed)
            !DumbbellWeight.inRange(grams) -> stringResource(R.string.wizard_dumbbell_range)
            equipment.dumbbells.any { it.loadGrams == grams } -> stringResource(R.string.wizard_dumbbell_duplicate)
            equipment.dumbbells.size >= EquipmentLimits.MAX_DUMBBELLS -> stringResource(R.string.wizard_dumbbell_full)
            else -> null
        }
    val canAdd = grams != null && error == null && text.isNotBlank()
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        TgSectionTitle(stringResource(R.string.wizard_dumbbell_title))
        WizardBodyText(stringResource(R.string.wizard_dumbbell_intro))
        equipment.dumbbells.forEach { entry ->
            DumbbellCard(entry, onUpdate)
        }
        TgTextField(
            value = text,
            onValueChange = { text = it.take(DUMBBELL_TEXT_MAX) },
            label = stringResource(R.string.wizard_dumbbell_input_label),
            placeholder = stringResource(R.string.wizard_dumbbell_input_hint),
            errorText = error,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.testTag(WIZARD_DUMBBELL_INPUT_TAG),
        )
        TgButton(
            text = stringResource(R.string.wizard_dumbbell_add),
            onClick = {
                if (grams != null) {
                    onUpdate { it.withEquipment { withDumbbell(grams) } }
                    text = ""
                }
            },
            enabled = canAdd,
            variant = TgButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth().testTag(WIZARD_DUMBBELL_ADD_TAG),
        )
    }
}

@Composable
private fun DumbbellCard(
    entry: DumbbellEntry,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
) {
    val kg = DumbbellWeight.formatKg(entry.loadGrams)
    TgCard {
        WizardRemovableRow(
            text = stringResource(R.string.wizard_dumbbell_item, kg),
            removeDescription = stringResource(R.string.wizard_dumbbell_remove_desc, kg),
            removeLabel = stringResource(R.string.wizard_remove),
            onRemove = { onUpdate { it.withEquipment { withoutDumbbell(entry.loadGrams) } } },
        )
        WizardBodyText(stringResource(R.string.wizard_dumbbell_quantity))
        TgNumberStepper(
            value = entry.quantity,
            onValueChange = { value -> onUpdate { it.withEquipment { withQuantity(entry.loadGrams, value) } } },
            label = stringResource(R.string.wizard_dumbbell_quantity_desc, kg),
            range = EquipmentLimits.QUANTITY_MIN..EquipmentLimits.QUANTITY_MAX,
        )
    }
}

@Composable
private fun BandSection(
    equipment: EquipmentAnswers,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    val clean = text.trim()
    val error =
        when {
            clean.isEmpty() -> null
            equipment.bands.any {
                it.equals(
                    clean,
                    ignoreCase = true,
                )
            } -> stringResource(R.string.wizard_band_duplicate)
            equipment.bands.size >= EquipmentLimits.MAX_BANDS -> stringResource(R.string.wizard_band_full)
            else -> null
        }
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        TgSectionTitle(stringResource(R.string.wizard_band_title))
        WizardBodyText(stringResource(R.string.wizard_band_intro))
        equipment.bands.forEachIndexed { index, label ->
            WizardRemovableRow(
                text = stringResource(R.string.wizard_band_item, index + 1, label),
                removeDescription = stringResource(R.string.wizard_band_remove_desc, label),
                removeLabel = stringResource(R.string.wizard_remove),
                onRemove = { onUpdate { it.withEquipment { withoutBand(index) } } },
            )
        }
        TgTextField(
            value = text,
            onValueChange = { text = it.take(EquipmentLimits.BAND_LABEL_MAX) },
            label = stringResource(R.string.wizard_band_input_label),
            placeholder = stringResource(R.string.wizard_band_input_hint),
            errorText = error,
            modifier = Modifier.testTag(WIZARD_BAND_INPUT_TAG),
        )
        TgButton(
            text = stringResource(R.string.wizard_band_add),
            onClick = {
                onUpdate { it.withEquipment { withBand(clean) } }
                text = ""
            },
            enabled = clean.isNotEmpty() && error == null,
            variant = TgButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth().testTag(WIZARD_BAND_ADD_TAG),
        )
    }
}

@Composable
private fun SupportSection(
    equipment: EquipmentAnswers,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
) {
    var height by rememberSaveable { mutableIntStateOf(EquipmentLimits.SUPPORT_DEFAULT_CM) }
    val exists = height in equipment.supportHeightsCm
    val full = equipment.supportHeightsCm.size >= EquipmentLimits.MAX_SUPPORTS
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        TgSectionTitle(stringResource(R.string.wizard_support_title))
        WizardBodyText(stringResource(R.string.wizard_support_intro))
        equipment.supportHeightsCm.forEach { value ->
            WizardRemovableRow(
                text = stringResource(R.string.wizard_support_item, value),
                removeDescription = stringResource(R.string.wizard_support_remove_desc, value),
                removeLabel = stringResource(R.string.wizard_remove),
                onRemove = { onUpdate { it.withEquipment { withoutSupport(value) } } },
            )
        }
        TgNumberStepper(
            value = height,
            onValueChange = { height = it },
            label = stringResource(R.string.wizard_support_stepper_desc),
            range = EquipmentLimits.HEIGHT_MIN_CM..EquipmentLimits.HEIGHT_MAX_CM,
            step = EquipmentLimits.HEIGHT_STEP_CM,
        )
        if (exists) WizardBodyText(stringResource(R.string.wizard_support_duplicate))
        if (full) WizardBodyText(stringResource(R.string.wizard_support_full))
        TgButton(
            text = stringResource(R.string.wizard_support_add, height),
            onClick = { onUpdate { it.withEquipment { withSupport(height) } } },
            enabled = !exists && !full,
            variant = TgButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth().testTag(WIZARD_SUPPORT_ADD_TAG),
        )
    }
}

private const val DUMBBELL_TEXT_MAX = 7
