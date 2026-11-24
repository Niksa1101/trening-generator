package dev.trening.app.feature.problem

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.domain.IdempotencyKeys
import dev.trening.app.format.DateFormat
import dev.trening.app.format.DateStyle
import dev.trening.data.repo.ElbowChangeKind
import dev.trening.data.repo.ProblemState
import dev.trening.data.repo.ReplanOutcome
import dev.trening.data.repo.ReportOutcome
import dev.trening.data.repo.SafetyEventView
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgConfirmDialog
import dev.trening.designsystem.component.TgEmptyState
import dev.trening.designsystem.component.TgSwitch
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.RomStatus
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.SafetySymptom
import java.time.LocalDate

const val PROBLEM_SCREEN_TAG = "problem_screen"
const val PROBLEM_BACK_TAG = "problem_back"
const val PROBLEM_EVENT_TAG = "problem_event"
const val PROBLEM_ACK_TAG = "problem_acknowledge"
const val PROBLEM_RESOLVE_TAG = "problem_resolve"
const val PROBLEM_STOP_TAG = "problem_stop"
const val PROBLEM_LIMIT_TAG = "problem_limit"
const val PROBLEM_DONE_TAG = "problem_done"

fun problemSymptomTag(symptom: SafetySymptom): String = "problem_symptom_${symptom.code}"

fun problemRegionTag(region: BodyRegion): String = "problem_region_${region.code}"

/**
 * "Prijavi problem" (T079, PRD F7.1, F17, F22.1): hard stop lista i "Imam bol / ograničenje". Dostupan jednim tapom sa
 * "Danas", Treninga i ekrana tajmera. Nema dugmeta koje zaobilazi stop (AT11); uputstvo ostaje dok se ne reši
 * (najranije sutradan).
 */
@Composable
internal fun ReportProblemScreen(
    dependencies: ProblemDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    viewModel: ProblemViewModel =
        viewModel(key = "problem") {
            ProblemViewModel(dependencies.actions, IdempotencyKeys(createSavedStateHandle()))
        },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ProblemView(
        state = state,
        title = title,
        handlers =
            ProblemHandlers(
                onBack = onBack,
                onRetry = viewModel::load,
                onToggle = viewModel::toggleSymptom,
                onRegion = { region -> viewModel.update { it.copy(region = region) } },
                onRom = { rom -> viewModel.update { it.copy(rom = rom) } },
                onFunction = { loss -> viewModel.update { it.copy(functionLoss = loss) } },
                onHardStop = viewModel::hardStop,
                onLimitation = viewModel::limitation,
                onAcknowledge = viewModel::acknowledge,
                onAskResolve = viewModel::askResolve,
                onResolve = viewModel::resolve,
                onDismissResolve = viewModel::dismissResolve,
            ),
        modifier = modifier,
    )
}

internal class ProblemHandlers(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onToggle: (SafetySymptom) -> Unit = {},
    val onRegion: (BodyRegion) -> Unit = {},
    val onRom: (RomStatus?) -> Unit = {},
    val onFunction: (FunctionLoss?) -> Unit = {},
    val onHardStop: () -> Unit = {},
    val onLimitation: () -> Unit = {},
    val onAcknowledge: (Long) -> Unit = {},
    val onAskResolve: (Long) -> Unit = {},
    val onResolve: () -> Unit = {},
    val onDismissResolve: () -> Unit = {},
)

@Composable
internal fun ProblemView(
    state: ProblemUiState,
    title: String,
    handlers: ProblemHandlers,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .safeDrawingPadding()
                .testTag(PROBLEM_SCREEN_TAG),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = TgTheme.spacing.gutter, end = TgTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            TgButton(
                text = stringResource(R.string.problem_back),
                onClick = handlers.onBack,
                variant = TgButtonVariant.Ghost,
                modifier = Modifier.testTag(PROBLEM_BACK_TAG),
            )
        }
        when (state) {
            ProblemUiState.Loading ->
                Text(
                    text = stringResource(R.string.problem_loading),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(TgTheme.spacing.gutter),
                )
            ProblemUiState.Failed ->
                TgEmptyState(
                    title = stringResource(R.string.problem_error_title),
                    description = stringResource(R.string.problem_error_body),
                    action = {
                        TgButton(
                            text = stringResource(R.string.problem_retry),
                            onClick = handlers.onRetry,
                            size = TgButtonSize.Large,
                        )
                    },
                )
            is ProblemUiState.Ready -> ReadyBody(state, handlers)
            is ProblemUiState.Done -> DoneBody(state, handlers)
        }
    }
}

@Composable
private fun Body(content: @Composable () -> Unit) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TgTheme.spacing.gutter, vertical = TgTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) { content() }
}

@Composable
private fun ReadyBody(
    state: ProblemUiState.Ready,
    handlers: ProblemHandlers,
) {
    Body {
        Events(state.state, handlers)
        if (state.failed) TgAlert(title = stringResource(R.string.problem_failed), variant = TgAlertVariant.Destructive)
        HardStopCard(state, handlers)
        LimitationCard(state, handlers)
        Disclaimer()
    }
    state.confirmResolve?.let {
        TgConfirmDialog(
            title = stringResource(R.string.problem_resolve_confirm_title),
            message = stringResource(R.string.problem_resolve_confirm_body),
            confirmLabel = stringResource(R.string.problem_resolve_confirm_action),
            onConfirm = handlers.onResolve,
            onDismiss = handlers.onDismissResolve,
        )
    }
}

/** Nerešeni hard stop-ovi: uputstvo, "Razumem" i (od sutra) "Simptomi su prošli". */
@Composable
private fun Events(
    state: ProblemState,
    handlers: ProblemHandlers,
) {
    for (event in state.unresolved) EventCard(event, handlers)
}

@Composable
private fun EventCard(
    event: SafetyEventView,
    handlers: ProblemHandlers,
) {
    TgCard(modifier = Modifier.testTag(PROBLEM_EVENT_TAG)) {
        TgAlert(
            title = stringResource(R.string.problem_active_title),
            description = stringResource(adviceText(event.action)),
            variant = TgAlertVariant.Destructive,
        )
        Text(
            text = stringResource(R.string.problem_active_date, DateFormat.format(event.localDate, DateStyle.LONG)),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text =
                stringResource(
                    R.string.problem_active_symptoms,
                    event.symptoms.map { stringResource(symptomText(it)) }.joinToString(", "),
                ),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (event.acknowledged) {
            Text(
                text = stringResource(R.string.problem_acknowledged),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            TgButton(
                text = stringResource(R.string.problem_acknowledge),
                onClick = { handlers.onAcknowledge(event.id) },
                modifier = Modifier.fillMaxWidth().testTag(PROBLEM_ACK_TAG),
            )
        }
        if (event.canResolve) {
            TgButton(
                text = stringResource(R.string.problem_resolve),
                onClick = { handlers.onAskResolve(event.id) },
                variant = TgButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth().testTag(PROBLEM_RESOLVE_TAG),
            )
        } else {
            Text(
                text = stringResource(R.string.problem_resolve_wait),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HardStopCard(
    state: ProblemUiState.Ready,
    handlers: ProblemHandlers,
) {
    val form = state.form
    TgCard {
        SectionTitle(R.string.problem_stop_title)
        Text(text = stringResource(R.string.problem_stop_body), style = MaterialTheme.typography.bodyMedium)
        for (symptom in SafetySymptom.entries) {
            TgSwitch(
                checked = symptom in form.symptoms,
                onCheckedChange = { handlers.onToggle(symptom) },
                label = stringResource(symptomText(symptom)),
                modifier = Modifier.testTag(problemSymptomTag(symptom)),
            )
        }
        if (form.needsRegion) {
            SectionTitle(R.string.problem_region_title)
            Choices(
                options = BodyRegion.entries.map { it to regionText(it) },
                selected = form.region,
                onSelect = handlers.onRegion,
                tag = ::problemRegionTag,
            )
        }
        if (form.symptoms.isEmpty()) {
            Text(
                text = stringResource(R.string.problem_stop_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TgButton(
            text = stringResource(R.string.problem_stop_action),
            onClick = handlers.onHardStop,
            enabled = form.symptoms.isNotEmpty() && !state.submitting,
            variant = TgButtonVariant.Destructive,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth().testTag(PROBLEM_STOP_TAG),
        )
    }
}

@Composable
private fun LimitationCard(
    state: ProblemUiState.Ready,
    handlers: ProblemHandlers,
) {
    val elbow = state.state.elbow
    TgCard {
        SectionTitle(R.string.problem_limit_title)
        Text(
            text =
                if (elbow == null) {
                    stringResource(R.string.problem_limit_body_off)
                } else {
                    stringResource(R.string.problem_limit_body_on, elbow.elbow.code, elbow.dips.code)
                },
            style = MaterialTheme.typography.bodyMedium,
        )
        SectionTitle(R.string.problem_rom_title)
        Choices(
            options =
                listOf(
                    RomStatus.FULL to R.string.problem_rom_full,
                    RomStatus.LIMITED to R.string.problem_rom_limited,
                    null to R.string.problem_unknown,
                ),
            selected = state.form.rom,
            onSelect = handlers.onRom,
            tag = { "problem_rom_${it?.code ?: "unknown"}" },
        )
        SectionTitle(R.string.problem_function_title)
        Choices(
            options =
                listOf(
                    FunctionLoss.NONE to R.string.problem_function_none,
                    FunctionLoss.MILD to R.string.problem_function_mild,
                    null to R.string.problem_unknown,
                ),
            selected = state.form.functionLoss,
            onSelect = handlers.onFunction,
            tag = { "problem_function_${it?.code ?: "unknown"}" },
        )
        Text(
            text = stringResource(R.string.problem_function_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TgButton(
            text = stringResource(if (elbow == null) R.string.problem_limit_on else R.string.problem_limit_tighten),
            onClick = handlers.onLimitation,
            enabled = !state.submitting,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth().testTag(PROBLEM_LIMIT_TAG),
        )
    }
}

/** Jedan izbor iz liste: ceo red je meta od 48dp, stanje se čita i bez boje (TalkBack "izabrano"). */
@Composable
private fun <T> Choices(
    options: List<Pair<T, Int>>,
    selected: T,
    onSelect: (T) -> Unit,
    tag: (T) -> String,
) {
    val on = stringResource(R.string.problem_selected)
    val off = stringResource(R.string.problem_not_selected)
    Column(modifier = Modifier.selectableGroup()) {
        for ((value, label) in options) {
            val isSelected = value == selected
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = TgTheme.spacing.touchTarget)
                        .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(value) })
                        .semantics { stateDescription = if (isSelected) on else off }
                        .testTag(tag(value)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
            ) {
                RadioButton(selected = isSelected, onClick = null)
                Text(text = stringResource(label), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun DoneBody(
    state: ProblemUiState.Done,
    handlers: ProblemHandlers,
) {
    Body {
        Events(state.state, handlers)
        TgCard(modifier = Modifier.testTag(PROBLEM_DONE_TAG)) {
            SectionTitle(R.string.problem_done_title)
            for (line in outcomeLines(state.outcome)) {
                Text(text = line, style = MaterialTheme.typography.bodyLarge)
            }
        }
        Disclaimer()
        TgButton(
            text = stringResource(R.string.problem_done_action),
            onClick = handlers.onBack,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun outcomeLines(outcome: ReportOutcome): List<String> {
    val lines = mutableListOf<String>()
    if (outcome.stoppedItems > 0) lines += stringResource(R.string.problem_done_stopped, outcome.stoppedItems)
    if (outcome.sessionClosed) lines += stringResource(R.string.problem_done_closed)
    if (outcome.todaySkipped) lines += stringResource(R.string.problem_done_skipped)
    outcome.elbow?.let { change ->
        when (change.kind) {
            ElbowChangeKind.ACTIVATED -> {
                lines += stringResource(R.string.problem_done_activated, change.elbow.code, change.dips.code)
                if (change.carriedOver) lines += stringResource(R.string.problem_done_carried)
            }
            ElbowChangeKind.TIGHTENED ->
                lines +=
                    stringResource(
                        R.string.problem_done_tightened,
                        change.fromElbow?.code.orEmpty(),
                        change.elbow.code,
                        change.fromDips?.code.orEmpty(),
                        change.dips.code,
                    )
            ElbowChangeKind.UNCHANGED -> lines += stringResource(R.string.problem_done_unchanged)
        }
        lines +=
            when (val replan = outcome.replan) {
                is ReplanOutcome.Revised ->
                    stringResource(
                        R.string.problem_done_replanned,
                        DateFormat.format(LocalDate.parse(replan.from), DateStyle.LONG),
                    )
                ReplanOutcome.NoPlan -> stringResource(R.string.problem_done_no_plan)
                ReplanOutcome.NothingToRevise, ReplanOutcome.NotNeeded -> stringResource(R.string.problem_done_nothing)
                ReplanOutcome.Pending -> stringResource(R.string.problem_done_pending)
            }
    }
    return lines
}

@Composable
private fun Disclaimer() {
    TgAlert(
        title = stringResource(R.string.problem_disclaimer_title),
        description = stringResource(R.string.problem_disclaimer_body),
        variant = TgAlertVariant.Warning,
    )
}

@Composable
private fun SectionTitle(
    @StringRes text: Int,
) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { heading() },
    )
}

@StringRes
internal fun adviceText(action: SafetyAction): Int =
    when (action) {
        SafetyAction.URGENT_CARE -> R.string.problem_advice_urgent
        SafetyAction.STOP_SESSION -> R.string.problem_advice_stop_session
        SafetyAction.STOP_AFFECTED -> R.string.problem_advice_stop_affected
        SafetyAction.SEEK_ASSESSMENT -> R.string.problem_advice_assessment
    }

@StringRes
internal fun symptomText(symptom: SafetySymptom): Int =
    when (symptom) {
        SafetySymptom.SHARP_PAIN -> R.string.problem_symptom_sharp_pain
        SafetySymptom.TINGLING -> R.string.problem_symptom_tingling
        SafetySymptom.NUMBNESS -> R.string.problem_symptom_numbness
        SafetySymptom.NEW_SWELLING -> R.string.problem_symptom_new_swelling
        SafetySymptom.SUDDEN_WEAKNESS -> R.string.problem_symptom_sudden_weakness
        SafetySymptom.PROGRESSIVE_PAIN -> R.string.problem_symptom_progressive_pain
        SafetySymptom.NIGHT_PAIN -> R.string.problem_symptom_night_pain
        SafetySymptom.CHEST_PAIN -> R.string.problem_symptom_chest_pain
        SafetySymptom.FAINTING -> R.string.problem_symptom_fainting
        SafetySymptom.SEVERE_DYSPNEA -> R.string.problem_symptom_severe_dyspnea
        SafetySymptom.PALPITATIONS -> R.string.problem_symptom_palpitations
        SafetySymptom.ACUTE_ILLNESS -> R.string.problem_symptom_acute_illness
    }

@StringRes
internal fun regionText(region: BodyRegion): Int =
    when (region) {
        BodyRegion.ELBOW -> R.string.problem_region_elbow
        BodyRegion.SHOULDER -> R.string.problem_region_shoulder
        BodyRegion.WRIST -> R.string.problem_region_wrist
        BodyRegion.KNEE -> R.string.problem_region_knee
        BodyRegion.LOWER_BACK -> R.string.problem_region_lower_back
        BodyRegion.OTHER -> R.string.problem_region_other
    }
