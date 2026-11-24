package dev.trening.app.feature.checkin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.trening.app.R
import dev.trening.app.format.Labels
import dev.trening.data.repo.PainSpec
import dev.trening.data.repo.PostWorkoutSetup
import dev.trening.data.repo.RirQuestion
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgNumberStepper
import dev.trening.designsystem.component.TgScaleSelector
import dev.trening.designsystem.component.TgScales
import dev.trening.designsystem.component.TgSwitch
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.Side
import dev.trening.engine.model.SkipReason

const val POSTWORKOUT_RPE_TAG = "postworkout_rpe"
const val POSTWORKOUT_DURATION_TAG = "postworkout_duration"
const val POSTWORKOUT_EMOM_YES_TAG = "postworkout_emom_yes"
const val POSTWORKOUT_EMOM_NO_TAG = "postworkout_emom_no"
const val POSTWORKOUT_PAIN_SWITCH_TAG = "postworkout_pain_switch"
const val POSTWORKOUT_PAIN_NONE_TAG = "postworkout_pain_none"

fun postWorkoutRirTag(planItemId: Long): String = "postworkout_rir_$planItemId"

fun postWorkoutSkipTag(reason: SkipReason): String = "postworkout_skip_${reason.code}"

fun postWorkoutSideTag(side: Side): String = "postworkout_side_${side.code}"

fun postWorkoutPainTag(
    region: BodyRegion,
    location: PainLocation,
): String = "postworkout_pain_${region.code}_${location.code}"

private typealias DraftUpdate = ((PostWorkoutDraft) -> PostWorkoutDraft) -> Unit

@Composable
internal fun PostWorkoutForm(
    state: PostWorkoutState.Form,
    handlers: PostWorkoutHandlers,
) {
    val draft = state.draft
    val setup = state.setup
    val missing = draft.missing(setup)
    CheckInFrame(
        bottom = {
            if (state.message != null) {
                TgAlert(
                    title = stringResource(R.string.postworkout_message_failed),
                    variant = TgAlertVariant.Warning,
                    modifier = Modifier.testTag(POSTWORKOUT_MESSAGE_TAG),
                )
            }
            if (missing.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.postworkout_missing, missingList(missing)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(POSTWORKOUT_MISSING_TAG),
                )
            }
            TgButton(
                text = stringResource(if (state.saving) R.string.postworkout_saving else R.string.postworkout_save),
                onClick = handlers.onSave,
                enabled = missing.isEmpty() && !state.saving,
                size = TgButtonSize.Large,
                modifier = Modifier.fillMaxWidth().testTag(POSTWORKOUT_SAVE_TAG),
            )
        },
    ) {
        Text(
            text = stringResource(R.string.postworkout_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        EffortCard(draft, handlers.onUpdate)
        if (setup.unrecordedSets > 0) SkippedCard(setup, draft, handlers.onUpdate)
        if (setup.rirQuestions.isNotEmpty()) RirCard(setup.rirQuestions, draft, handlers.onUpdate)
        if (setup.hasEmom) EmomCard(draft, handlers.onUpdate)
        PainCard(setup, draft, handlers.onUpdate)
        DurationCard(setup, draft, handlers.onUpdate)
    }
}

@Composable
private fun missingList(missing: List<PostMissing>): String =
    missing
        .map {
            stringResource(
                when (it) {
                    PostMissing.RPE -> R.string.postworkout_missing_rpe
                    PostMissing.SKIP_REASON -> R.string.postworkout_missing_skip
                    PostMissing.PAIN -> R.string.postworkout_missing_pain
                },
            )
        }.joinToString(", ")

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { heading() },
    )
}

/** Pitanje sa skalom: naslov, red dugmadi (jedan tap po odgovoru) i oznake krajeva. */
@Composable
private fun ScaleQuestion(
    title: String,
    selected: Int?,
    range: IntRange,
    tag: String,
    onSelect: (Int) -> Unit,
    lowLabel: String? = null,
    highLabel: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
        TgScaleSelector(
            range = range,
            selected = selected,
            onSelect = onSelect,
            lowLabel = lowLabel,
            highLabel = highLabel,
            modifier = Modifier.testTag(tag),
        )
    }
}

@Composable
private fun EffortCard(
    draft: PostWorkoutDraft,
    onUpdate: DraftUpdate,
) {
    TgCard {
        SectionTitle(stringResource(R.string.postworkout_section_effort))
        ScaleQuestion(
            title = stringResource(R.string.postworkout_rpe_question),
            selected = draft.rpe,
            range = RPE_RANGE,
            tag = POSTWORKOUT_RPE_TAG,
            onSelect = { value -> onUpdate { it.copy(rpe = value) } },
            lowLabel = stringResource(R.string.postworkout_rpe_low),
            highLabel = stringResource(R.string.postworkout_rpe_high),
        )
    }
}

/** Razlog je jedan tap; dugmad idu jedno ispod drugog da stanu i na `fontScale` 2.0. */
@Composable
private fun SkippedCard(
    setup: PostWorkoutSetup,
    draft: PostWorkoutDraft,
    onUpdate: DraftUpdate,
) {
    TgCard {
        SectionTitle(stringResource(R.string.postworkout_section_skipped))
        Text(
            text = stringResource(R.string.postworkout_skipped_body, setup.unrecordedSets),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SKIP_REASONS.forEach { reason ->
            TgButton(
                text = stringResource(skipText(reason)),
                onClick = { onUpdate { it.copy(skipReason = reason) } },
                variant = if (draft.skipReason == reason) TgButtonVariant.Default else TgButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth().testTag(postWorkoutSkipTag(reason)),
            )
        }
    }
}

private fun skipText(reason: SkipReason): Int =
    when (reason) {
        SkipReason.TIME -> R.string.postworkout_skip_time
        SkipReason.EQUIPMENT -> R.string.postworkout_skip_equipment
        SkipReason.FATIGUE -> R.string.postworkout_skip_fatigue
        SkipReason.PAIN -> R.string.postworkout_skip_pain
        SkipReason.SAFETY, SkipReason.OTHER -> R.string.postworkout_skip_other
    }

@Composable
private fun RirCard(
    questions: List<RirQuestion>,
    draft: PostWorkoutDraft,
    onUpdate: DraftUpdate,
) {
    TgCard {
        SectionTitle(stringResource(R.string.postworkout_section_rir))
        Text(
            text = stringResource(R.string.postworkout_rir_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        questions.forEach { question ->
            ScaleQuestion(
                title = stringResource(R.string.postworkout_rir_question, Labels.exercise(question.exerciseCode)),
                selected = draft.rir[question.planItemId],
                range = RIR_RANGE,
                tag = postWorkoutRirTag(question.planItemId),
                onSelect = { value -> onUpdate { it.copy(rir = it.rir + (question.planItemId to value)) } },
                lowLabel = stringResource(R.string.postworkout_rir_low),
                highLabel = stringResource(R.string.postworkout_rir_high),
            )
        }
    }
}

@Composable
private fun EmomCard(
    draft: PostWorkoutDraft,
    onUpdate: DraftUpdate,
) {
    TgCard {
        SectionTitle(stringResource(R.string.postworkout_section_emom))
        Text(text = stringResource(R.string.postworkout_emom_question), style = MaterialTheme.typography.bodyLarge)
        TgButton(
            text = stringResource(R.string.postworkout_emom_yes),
            onClick = { onUpdate { it.copy(emomOk = true) } },
            variant = if (draft.emomOk == true) TgButtonVariant.Default else TgButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth().testTag(POSTWORKOUT_EMOM_YES_TAG),
        )
        TgButton(
            text = stringResource(R.string.postworkout_emom_no),
            onClick = { onUpdate { it.copy(emomOk = false) } },
            variant = if (draft.emomOk == false) TgButtonVariant.Default else TgButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth().testTag(POSTWORKOUT_EMOM_NO_TAG),
        )
    }
}

@Composable
private fun PainCard(
    setup: PostWorkoutSetup,
    draft: PostWorkoutDraft,
    onUpdate: DraftUpdate,
) {
    val required = setup.pain.filter { it.required }
    val optional = setup.pain.filter { !it.required }
    TgCard {
        SectionTitle(stringResource(R.string.postworkout_section_pain))
        if (required.isNotEmpty()) {
            Text(
                text =
                    stringResource(
                        R.string.postworkout_pain_required,
                        required.map { it.region }.distinct().joinToString(", ") { Labels.region(it) },
                    ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TgButton(
                text = stringResource(R.string.postworkout_pain_none),
                onClick = { onUpdate { d -> d.copy(pain = d.pain + required.associate { it.key() to 0 }) } },
                variant = TgButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth().testTag(POSTWORKOUT_PAIN_NONE_TAG),
            )
            required.forEach { PainQuestion(it, draft, onUpdate) }
        }
        if (optional.isNotEmpty()) {
            TgSwitch(
                checked = draft.painOn,
                onCheckedChange = { value -> onUpdate { it.copy(painOn = value) } },
                label = stringResource(R.string.postworkout_pain_switch),
                description = stringResource(R.string.postworkout_pain_switch_desc),
                modifier = Modifier.testTag(POSTWORKOUT_PAIN_SWITCH_TAG),
            )
            if (draft.painOn) optional.forEach { PainQuestion(it, draft, onUpdate) }
        }
        if (elbowPainShown(setup, draft)) ElbowSide(draft, onUpdate)
    }
}

/** Strana lakta se pita tek kad je za lakat upisan bol veći od nule (jedan dodatni tap, samo kad treba). */
private fun elbowPainShown(
    setup: PostWorkoutSetup,
    draft: PostWorkoutDraft,
): Boolean =
    setup.pain
        .filter { it.region == BodyRegion.ELBOW && (it.required || draft.painOn) }
        .any { (draft.pain[it.key()] ?: 0) > 0 }

@Composable
private fun PainQuestion(
    spec: PainSpec,
    draft: PostWorkoutDraft,
    onUpdate: DraftUpdate,
) {
    ScaleQuestion(
        title = painLabel(spec),
        selected = draft.pain[spec.key()],
        range = TgScales.ZeroToTen,
        tag = postWorkoutPainTag(spec.region, spec.location),
        onSelect = { value -> onUpdate { it.copy(pain = it.pain + (spec.key() to value)) } },
        lowLabel = stringResource(R.string.checkin_pain_low),
        highLabel = stringResource(R.string.checkin_pain_high),
    )
}

@Composable
private fun ElbowSide(
    draft: PostWorkoutDraft,
    onUpdate: DraftUpdate,
) {
    Text(text = stringResource(R.string.postworkout_side_title), style = MaterialTheme.typography.bodyLarge)
    listOf(
        Side.LEVI to R.string.postworkout_side_left,
        Side.DESNI to R.string.postworkout_side_right,
        Side.OBE to R.string.postworkout_side_both,
    ).forEach { (side, label) ->
        TgButton(
            text = stringResource(label),
            onClick = { onUpdate { it.copy(side = side) } },
            variant = if (draft.side == side) TgButtonVariant.Default else TgButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth().testTag(postWorkoutSideTag(side)),
        )
    }
}

@Composable
private fun DurationCard(
    setup: PostWorkoutSetup,
    draft: PostWorkoutDraft,
    onUpdate: DraftUpdate,
) {
    TgCard {
        SectionTitle(stringResource(R.string.postworkout_section_duration))
        Text(
            text = stringResource(R.string.postworkout_duration_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(modifier = Modifier.testTag(POSTWORKOUT_DURATION_TAG)) {
            TgNumberStepper(
                value = draft.shownDuration(setup),
                onValueChange = { value -> onUpdate { it.copy(duration = value) } },
                label = stringResource(R.string.postworkout_duration_label),
                range = DURATION_RANGE,
                step = DURATION_STEP,
            )
        }
    }
}
