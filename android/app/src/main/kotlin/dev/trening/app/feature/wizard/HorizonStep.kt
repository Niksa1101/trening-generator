package dev.trening.app.feature.wizard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import dev.trening.app.R
import dev.trening.app.format.DateFormat
import dev.trening.app.format.DateStyle
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgRadioRow
import dev.trening.designsystem.component.TgSectionTitle
import dev.trening.designsystem.component.TgTextField
import dev.trening.designsystem.theme.TgTheme
import java.time.DayOfWeek
import java.time.LocalDate

private const val START_TEXT_MAX = 12

@Composable
private fun horizonLabel(weeks: Int): String =
    stringResource(
        when (weeks) {
            Horizon.OPTIONS[0] -> R.string.wizard_horizon_12
            Horizon.OPTIONS[1] -> R.string.wizard_horizon_26
            else -> R.string.wizard_horizon_52
        },
    )

/** Korak `horizon`: 12, 26 ili 52 nedelje (podrazumevano 26) i datum početka (podrazumevano sledeći ponedeljak). */
@Composable
internal fun HorizonStep(
    payload: WizardPayload,
    today: LocalDate,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
    modifier: Modifier = Modifier,
) {
    val horizon = payload.horizon
    val check = horizon.startCheck(today)
    val error =
        when (check) {
            StartDateCheck.Malformed -> stringResource(R.string.wizard_start_malformed)
            StartDateCheck.InPast -> stringResource(R.string.wizard_start_past)
            StartDateCheck.TooFar -> stringResource(R.string.wizard_start_far)
            is StartDateCheck.Valid -> null
        }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.lg)) {
        Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
            TgSectionTitle(stringResource(R.string.wizard_horizon_title))
            WizardBodyText(stringResource(R.string.wizard_horizon_intro))
            WizardChoiceGroup {
                Horizon.OPTIONS.forEach { weeks ->
                    TgRadioRow(
                        label = horizonLabel(weeks),
                        selected = horizon.weeks == weeks,
                        onClick = { onUpdate { it.copy(horizon = it.horizon.copy(weeks = weeks)) } },
                    )
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
            TgSectionTitle(stringResource(R.string.wizard_start_title))
            TgTextField(
                value = horizon.fieldText(today),
                onValueChange = { text ->
                    onUpdate { it.copy(horizon = it.horizon.copy(startDateText = text.take(START_TEXT_MAX))) }
                },
                label = stringResource(R.string.wizard_start_label),
                placeholder = stringResource(R.string.wizard_target_date_hint),
                supportingText = stringResource(R.string.wizard_start_hint),
                errorText = error,
                modifier = Modifier.testTag(WIZARD_START_DATE_TAG),
            )
            if (horizon.startDateText != null) {
                TgButton(
                    text = stringResource(R.string.wizard_start_reset),
                    onClick = { onUpdate { it.copy(horizon = it.horizon.copy(startDateText = null)) } },
                    variant = TgButtonVariant.Outline,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val start = (check as? StartDateCheck.Valid)?.date
            if (start != null) {
                WizardBodyText(stringResource(R.string.wizard_start_summary, DateFormat.format(start, DateStyle.LONG)))
                if (start.dayOfWeek != DayOfWeek.MONDAY) {
                    WizardBodyText(stringResource(R.string.wizard_start_not_monday))
                }
                horizon.roughEnd(today)?.let { end ->
                    WizardBodyText(stringResource(R.string.wizard_end_summary, DateFormat.format(end, DateStyle.LONG)))
                }
            }
        }
    }
}
