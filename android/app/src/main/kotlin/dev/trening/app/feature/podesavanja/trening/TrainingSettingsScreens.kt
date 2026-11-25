package dev.trening.app.feature.podesavanja.trening

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.feature.lakat.Lakat
import dev.trening.app.feature.lakat.PrijaviProblem
import dev.trening.app.feature.podesavanja.PodesavanjaBody
import dev.trening.app.feature.podesavanja.PodesavanjaPage
import dev.trening.app.feature.podesavanja.PodesavanjaSectionHeading
import dev.trening.app.feature.revision.RevisionText
import dev.trening.app.feature.wizard.EquipmentStep
import dev.trening.app.feature.wizard.PrioritiesStep
import dev.trening.app.feature.wizard.ScheduleStep
import dev.trening.app.feature.wizard.StateStep
import dev.trening.app.feature.wizard.ToleratedStep
import dev.trening.app.feature.wizard.WizardPayload
import dev.trening.app.format.DateFormat
import dev.trening.app.format.DateStyle
import dev.trening.app.nav.AppRoute
import dev.trening.data.repo.SettingsConsequence
import dev.trening.data.repo.SettingsPreview
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgNumberStepper
import dev.trening.designsystem.component.TgSeparator
import dev.trening.designsystem.component.TgSwitch
import dev.trening.designsystem.component.TgTextField
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.FixedItemSettings
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.rules.RuleOverrideKey
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal const val TRAINING_SETTINGS_PREVIEW_TAG = "trening_settings_preview"
internal const val TRAINING_SETTINGS_CONFIRM_TAG = "trening_settings_confirm"
internal const val TRAINING_SETTINGS_CONSEQUENCE_TAG = "trening_settings_consequence"
internal const val TRAINING_SETTINGS_OUTCOME_TAG = "trening_settings_outcome"

/** Prikaz formula (Napredno): uređajsko podešavanje, čuva se odmah, ne menja plan. */
internal class FormulaToggle(
    val checked: Boolean?,
    val onChange: (Boolean) -> Unit,
)

/**
 * Ekran jednog podešavanja treninga (PRD F11): izmena, pa "Pregledaj posledice", pa jedna potvrda. Izmena koja
 * menja buduće stavke postaje revizija plana (T059) od prvog dana koji sme da se menja.
 */
@Composable
internal fun TrainingSettingsScreen(
    kind: TrainingSettingsKind,
    title: String,
    routeName: String,
    actions: TrainingSettingsActions,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onOpen: (AppRoute) -> Unit = {},
    formulas: FormulaToggle? = null,
    viewModel: TrainingSettingsViewModel =
        viewModel(key = "trening_settings_${kind.name}") {
            TrainingSettingsViewModel(kind, actions)
        },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    PodesavanjaPage(title = title, routeName = routeName, modifier = modifier, onBack = onBack) {
        when (val step = state.step) {
            SettingsStep.Loading -> PodesavanjaBody(stringResource(R.string.trening_settings_loading))
            SettingsStep.NoProfile -> PodesavanjaBody(stringResource(R.string.trening_settings_no_profile))
            else -> {
                SettingsEditor(
                    kind = kind,
                    state = state,
                    onOpen = onOpen,
                    formulas = formulas,
                    onPayloadChange = viewModel::updatePayload,
                    onFixedChange = viewModel::updateFixed,
                    onOverrideChange = viewModel::updateOverride,
                    onOverridesReset = viewModel::resetOverrides,
                )
                TgSeparator()
                SettingsActions(
                    kind = kind,
                    draft = state.draft,
                    step = step,
                    canPreview = step == SettingsStep.Editing && viewModel.canPreview(state),
                    onPreview = viewModel::preview,
                    onConfirm = viewModel::confirm,
                    onEdit = viewModel::edit,
                    onRecompute = viewModel::recompute,
                    onReload = viewModel::reload,
                )
            }
        }
    }
}

@Composable
private fun SettingsEditor(
    kind: TrainingSettingsKind,
    state: TrainingSettingsUiState,
    onOpen: (AppRoute) -> Unit,
    formulas: FormulaToggle?,
    onPayloadChange: ((WizardPayload) -> WizardPayload) -> Unit,
    onFixedChange: (FixedItemSettings) -> Unit,
    onOverrideChange: (RuleOverrideKey, Double) -> Unit,
    onOverridesReset: () -> Unit,
) {
    val payload = state.draft.payload
    when (kind) {
        TrainingSettingsKind.RASPORED -> {
            PodesavanjaBody(stringResource(R.string.trening_settings_raspored_intro))
            ScheduleStep(payload, onPayloadChange)
        }
        TrainingSettingsKind.OPREMA -> {
            PodesavanjaBody(stringResource(R.string.trening_settings_oprema_intro))
            EquipmentStep(payload, onPayloadChange)
        }
        TrainingSettingsKind.PRIORITETI -> {
            PodesavanjaBody(stringResource(R.string.trening_settings_prioriteti_intro))
            PrioritiesStep(payload, onPayloadChange)
        }
        TrainingSettingsKind.STANJE -> {
            PodesavanjaBody(stringResource(R.string.trening_settings_stanje_intro))
            StateStep(payload, onPayloadChange, showElbow = false)
            ElbowCard(state.settings?.elbowMode == true, onOpen)
        }
        TrainingSettingsKind.TOLERISANO -> {
            PodesavanjaBody(stringResource(R.string.trening_settings_tolerisano_intro))
            if (state.settings?.elbowMode != true) {
                TgAlert(
                    title = stringResource(R.string.trening_settings_tolerisano_not_elbow),
                    variant = TgAlertVariant.Default,
                )
            }
            ToleratedStep(payload, onPayloadChange)
        }
        TrainingSettingsKind.REHAB -> RehabEditor(state.draft.fixed, onFixedChange)
        TrainingSettingsKind.NAPREDNO ->
            NaprednoEditor(state.draft.overrides, formulas, onOverrideChange, onOverridesReset)
    }
}

@Composable
private fun ElbowCard(
    elbowMode: Boolean,
    onOpen: (AppRoute) -> Unit,
) {
    TgCard {
        PodesavanjaSectionHeading(stringResource(R.string.trening_settings_elbow_title))
        PodesavanjaBody(
            stringResource(if (elbowMode) R.string.trening_settings_elbow_on else R.string.trening_settings_elbow_off),
        )
        if (elbowMode) {
            TgButton(
                text = stringResource(R.string.trening_settings_open_lakat),
                onClick = { onOpen(Lakat) },
                variant = TgButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        TgButton(
            text = stringResource(R.string.trening_settings_report),
            onClick = { onOpen(PrijaviProblem) },
            variant = TgButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun RehabEditor(
    fixed: FixedItemSettings,
    onChange: (FixedItemSettings) -> Unit,
) {
    val error = stringResource(R.string.trening_settings_text_error, TrainingSettingsDrafts.TEXT_MAX)
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        PodesavanjaBody(stringResource(R.string.trening_settings_rehab_intro))
        TgSwitch(
            checked = fixed.rehabEnabled,
            onCheckedChange = { onChange(fixed.copy(rehabEnabled = it)) },
            label = stringResource(R.string.trening_settings_rehab_switch),
        )
        TgTextField(
            value = fixed.rehabText,
            onValueChange = { onChange(fixed.copy(rehabText = it.take(TrainingSettingsDrafts.TEXT_MAX))) },
            label = stringResource(R.string.trening_settings_rehab_text),
            errorText = error.takeUnless { TrainingSettingsDrafts.textValid(fixed.rehabText) },
            singleLine = false,
            modifier = Modifier.fillMaxWidth(),
        )
        TgSwitch(
            checked = fixed.prehabEnabled,
            onCheckedChange = { onChange(fixed.copy(prehabEnabled = it)) },
            label = stringResource(R.string.trening_settings_prehab_switch),
        )
        TgTextField(
            value = fixed.prehabText,
            onValueChange = { onChange(fixed.copy(prehabText = it.take(TrainingSettingsDrafts.TEXT_MAX))) },
            label = stringResource(R.string.trening_settings_prehab_text),
            errorText = error.takeUnless { TrainingSettingsDrafts.textValid(fixed.prehabText) },
            singleLine = false,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Prikaz praga: razlomci kao procenti, ostalo kao ceo broj. */
private val RuleOverrideKey.scale: Int
    get() =
        when (this) {
            RuleOverrideKey.READINESS_SLEEP_HOURS_YELLOW_BELOW,
            RuleOverrideKey.READINESS_ENERGY_YELLOW_AT_MOST,
            RuleOverrideKey.READINESS_FATIGUE_YELLOW_AT_LEAST,
            RuleOverrideKey.READINESS_STRESS_YELLOW_AT_LEAST,
            -> 1
            else -> PERCENT
        }

private val RuleOverrideKey.step: Int get() = if (scale == PERCENT) PERCENT_STEP else 1

private const val PERCENT = 100
private const val PERCENT_STEP = 5

@StringRes
private fun RuleOverrideKey.label(): Int =
    when (this) {
        RuleOverrideKey.READINESS_SLEEP_HOURS_YELLOW_BELOW -> R.string.trening_settings_key_sleep
        RuleOverrideKey.READINESS_ENERGY_YELLOW_AT_MOST -> R.string.trening_settings_key_energy
        RuleOverrideKey.READINESS_FATIGUE_YELLOW_AT_LEAST -> R.string.trening_settings_key_fatigue
        RuleOverrideKey.READINESS_STRESS_YELLOW_AT_LEAST -> R.string.trening_settings_key_stress
        RuleOverrideKey.READINESS_YELLOW_MULTI_REDUCTION_MIN -> R.string.trening_settings_key_yellow_min
        RuleOverrideKey.READINESS_YELLOW_MULTI_REDUCTION_MAX -> R.string.trening_settings_key_yellow_max
        RuleOverrideKey.TREND_PERFORMANCE_DROP -> R.string.trening_settings_key_trend_drop
        RuleOverrideKey.TRAINING_MAX_CONSERVATIVE_FACTOR -> R.string.trening_settings_key_tm_factor
        RuleOverrideKey.DELOAD_PLANNED_REDUCTION_MIN -> R.string.trening_settings_key_deload_min
        RuleOverrideKey.DELOAD_PLANNED_REDUCTION_MAX -> R.string.trening_settings_key_deload_max
        RuleOverrideKey.SPECIALIZATION_INCLINE_REDUCTION_MIN -> R.string.trening_settings_key_incline_min
        RuleOverrideKey.SPECIALIZATION_INCLINE_REDUCTION_MAX -> R.string.trening_settings_key_incline_max
    }

internal fun overrideTag(key: RuleOverrideKey): String = "trening_settings_override_${key.name}"

@Composable
private fun NaprednoEditor(
    overrides: Map<RuleOverrideKey, Double>,
    formulas: FormulaToggle?,
    onOverrideChange: (RuleOverrideKey, Double) -> Unit,
    onOverridesReset: () -> Unit,
) {
    val config = RuleConfigs.current
    PodesavanjaBody(stringResource(R.string.trening_settings_napredno_intro))
    PodesavanjaSectionHeading(stringResource(R.string.trening_settings_napredno_thresholds))
    RuleOverrideKey.entries.forEach { key ->
        val bound = config.overrideBounds.getValue(key.code)
        val scale = key.scale
        val range = ceil(bound.min * scale).toInt()..floor(bound.max * scale).toInt()
        val value = ((overrides[key] ?: key.valueIn(config)) * scale).roundToInt()
        val label = stringResource(key.label())
        TgCard(modifier = Modifier.testTag(overrideTag(key))) {
            Text(text = label, style = MaterialTheme.typography.titleSmall)
            TgNumberStepper(
                value = value,
                onValueChange = { onOverrideChange(key, it.toDouble() / scale) },
                label = label,
                range = range,
                step = key.step,
            )
            PodesavanjaBody(
                stringResource(
                    R.string.trening_settings_napredno_range,
                    range.first,
                    range.last,
                    (key.valueIn(config) * scale).roundToInt(),
                ),
            )
        }
    }
    if (TrainingSettingsDrafts.overrides(overrides) == null) {
        TgAlert(title = stringResource(R.string.trening_settings_napredno_invalid), variant = TgAlertVariant.Warning)
    }
    TgButton(
        text = stringResource(R.string.trening_settings_napredno_reset),
        onClick = onOverridesReset,
        variant = TgButtonVariant.Outline,
        modifier = Modifier.fillMaxWidth(),
    )
    if (formulas != null) {
        PodesavanjaSectionHeading(stringResource(R.string.trening_settings_napredno_display))
        TgSwitch(
            checked = formulas.checked == true,
            onCheckedChange = formulas.onChange,
            label = stringResource(R.string.trening_settings_formulas_label),
            description = stringResource(R.string.trening_settings_formulas_desc),
            enabled = formulas.checked != null,
        )
    }
}

@Composable
private fun SettingsActions(
    kind: TrainingSettingsKind,
    draft: TrainingSettingsDraft,
    step: SettingsStep,
    canPreview: Boolean,
    onPreview: () -> Unit,
    onConfirm: () -> Unit,
    onEdit: () -> Unit,
    onRecompute: () -> Unit,
    onReload: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
    ) {
        when (step) {
            SettingsStep.Editing -> {
                if (!canPreview) {
                    val valid = TrainingSettingsDrafts.change(kind, draft) != null
                    PodesavanjaBody(
                        stringResource(
                            if (valid) R.string.trening_settings_no_change else R.string.trening_settings_invalid_draft,
                        ),
                    )
                }
                TgButton(
                    text = stringResource(R.string.trening_settings_preview),
                    onClick = onPreview,
                    size = TgButtonSize.Large,
                    enabled = canPreview,
                    modifier = Modifier.fillMaxWidth().testTag(TRAINING_SETTINGS_PREVIEW_TAG),
                )
            }
            SettingsStep.Working -> PodesavanjaBody(stringResource(R.string.trening_settings_working))
            is SettingsStep.Previewing -> {
                ConsequenceCard(step.preview)
                TgButton(
                    text = stringResource(R.string.trening_settings_confirm),
                    onClick = onConfirm,
                    size = TgButtonSize.Large,
                    modifier = Modifier.fillMaxWidth().testTag(TRAINING_SETTINGS_CONFIRM_TAG),
                )
                TgButton(
                    text = stringResource(R.string.trening_settings_edit),
                    onClick = onEdit,
                    variant = TgButtonVariant.Outline,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            is SettingsStep.Done -> OutcomeContent(step.outcome, onRecompute)
            SettingsStep.Failed -> {
                TgAlert(title = stringResource(R.string.trening_settings_failed), variant = TgAlertVariant.Destructive)
                TgButton(
                    text = stringResource(R.string.trening_settings_retry),
                    onClick = onReload,
                    variant = TgButtonVariant.Outline,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            SettingsStep.Loading, SettingsStep.NoProfile -> Unit
        }
    }
}

@Composable
private fun OutcomeContent(
    outcome: SettingsOutcome,
    onRecompute: () -> Unit,
) {
    val modifier = Modifier.testTag(TRAINING_SETTINGS_OUTCOME_TAG).semantics { liveRegion = LiveRegionMode.Polite }
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        when (outcome) {
            SettingsOutcome.Saved ->
                TgAlert(title = stringResource(R.string.trening_settings_done_saved), modifier = modifier)
            is SettingsOutcome.Revised ->
                TgAlert(
                    title = stringResource(R.string.trening_settings_done_revised, DateFormat.format(outcome.from)),
                    modifier = modifier,
                )
            SettingsOutcome.AwaitingConfirmation ->
                TgAlert(title = stringResource(R.string.trening_settings_done_awaiting), modifier = modifier)
            SettingsOutcome.Stale -> {
                TgAlert(
                    title = stringResource(R.string.trening_settings_stale_title),
                    description = stringResource(R.string.trening_settings_stale_body),
                    variant = TgAlertVariant.Warning,
                    modifier = modifier,
                )
                TgButton(
                    text = stringResource(R.string.trening_settings_recompute),
                    onClick = onRecompute,
                    size = TgButtonSize.Large,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            SettingsOutcome.Invalid ->
                TgAlert(
                    title = stringResource(R.string.trening_settings_invalid),
                    variant = TgAlertVariant.Destructive,
                    modifier = modifier,
                )
        }
    }
}

/** Pregled posledica: šta se menja, od kog dana i koliko (PRD F11), rečima. */
@Composable
private fun ConsequenceCard(preview: SettingsPreview) {
    TgCard(modifier = Modifier.testTag(TRAINING_SETTINGS_CONSEQUENCE_TAG)) {
        PodesavanjaSectionHeading(stringResource(R.string.trening_settings_consequence_title))
        when (val consequence = preview.consequence) {
            is SettingsConsequence.NextCycle -> {
                val end = consequence.activeCycleEnd
                PodesavanjaBody(
                    if (end == null) {
                        stringResource(R.string.trening_settings_next_cycle)
                    } else {
                        stringResource(R.string.trening_settings_next_cycle_date, DateFormat.format(end))
                    },
                )
            }
            SettingsConsequence.FutureEvaluations ->
                PodesavanjaBody(stringResource(R.string.trening_settings_future_evaluations))
            SettingsConsequence.NoPlan -> PodesavanjaBody(stringResource(R.string.trening_settings_no_plan))
            SettingsConsequence.NoPlanChange ->
                PodesavanjaBody(
                    stringResource(R.string.trening_settings_no_plan_change),
                )
            is SettingsConsequence.Revision -> RevisionSummary(consequence)
        }
    }
}

@Composable
private fun RevisionSummary(consequence: SettingsConsequence.Revision) {
    Text(
        text =
            stringResource(
                R.string.trening_settings_revision_from,
                DateFormat.format(consequence.from),
                consequence.changedDates.size,
            ),
        style = MaterialTheme.typography.bodyLarge,
    )
    if (consequence.removedItems > 0) {
        PodesavanjaBody(stringResource(R.string.trening_settings_revision_removed, consequence.removedItems))
    }
    val diff = consequence.diff
    if (diff.setsBefore != diff.setsAfter) PodesavanjaBody(RevisionText.sets(diff))
    diff.families.forEach { PodesavanjaBody(RevisionText.family(it)) }
    val shown = consequence.changedDates.take(SHOWN_DAYS).joinToString(", ") { DateFormat.format(it, DateStyle.SHORT) }
    val more = consequence.changedDates.size - SHOWN_DAYS
    val days =
        if (more > 0) "$shown ${stringResource(R.string.trening_settings_revision_more, more)}" else shown
    PodesavanjaBody(stringResource(R.string.trening_settings_revision_days, days))
    PodesavanjaBody(stringResource(R.string.trening_settings_revision_note))
}

private const val SHOWN_DAYS = 5
