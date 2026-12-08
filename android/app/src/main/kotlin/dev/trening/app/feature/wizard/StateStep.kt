package dev.trening.app.feature.wizard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import dev.trening.app.R
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgRadioRow
import dev.trening.designsystem.component.TgSectionTitle
import dev.trening.designsystem.component.TgSeparator
import dev.trening.designsystem.component.TgSwitch
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.ThyroidStatus

@Composable
private fun limitationLabel(limitation: Limitation): String =
    stringResource(
        when (limitation) {
            Limitation.NO_HANG -> R.string.wizard_limit_no_hang
            Limitation.NO_DIPS -> R.string.wizard_limit_no_dips
            Limitation.NO_PUSHUPS -> R.string.wizard_limit_no_pushups
            Limitation.NO_PULLUPS -> R.string.wizard_limit_no_pullups
            Limitation.NO_LEGS -> R.string.wizard_limit_no_legs
        },
    )

/** Korak `state`: ograničenja, povreda lakta sa napomenom, Hashimoto kao kontekst (PRD F13.3, 1.4). */
@Composable
internal fun StateStep(
    payload: WizardPayload,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
    modifier: Modifier = Modifier,
    /** Podešavanja (T081) lakat ne uključuju ovde: to rade "Prijavi problem" i ekran Lakat (T079, T080). */
    showElbow: Boolean = true,
) {
    val state = payload.state
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.lg)) {
        LimitationsSection(state, onUpdate)
        TgSeparator()
        if (showElbow) {
            ElbowSection(state, onUpdate)
            TgSeparator()
        }
        HashimotoSection(state, onUpdate)
    }
}

private fun WizardPayload.withState(change: StateAnswers.() -> StateAnswers): WizardPayload =
    copy(state = state.change())

@Composable
private fun LimitationsSection(
    state: StateAnswers,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        TgSectionTitle(stringResource(R.string.wizard_limits_title))
        WizardBodyText(stringResource(R.string.wizard_limits_intro))
        Limitation.entries.forEach { limitation ->
            TgSwitch(
                checked = limitation in state.limitations,
                onCheckedChange = { on -> onUpdate { it.withLimitation(limitation, on) } },
                label = limitationLabel(limitation),
            )
        }
        TgSwitch(
            checked = state.medicalRestriction,
            onCheckedChange = { on -> onUpdate { it.withState { copy(medicalRestriction = on) } } },
            label = stringResource(R.string.wizard_medical_label),
        )
        if (state.medicalRestriction) {
            TgAlert(
                title = stringResource(R.string.wizard_medical_warning_title),
                description = stringResource(R.string.wizard_medical_warning_body),
                variant = TgAlertVariant.Warning,
            )
        }
    }
}

/** Ogranicenje isklucuje vezbe, pa se njihove tolerisane doze izbacuju iz nacrta (D181). */
internal fun WizardPayload.withLimitation(
    limitation: Limitation,
    on: Boolean,
): WizardPayload {
    val limitations = if (on) state.limitations + limitation else state.limitations - limitation
    if (limitations == state.limitations) return this
    val nextState = state.copy(limitations = limitations)
    val allowed = ToleratedExercises.available(nextState).toSet()
    return copy(state = nextState, tolerated = tolerated.filter { it.exercise in allowed })
}

@Composable
private fun ElbowSection(
    state: StateAnswers,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        TgSectionTitle(stringResource(R.string.wizard_elbow_title))
        TgSwitch(
            checked = state.elbowInjury,
            onCheckedChange = { on -> onUpdate { it.withState { copy(elbowInjury = on) } } },
            label = stringResource(R.string.wizard_elbow_label),
            description = stringResource(R.string.wizard_elbow_desc),
        )
        if (state.elbowInjury) {
            TgAlert(
                title = stringResource(R.string.wizard_elbow_disclaimer_title),
                description = stringResource(R.string.wizard_elbow_disclaimer_body),
                variant = TgAlertVariant.Warning,
                modifier = Modifier.testTag(WIZARD_ELBOW_DISCLAIMER_TAG),
            )
            WizardBodyText(stringResource(R.string.wizard_elbow_start_note))
        }
    }
}

@Composable
private fun HashimotoSection(
    state: StateAnswers,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        TgSectionTitle(stringResource(R.string.wizard_hashimoto_title))
        TgSwitch(
            checked = state.hashimoto,
            onCheckedChange = { on -> onUpdate { it.withState { copy(hashimoto = on) } } },
            label = stringResource(R.string.wizard_hashimoto_label),
            description = stringResource(R.string.wizard_hashimoto_desc),
        )
        if (!state.hashimoto) return
        WizardBodyText(stringResource(R.string.wizard_thyroid_question))
        WizardChoiceGroup {
            thyroidOptions.forEach { (status, labelRes) ->
                TgRadioRow(
                    label = stringResource(labelRes),
                    selected = state.thyroidStatus == status,
                    onClick = { onUpdate { it.withState { copy(thyroidStatus = status) } } },
                )
            }
        }
        when (state.thyroidStatus) {
            ThyroidStatus.UNREGULATED ->
                TgAlert(
                    title = stringResource(R.string.wizard_thyroid_unregulated_title),
                    description = stringResource(R.string.wizard_thyroid_unregulated_body),
                    variant = TgAlertVariant.Warning,
                )
            ThyroidStatus.STABLE -> WizardBodyText(stringResource(R.string.wizard_thyroid_stable_note))
            ThyroidStatus.UNKNOWN -> WizardBodyText(stringResource(R.string.wizard_thyroid_unknown_note))
            null -> Unit
        }
    }
}

private val thyroidOptions: List<Pair<ThyroidStatus, Int>> =
    listOf(
        ThyroidStatus.STABLE to R.string.wizard_thyroid_stable,
        ThyroidStatus.UNREGULATED to R.string.wizard_thyroid_unregulated,
        ThyroidStatus.UNKNOWN to R.string.wizard_thyroid_unknown,
    )
