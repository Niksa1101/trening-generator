package dev.trening.app.feature.trening

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.trening.app.R
import dev.trening.app.format.numLabel
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgListItem
import dev.trening.designsystem.component.TgNumberStepper
import dev.trening.designsystem.component.TgSheet
import dev.trening.designsystem.theme.TgTheme

internal data class TreningAccessory(
    val usesWeight: Boolean,
    val variantCode: String,
    val options: List<Int>,
    val parameter: Int?,
    val calibrating: Boolean,
)

internal data class AccessorySet(
    val reps: Int,
    val rir: Int?,
    val parameter: Int?,
    val techniqueOk: Boolean?,
)

@Composable
internal fun AccessorySetSheet(
    item: ItemModel,
    square: SquareModel,
    onSave: (AccessorySet) -> Unit,
    onDismiss: () -> Unit,
) {
    val accessory = requireNotNull(item.accessory)
    val recorded = square.accessorySet
    var reps by rememberSaveable { mutableIntStateOf(recorded?.reps ?: square.targetReps ?: 0) }
    var rir by rememberSaveable { mutableIntStateOf(recorded?.rir ?: item.targetRir ?: 3) }
    var size by rememberSaveable {
        mutableStateOf(
            (recorded?.parameter ?: accessory.parameter)?.takeIf { it in accessory.options }
                ?: accessory.options.firstOrNull(),
        )
    }
    var technique by rememberSaveable { mutableStateOf(recorded?.techniqueOk) }

    TgSheet(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.trening_edit_title, item.name, square.setNumber),
    ) {
        if (accessory.calibrating) {
            Text(stringResource(R.string.accessory_calibration_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.accessory_calibration_hint))
        }
        val variant =
            if (accessory.variantCode ==
                "std"
            ) {
                stringResource(R.string.accessory_variant_standard)
            } else {
                accessory.variantCode
            }
        Text(stringResource(R.string.accessory_variant, variant))

        val parameterTitle =
            if (accessory.usesWeight) R.string.accessory_weight_label else R.string.accessory_support_label
        Text(stringResource(parameterTitle), style = MaterialTheme.typography.titleMedium)
        if (accessory.options.isEmpty()) Text(stringResource(R.string.accessory_missing_equipment))
        Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs)) {
            accessory.options.forEach { option ->
                val label =
                    if (accessory.usesWeight) {
                        stringResource(R.string.accessory_kg, numLabel(option / GRAMS_PER_KG))
                    } else {
                        stringResource(R.string.accessory_cm, option)
                    }
                TgListItem(
                    headline = label,
                    supporting = if (size == option) stringResource(R.string.accessory_selected) else null,
                    onClick = { size = option },
                )
            }
        }
        TgNumberStepper(
            value = reps,
            onValueChange = { reps = it },
            label = stringResource(R.string.trening_edit_reps_label),
            range = 0..999,
        )
        TgNumberStepper(
            value = rir,
            onValueChange = { rir = it },
            label = stringResource(R.string.accessory_rir),
            range = 0..10,
        )
        Text(stringResource(R.string.accessory_technique), style = MaterialTheme.typography.titleMedium)
        TgListItem(
            headline = stringResource(R.string.accessory_technique_yes),
            supporting = if (technique == true) stringResource(R.string.accessory_selected) else null,
            onClick = { technique = true },
        )
        TgListItem(
            headline = stringResource(R.string.accessory_technique_no),
            supporting = if (technique == false) stringResource(R.string.accessory_selected) else null,
            onClick = { technique = false },
        )
        TgButton(
            text =
                stringResource(
                    if (square.status ==
                        SquareStatus.DONE
                    ) {
                        R.string.trening_edit_save
                    } else {
                        R.string.trening_edit_check
                    },
                ),
            onClick = { onSave(AccessorySet(reps, rir, size, technique)) },
            enabled = size in accessory.options && technique != null,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

internal const val GRAMS_PER_KG = 1000.0
