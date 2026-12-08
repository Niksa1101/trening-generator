package dev.trening.app.feature.checkin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import dev.trening.app.R
import dev.trening.app.format.Labels
import dev.trening.app.ui.FormFrame
import dev.trening.app.ui.FormSection
import dev.trening.app.ui.isCompactScreen
import dev.trening.data.repo.CheckInSetup
import dev.trening.data.repo.PainSpec
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgChoiceButton
import dev.trening.designsystem.component.TgNumberStepper
import dev.trening.designsystem.component.TgScaleSelector
import dev.trening.designsystem.component.TgScales
import dev.trening.designsystem.component.TgSwitch
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.ThyroidStatus

const val CHECKIN_SLEEP_TAG = "checkin_sleep"
const val CHECKIN_SLEEP_HALF_TAG = "checkin_sleep_half"
const val CHECKIN_QUALITY_TAG = "checkin_quality"
const val CHECKIN_ENERGY_TAG = "checkin_energy"
const val CHECKIN_FATIGUE_TAG = "checkin_fatigue"
const val CHECKIN_STRESS_TAG = "checkin_stress"
const val CHECKIN_PAIN_SWITCH_TAG = "checkin_pain_switch"
const val CHECKIN_PAIN_NONE_TAG = "checkin_pain_none"
const val CHECKIN_SYMPTOMS_SWITCH_TAG = "checkin_symptoms_switch"
const val CHECKIN_SYMPTOMS_TAG = "checkin_symptoms"
const val CHECKIN_REPORT_TAG = "checkin_report"
const val CHECKIN_MORE_TAG = "checkin_more"
const val CHECKIN_HR_SWITCH_TAG = "checkin_hr_switch"
const val CHECKIN_HR_TAG = "checkin_hr"
const val CHECKIN_EXTENDED_TAG = "checkin_extended"
const val CHECKIN_UNUSUAL_TAG = "checkin_unusual"
const val CHECKIN_HASHIMOTO_TAG = "checkin_hashimoto"

fun checkinPainTag(
    region: BodyRegion,
    location: PainLocation,
): String = "checkin_pain_${region.code}_${location.code}"

fun checkinSymptomTag(symptom: SafetySymptom): String = "checkin_symptom_${symptom.code}"

fun checkinFunctionTag(loss: FunctionLoss): String = "checkin_function_${loss.code}"

@Composable
internal fun CheckInForm(
    state: CheckInState.Form,
    handlers: CheckInHandlers,
) {
    val draft = state.draft
    val setup = state.setup
    val missing = draft.missing(setup)
    FormFrame(
        message = { MessageAlert(state.message) },
        hint = {
            if (missing.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.checkin_missing, missingList(missing)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().testTag(CHECKIN_MISSING_TAG),
                )
            }
        },
        action = {
            TgButton(
                text = stringResource(if (state.saving) R.string.checkin_saving else R.string.checkin_save),
                onClick = handlers.onSave,
                enabled = missing.isEmpty() && !state.saving,
                size = TgButtonSize.Large,
                modifier = Modifier.fillMaxWidth().testTag(CHECKIN_SAVE_TAG),
            )
        },
    ) {
        Text(
            text = stringResource(R.string.checkin_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SleepSection(draft, handlers.onUpdate)
        FeelSection(draft, handlers.onUpdate)
        PainSection(setup, draft, handlers.onUpdate)
        SymptomsSection(draft, handlers)
        MoreSection(draft, handlers.onUpdate)
        if (draft.hasSignal(setup)) ExtendedSection(setup, draft, handlers.onUpdate)
    }
}

@Composable
private fun missingList(missing: List<Missing>): String =
    missing.map { stringResource(missingText(it)) }.joinToString(", ")

/** Pitanje sa skalom: naslov, red dugmadi (jedan tap po odgovoru) i oznake krajeva. */
@Composable
private fun ScaleQuestion(
    title: String,
    selected: Int?,
    range: IntRange,
    tag: String,
    onSelect: (Int) -> Unit,
    valueLabels: Map<Int, String> = emptyMap(),
    lowLabel: String? = null,
    highLabel: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        Text(text = title, style = MaterialTheme.typography.titleSmall)
        TgScaleSelector(
            range = range,
            selected = selected,
            onSelect = onSelect,
            valueLabels = valueLabels,
            lowLabel = lowLabel,
            highLabel = highLabel,
            modifier = Modifier.testTag(tag),
        )
    }
}

@Composable
private fun SleepSection(
    draft: CheckInDraft,
    onUpdate: ((CheckInDraft) -> CheckInDraft) -> Unit,
) {
    val hours = MIN_SLEEP_HOURS..MAX_SLEEP_HOURS
    val hourLabels = hours.associateWith { stringResource(R.string.checkin_sleep_hours_value, it) }
    FormSection(stringResource(R.string.checkin_section_sleep)) {
        ScaleQuestion(
            title = stringResource(R.string.checkin_sleep_hours),
            selected = draft.sleepHours,
            range = hours,
            tag = CHECKIN_SLEEP_TAG,
            onSelect = { value -> onUpdate { it.copy(sleepHours = value) } },
            valueLabels = hourLabels,
            lowLabel = stringResource(R.string.checkin_sleep_hours_low),
            highLabel = stringResource(R.string.checkin_sleep_hours_high),
        )
        TgSwitch(
            checked = draft.sleepHalfHour,
            onCheckedChange = { value -> onUpdate { it.copy(sleepHalfHour = value) } },
            label = stringResource(R.string.checkin_sleep_half),
            modifier = Modifier.testTag(CHECKIN_SLEEP_HALF_TAG),
        )
        ScaleQuestion(
            title = stringResource(R.string.checkin_sleep_quality),
            selected = draft.sleepQuality,
            range = TgScales.OneToFive,
            tag = CHECKIN_QUALITY_TAG,
            onSelect = { value -> onUpdate { it.copy(sleepQuality = value) } },
            valueLabels = qualityLabels(),
        )
    }
}

@Composable
private fun qualityLabels(): Map<Int, String> =
    mapOf(
        1 to stringResource(R.string.checkin_quality_1),
        2 to stringResource(R.string.checkin_quality_2),
        3 to stringResource(R.string.checkin_quality_3),
        4 to stringResource(R.string.checkin_quality_4),
        5 to stringResource(R.string.checkin_quality_5),
    )

@Composable
private fun levelLabels(): Map<Int, String> =
    mapOf(
        1 to stringResource(R.string.checkin_level_1),
        2 to stringResource(R.string.checkin_level_2),
        3 to stringResource(R.string.checkin_level_3),
        4 to stringResource(R.string.checkin_level_4),
        5 to stringResource(R.string.checkin_level_5),
    )

@Composable
private fun FeelSection(
    draft: CheckInDraft,
    onUpdate: ((CheckInDraft) -> CheckInDraft) -> Unit,
) {
    val labels = levelLabels()
    FormSection(stringResource(R.string.checkin_section_feel)) {
        ScaleQuestion(
            title = stringResource(R.string.checkin_energy),
            selected = draft.energy,
            range = TgScales.OneToFive,
            tag = CHECKIN_ENERGY_TAG,
            onSelect = { value -> onUpdate { it.copy(energy = value) } },
            valueLabels = labels,
            lowLabel = stringResource(R.string.checkin_energy_low),
            highLabel = stringResource(R.string.checkin_energy_high),
        )
        ScaleQuestion(
            title = stringResource(R.string.checkin_fatigue),
            selected = draft.fatigue,
            range = TgScales.OneToFive,
            tag = CHECKIN_FATIGUE_TAG,
            onSelect = { value -> onUpdate { it.copy(fatigue = value) } },
            valueLabels = labels,
            lowLabel = stringResource(R.string.checkin_fatigue_low),
            highLabel = stringResource(R.string.checkin_fatigue_high),
        )
        ScaleQuestion(
            title = stringResource(R.string.checkin_stress),
            selected = draft.stress,
            range = TgScales.OneToFive,
            tag = CHECKIN_STRESS_TAG,
            onSelect = { value -> onUpdate { it.copy(stress = value) } },
            valueLabels = labels,
            lowLabel = stringResource(R.string.checkin_stress_low),
            highLabel = stringResource(R.string.checkin_stress_high),
        )
    }
}

@Composable
private fun PainSection(
    setup: CheckInSetup,
    draft: CheckInDraft,
    onUpdate: ((CheckInDraft) -> CheckInDraft) -> Unit,
) {
    val required = setup.pain.filter { it.required }
    val optional = setup.pain.filter { !it.required }
    FormSection(stringResource(R.string.checkin_section_pain)) {
        if (required.isNotEmpty()) {
            Text(
                text = stringResource(R.string.checkin_pain_required, requiredRegions(required)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TgButton(
                text = stringResource(R.string.checkin_pain_none),
                onClick = { onUpdate { d -> d.copy(pain = d.pain + required.associate { it.key() to 0 }) } },
                variant = TgButtonVariant.Outline,
                modifier = Modifier.testTag(CHECKIN_PAIN_NONE_TAG),
            )
            required.forEach { PainQuestion(it, draft, onUpdate) }
        }
        if (optional.isNotEmpty()) {
            TgSwitch(
                checked = draft.painOn,
                onCheckedChange = { value -> onUpdate { it.copy(painOn = value) } },
                label = stringResource(R.string.checkin_pain_switch),
                description = stringResource(R.string.checkin_pain_switch_desc),
                modifier = Modifier.testTag(CHECKIN_PAIN_SWITCH_TAG),
            )
            if (draft.painOn) optional.forEach { PainQuestion(it, draft, onUpdate) }
        }
    }
}

private fun requiredRegions(required: List<PainSpec>): String =
    required
        .map { it.region }
        .distinct()
        .joinToString(", ") { Labels.region(it) }

@Composable
private fun PainQuestion(
    spec: PainSpec,
    draft: CheckInDraft,
    onUpdate: ((CheckInDraft) -> CheckInDraft) -> Unit,
) {
    ScaleQuestion(
        title = painLabel(spec),
        selected = draft.pain[spec.key()],
        range = TgScales.ZeroToTen,
        tag = checkinPainTag(spec.region, spec.location),
        onSelect = { value -> onUpdate { it.copy(pain = it.pain + (spec.key() to value)) } },
        lowLabel = stringResource(R.string.checkin_pain_low),
        highLabel = stringResource(R.string.checkin_pain_high),
    )
}

@Composable
private fun SymptomsSection(
    draft: CheckInDraft,
    handlers: CheckInHandlers,
) {
    FormSection(stringResource(R.string.checkin_section_symptoms)) {
        TgSwitch(
            checked = draft.symptomsOn,
            onCheckedChange = { value -> handlers.onUpdate { it.copy(symptomsOn = value) } },
            label = stringResource(R.string.checkin_symptoms_switch),
            description = stringResource(R.string.checkin_symptoms_switch_desc),
            modifier = Modifier.testTag(CHECKIN_SYMPTOMS_SWITCH_TAG),
        )
        if (draft.symptomsOn) {
            Column(
                verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs),
                modifier = Modifier.testTag(CHECKIN_SYMPTOMS_TAG),
            ) {
                Text(text = stringResource(R.string.checkin_symptoms_pick), style = MaterialTheme.typography.bodyMedium)
                SafetySymptom.entries.forEach { symptom ->
                    TgSwitch(
                        checked = symptom in draft.symptoms,
                        onCheckedChange = { on ->
                            handlers.onUpdate { d ->
                                d.copy(symptoms = if (on) d.symptoms + symptom else d.symptoms - symptom)
                            }
                        },
                        label = stringResource(symptomText(symptom)),
                        modifier = Modifier.testTag(checkinSymptomTag(symptom)),
                    )
                }
            }
            TgAlert(
                title = stringResource(R.string.checkin_symptoms_warning),
                variant = TgAlertVariant.Destructive,
                action = {
                    TgButton(
                        text = stringResource(R.string.checkin_report),
                        onClick = handlers.onReport,
                        variant = TgButtonVariant.Outline,
                        modifier = Modifier.testTag(CHECKIN_REPORT_TAG),
                    )
                },
            )
        }
    }
}

/** Jutarnji puls je skriven iza "Više" i nije obavezan (D78). */
@Composable
private fun MoreSection(
    draft: CheckInDraft,
    onUpdate: ((CheckInDraft) -> CheckInDraft) -> Unit,
) {
    TgButton(
        text = stringResource(if (draft.showMore) R.string.checkin_more_hide else R.string.checkin_more_show),
        onClick = { onUpdate { it.copy(showMore = !it.showMore) } },
        variant = TgButtonVariant.Ghost,
        modifier = Modifier.testTag(CHECKIN_MORE_TAG),
    )
    if (!draft.showMore) return
    FormSection(stringResource(R.string.checkin_hr_title)) {
        Text(
            text = stringResource(R.string.checkin_hr_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TgSwitch(
            checked = draft.heartRateOn,
            onCheckedChange = { value -> onUpdate { it.copy(heartRateOn = value) } },
            label = stringResource(R.string.checkin_hr_switch),
            modifier = Modifier.testTag(CHECKIN_HR_SWITCH_TAG),
        )
        if (draft.heartRateOn) {
            Row(Modifier.testTag(CHECKIN_HR_TAG)) {
                TgNumberStepper(
                    value = draft.heartRate,
                    onValueChange = { value -> onUpdate { it.copy(heartRate = value) } },
                    label = stringResource(R.string.checkin_hr_value),
                    range = HEART_RATE_RANGE,
                )
            }
        }
    }
}

/** Prošireni upitnik: samo kad postoji signal problema (F16.1); Hashimoto je samo kontekst (F13.3). */
@Composable
private fun ExtendedSection(
    setup: CheckInSetup,
    draft: CheckInDraft,
    onUpdate: ((CheckInDraft) -> CheckInDraft) -> Unit,
) {
    FormSection(
        title = stringResource(R.string.checkin_section_extended),
        modifier = Modifier.testTag(CHECKIN_EXTENDED_TAG),
    ) {
        Text(
            text = stringResource(R.string.checkin_extended_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TgSwitch(
            checked = draft.unusualFatigue,
            onCheckedChange = { value -> onUpdate { it.copy(unusualFatigue = value) } },
            label = stringResource(R.string.checkin_unusual_fatigue),
            description = stringResource(R.string.checkin_unusual_fatigue_desc),
            modifier = Modifier.testTag(CHECKIN_UNUSUAL_TAG),
        )
        Text(text = stringResource(R.string.checkin_function_title), style = MaterialTheme.typography.bodyLarge)
        FunctionChoice(draft.functionLoss) { choice -> onUpdate { it.copy(functionLoss = choice) } }
        setup.hashimoto?.let { status ->
            val unregulated = status == ThyroidStatus.UNREGULATED
            TgAlert(
                title =
                    stringResource(
                        if (unregulated) R.string.checkin_hashimoto_unregulated else R.string.checkin_hashimoto_stable,
                    ),
                variant = if (unregulated) TgAlertVariant.Warning else TgAlertVariant.Default,
                modifier = Modifier.testTag(CHECKIN_HASHIMOTO_TAG),
            )
        }
    }
}

@Composable
private fun FunctionChoice(
    selected: FunctionLoss?,
    onSelect: (FunctionLoss) -> Unit,
) {
    val options =
        remember {
            listOf(
                FunctionLoss.NONE to R.string.checkin_function_none,
                FunctionLoss.MILD to R.string.checkin_function_mild,
                FunctionLoss.SIGNIFICANT to R.string.checkin_function_significant,
            )
        }
    val choice: @Composable (FunctionLoss, Int, Modifier) -> Unit = { loss, label, modifier ->
        TgChoiceButton(
            text = stringResource(label),
            selected = selected == loss,
            onClick = { onSelect(loss) },
            modifier = modifier.testTag(checkinFunctionTag(loss)),
        )
    }
    // Na velikom fontu odgovori idu jedan ispod drugog, da se reč ne lomi.
    if (isCompactScreen()) {
        Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
            options.forEach { (loss, label) -> choice(loss, label, Modifier.fillMaxWidth()) }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm), modifier = Modifier.fillMaxWidth()) {
            options.forEach { (loss, label) -> choice(loss, label, Modifier.weight(1f)) }
        }
    }
}
