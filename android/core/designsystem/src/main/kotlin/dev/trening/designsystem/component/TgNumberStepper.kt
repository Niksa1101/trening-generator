package dev.trening.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.R
import dev.trening.designsystem.theme.TgIcon
import dev.trening.designsystem.theme.TgIcons
import dev.trening.designsystem.theme.TgTheme

/** Test tagovi [TgNumberStepper]. */
const val TG_STEPPER_MINUS_TAG = "tg_stepper_minus"
const val TG_STEPPER_PLUS_TAG = "tg_stepper_plus"
const val TG_STEPPER_VALUE_TAG = "tg_stepper_value"

/**
 * Brojač − / + (stvarni broj ponavljanja, kaznene serije). Dugmad su 56dp (trening kontrola) i
 * isključuju se na granici [range]; [onValueChange] nikad ne dobija vrednost van opsega.
 * [label] opisuje šta se broji ("Ponavljanja") i koristi ga TalkBack; promena vrednosti se
 * izgovara jer je to odgovor na dodir korisnika, ne događaj koji teče sam.
 */
@Composable
fun TgNumberStepper(
    value: Int,
    onValueChange: (Int) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    range: IntRange = 0..MAX_DEFAULT,
    step: Int = 1,
    enabled: Boolean = true,
) {
    require(!range.isEmpty() && step > 0) { "Prazan opseg ili korak <= 0" }
    val current = value.coerceIn(range)
    val size = TgTheme.spacing.primaryAction
    val outline = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
    ) {
        StepperButton(
            icon = TgIcons.minus,
            description = stringResource(R.string.tg_stepper_decrease, label),
            enabled = enabled && current > range.first,
            border = outline,
            onClick = { onValueChange((current - step).coerceAtLeast(range.first)) },
            modifier = Modifier.semantics { testTag = TG_STEPPER_MINUS_TAG },
        )
        val valueDescription = stringResource(R.string.tg_stepper_value, label, current)
        Box(
            modifier =
                Modifier
                    .defaultMinSize(minWidth = size, minHeight = size)
                    .clearAndSetSemantics {
                        contentDescription = valueDescription
                        liveRegion = LiveRegionMode.Polite
                        testTag = TG_STEPPER_VALUE_TAG
                    },
            contentAlignment = Alignment.Center,
        ) {
            Text(text = current.toString(), style = TgTheme.type.dose, textAlign = TextAlign.Center)
        }
        StepperButton(
            icon = TgIcons.plus,
            description = stringResource(R.string.tg_stepper_increase, label),
            enabled = enabled && current < range.last,
            border = outline,
            onClick = { onValueChange((current + step).coerceAtMost(range.last)) },
            modifier = Modifier.semantics { testTag = TG_STEPPER_PLUS_TAG },
        )
    }
}

@Composable
private fun StepperButton(
    icon: Int,
    description: String,
    enabled: Boolean,
    border: BorderStroke,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val content =
        if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    TgControlSurface(
        onClick = onClick,
        modifier = modifier.size(TgTheme.spacing.primaryAction),
        enabled = enabled,
        contentColor = content,
        border = border,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        TgIcon(icon = icon, contentDescription = description, size = 28.dp)
    }
}

private const val MAX_DEFAULT = 99
