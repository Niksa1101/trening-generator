package dev.trening.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.R
import dev.trening.designsystem.theme.TgTheme

/** Iznad ovog fontScale krajevi skale stoje jedan ispod drugog, da se reč ne prelomi (D239). */
private const val STACKED_LABELS_FONT_SCALE = 1.3f

/** Uobičajene skale (check-in 0–4, ocene 1–5, bol i RPE 0–10). */
object TgScales {
    val ZeroToFour: IntRange = 0..4
    val OneToFive: IntRange = 1..5
    val ZeroToTen: IntRange = 0..10
}

/** Test tag dugmeta vrednosti [value] u [TgScaleSelector]. */
fun tgScaleTag(value: Int): String = "tg_scale_$value"

/**
 * Skala kao red dugmadi, jedan tap po vrednosti. Dugme je ≥ 48dp široko i 56dp visoko; kad se skala ne
 * stane u jedan red (0–10 na 360dp) lomi se u uravnotežene redove iste širine.
 * [valueLabels] su reči uz vrednosti ("Bez bola"), izgovara ih TalkBack, a izabrana se ispisuje ispod.
 * [lowLabel] i [highLabel] opisuju krajeve skale.
 */
@Composable
fun TgScaleSelector(
    range: IntRange,
    selected: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    valueLabels: Map<Int, String> = emptyMap(),
    lowLabel: String? = null,
    highLabel: String? = null,
    enabled: Boolean = true,
) {
    require(!range.isEmpty()) { "Prazna skala" }
    val values = range.toList()
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = TgTheme.spacing.sm
            val cell = TgTheme.spacing.touchTarget
            val columns = ((maxWidth + gap) / (cell + gap)).toInt().coerceIn(1, values.size)
            val rows = (values.size + columns - 1) / columns
            val perRow = (values.size + rows - 1) / rows
            Column(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                values.chunked(perRow).forEach { rowValues ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        rowValues.forEach { v ->
                            ScaleButton(
                                value = v,
                                label = valueLabels[v],
                                isSelected = v == selected,
                                enabled = enabled,
                                onClick = { onSelect(v) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(perRow - rowValues.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (lowLabel != null || highLabel != null) {
            EndLabels(lowLabel.orEmpty(), highLabel.orEmpty())
        }
        if (selected != null) {
            val chosenLabel = valueLabels[selected]
            Text(
                text =
                    if (chosenLabel != null) {
                        stringResource(R.string.tg_scale_selected_label, selected, chosenLabel)
                    } else {
                        stringResource(R.string.tg_scale_selected, selected)
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun ScaleButton(
    value: Int,
    label: String?,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = label?.let { stringResource(R.string.tg_scale_value_label, value, it) }
    val scheme = MaterialTheme.colorScheme
    TgControlSurface(
        onClick = onClick,
        selected = isSelected,
        role = Role.RadioButton,
        enabled = enabled,
        modifier =
            modifier
                .widthIn(min = TgTheme.spacing.touchTarget)
                .heightIn(min = TgTheme.spacing.primaryAction)
                .semantics {
                    testTag = tgScaleTag(value)
                    if (description != null) contentDescription = description
                },
        // Izabrano je obrnuto (svetlo polje, tamni broj); zelena ostaje za glavno dugme i "urađeno".
        containerColor = if (isSelected) scheme.onSurface else scheme.surfaceContainerHighest,
        contentColor = if (isSelected) scheme.background else scheme.onSurface,
        border = if (isSelected) BorderStroke(2.dp, scheme.onSurface) else null,
    ) {
        Text(text = value.toString(), style = TgTheme.type.number.copy(fontWeight = FontWeight.SemiBold))
    }
}

/** Opisi krajeva skale: levo i desno u jednom redu, a na velikom fontu jedan ispod drugog. */
@Composable
private fun EndLabels(
    low: String,
    high: String,
) {
    val style = MaterialTheme.typography.bodySmall
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    if (LocalDensity.current.fontScale > STACKED_LABELS_FONT_SCALE) {
        Column(Modifier.fillMaxWidth()) {
            Text(text = low, style = style, color = color, modifier = Modifier.fillMaxWidth())
            Text(
                text = high,
                style = style,
                color = color,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.End,
            )
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
            Text(text = low, style = style, color = color, modifier = Modifier.weight(1f))
            Text(text = high, style = style, color = color, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
        }
    }
}
