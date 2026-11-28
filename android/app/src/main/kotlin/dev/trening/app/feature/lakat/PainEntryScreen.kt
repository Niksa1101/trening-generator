package dev.trening.app.feature.lakat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.format.DateFormat
import dev.trening.app.format.DateStyle
import dev.trening.app.format.Labels
import dev.trening.data.repo.ElbowChangeKind
import dev.trening.data.repo.PainCellKey
import dev.trening.data.repo.PainNotAllowed
import dev.trening.data.repo.ReportOutcome
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgEmptyState
import dev.trening.designsystem.component.TgScaleSelector
import dev.trening.designsystem.component.TgScales
import dev.trening.designsystem.component.TgTextField
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.RomStatus

const val LAKAT_PAIN_SCREEN_TAG = "lakat_pain_screen"
const val LAKAT_PAIN_CLOSE_TAG = "lakat_pain_close"
const val LAKAT_PAIN_SAVE_TAG = "lakat_pain_save"
const val LAKAT_PAIN_SAVED_TAG = "lakat_pain_saved"
const val LAKAT_PAIN_DONE_TAG = "lakat_pain_done"
const val LAKAT_PAIN_MISSING_TAG = "lakat_pain_missing"
const val LAKAT_PAIN_NOT_ALLOWED_TAG = "lakat_pain_not_allowed"
const val LAKAT_PAIN_REGRESSED_TAG = "lakat_pain_regressed"
const val LAKAT_PAIN_PROPOSED_TAG = "lakat_pain_proposed"
const val LAKAT_PAIN_LOSS_WARNING_TAG = "lakat_pain_loss_warning"
const val LAKAT_PAIN_STOP_TAG = "lakat_pain_stop"
const val LAKAT_PAIN_STOP_GUIDE_TAG = "lakat_pain_stop_guide"

fun lakatPainCellTag(cell: PainCellKey): String = "lakat_pain_${cell.side.code}_${cell.location.code}"

fun lakatPainFunctionTag(value: FunctionLoss): String = "lakat_pain_function_${value.code}"

fun lakatPainRomTag(value: RomStatus): String = "lakat_pain_rom_${value.code}"

/** Unos bola posle treninga (`tokom`) ili ujutru (`sutradan`) za trening na datumu rute (T080, F7.7). */
@Composable
internal fun PainEntryScreen(
    route: LakatBol,
    dependencies: LakatDependencies,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onReport: () -> Unit = {},
    viewModel: PainEntryViewModel =
        viewModel(key = "lakat_bol:${route.dayDate}:${route.moment}") {
            PainEntryViewModel(dependencies.lakatActions(), route.localDate, route.painMoment)
        },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    PainEntryView(
        route = route,
        state = state,
        handlers =
            PainHandlers(
                onClose = onBack,
                onUpdate = viewModel::update,
                onSave = viewModel::save,
                onRetry = viewModel::load,
                onReport = onReport,
            ),
        modifier = modifier,
    )
}

internal class PainHandlers(
    val onClose: () -> Unit = {},
    val onUpdate: ((PainDraft) -> PainDraft) -> Unit = {},
    val onSave: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onReport: () -> Unit = {},
)

@Composable
internal fun PainEntryView(
    route: LakatBol,
    state: PainState,
    handlers: PainHandlers,
    modifier: Modifier = Modifier,
) {
    val morning = route.painMoment == PainMoment.SUTRADAN
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .safeDrawingPadding()
                .testTag(LAKAT_PAIN_SCREEN_TAG),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = TgTheme.spacing.gutter, end = TgTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        ) {
            Text(
                text =
                    stringResource(
                        if (morning) R.string.lakat_pain_title_morning else R.string.lakat_pain_title_during,
                    ),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            TgButton(
                text = stringResource(R.string.lakat_close),
                onClick = handlers.onClose,
                variant = TgButtonVariant.Ghost,
                modifier = Modifier.testTag(LAKAT_PAIN_CLOSE_TAG),
            )
        }
        when (state) {
            PainState.Loading ->
                Text(
                    text = stringResource(R.string.lakat_loading),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(TgTheme.spacing.gutter),
                )
            PainState.Failed ->
                TgEmptyState(
                    title = stringResource(R.string.lakat_error_title),
                    description = stringResource(R.string.lakat_error_body),
                    action = {
                        TgButton(
                            text = stringResource(R.string.lakat_retry),
                            onClick = handlers.onRetry,
                            size = TgButtonSize.Large,
                        )
                    },
                )
            is PainState.Form -> PainForm(route, state, handlers)
            is PainState.Saved -> PainSaved(state, handlers)
        }
    }
}

@Composable
private fun PainFrame(
    bottom: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = TgTheme.spacing.gutter, vertical = TgTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
        ) {
            content()
        }
        Column(
            modifier = Modifier.padding(horizontal = TgTheme.spacing.gutter, vertical = TgTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        ) {
            bottom()
        }
    }
}

@Composable
private fun PainForm(
    route: LakatBol,
    state: PainState.Form,
    handlers: PainHandlers,
) {
    val draft = state.draft
    val blocked = state.setup.notAllowed
    val stopsWork = state.setup.lossStopsWork && draft.functionLoss == FunctionLoss.SIGNIFICANT
    PainFrame(
        bottom = {
            if (blocked == null && !draft.complete) {
                Text(
                    text = stringResource(R.string.lakat_pain_missing),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag(LAKAT_PAIN_MISSING_TAG),
                )
            }
            if (state.failed) {
                TgAlert(
                    title =
                        stringResource(
                            if (stopsWork) R.string.lakat_pain_failed_stop else R.string.lakat_pain_failed,
                        ),
                    variant = TgAlertVariant.Warning,
                )
            }
            TgButton(
                text = stringResource(R.string.lakat_pain_save),
                onClick = handlers.onSave,
                size = TgButtonSize.Large,
                enabled = blocked == null && draft.complete && !state.saving,
                modifier = Modifier.fillMaxWidth().testTag(LAKAT_PAIN_SAVE_TAG),
            )
        },
    ) {
        TgAlert(
            title = stringResource(R.string.lakat_disclaimer_title),
            description = stringResource(R.string.lakat_disclaimer_body),
            variant = TgAlertVariant.Warning,
            modifier = Modifier.testTag(LAKAT_DISCLAIMER_TAG),
            action = {
                TgButton(
                    text = stringResource(R.string.lakat_report),
                    onClick = handlers.onReport,
                    variant = TgButtonVariant.Outline,
                    modifier = Modifier.testTag(LAKAT_REPORT_TAG),
                )
            },
        )
        if (blocked != null) {
            TgAlert(
                title = stringResource(notAllowedText(blocked)),
                variant = TgAlertVariant.Warning,
                modifier = Modifier.testTag(LAKAT_PAIN_NOT_ALLOWED_TAG),
            )
            return@PainFrame
        }
        val date = DateFormat.format(route.localDate, DateStyle.WEEKDAY)
        BodyText(
            stringResource(
                if (route.painMoment == PainMoment.SUTRADAN) {
                    R.string.lakat_pain_intro_morning
                } else {
                    R.string.lakat_pain_intro_during
                },
                date,
            ),
        )
        val levels = painLevelLabels()
        PainCellKey.ALL.forEach { cell ->
            Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
                Text(
                    text = stringResource(LakatText.cell(cell)),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.semantics { heading() },
                )
                TgScaleSelector(
                    range = TgScales.ZeroToTen,
                    selected = draft.scores[cell],
                    onSelect = { score -> handlers.onUpdate { it.copy(scores = it.scores + (cell to score)) } },
                    valueLabels = levels,
                    lowLabel = stringResource(R.string.lakat_pain_low),
                    highLabel = stringResource(R.string.lakat_pain_high),
                    modifier = Modifier.testTag(lakatPainCellTag(cell)),
                )
            }
        }
        Text(text = stringResource(R.string.lakat_pain_more), style = MaterialTheme.typography.titleSmall)
        ChoiceGroup(
            title = stringResource(R.string.lakat_pain_function),
            options =
                FunctionLoss.entries.map {
                    Choice(
                        stringResource(LakatText.function(it)),
                        lakatPainFunctionTag(it),
                        it == draft.functionLoss,
                    ) {
                        handlers.onUpdate { d ->
                            d.copy(
                                functionLoss =
                                    it.takeUnless {
                                        d.functionLoss ==
                                            it
                                    },
                            )
                        }
                    }
                },
        )
        if (stopsWork) {
            TgAlert(
                title = stringResource(R.string.lakat_pain_loss_warning_title),
                description = stringResource(R.string.lakat_pain_loss_warning_body),
                variant = TgAlertVariant.Warning,
                modifier = Modifier.testTag(LAKAT_PAIN_LOSS_WARNING_TAG),
            )
        }
        ChoiceGroup(
            title = stringResource(R.string.lakat_pain_rom),
            options =
                RomStatus.entries.map {
                    Choice(
                        stringResource(LakatText.rom(it)),
                        lakatPainRomTag(it),
                        it == draft.rom,
                    ) { handlers.onUpdate { d -> d.copy(rom = it.takeUnless { d.rom == it }) } }
                },
        )
        if (state.setup.exercises.isNotEmpty()) {
            val none =
                Choice(
                    stringResource(R.string.lakat_pain_exercise_none),
                    "lakat_pain_exercise_none",
                    draft.exercise == null,
                ) {
                    handlers.onUpdate { it.copy(exercise = null) }
                }
            ChoiceGroup(
                title = stringResource(R.string.lakat_pain_exercise),
                options =
                    listOf(none) +
                        state.setup.exercises.map { code ->
                            Choice(Labels.exercise(code), "lakat_pain_exercise_${code.code}", draft.exercise == code) {
                                handlers.onUpdate { it.copy(exercise = code) }
                            }
                        },
            )
        }
        TgTextField(
            value = draft.note,
            onValueChange = { text -> handlers.onUpdate { it.copy(note = text.take(MAX_NOTE)) } },
            label = stringResource(R.string.lakat_pain_note),
            singleLine = false,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private class Choice(
    val label: String,
    val tag: String,
    val selected: Boolean,
    val onClick: () -> Unit,
)

/** Izbor jednim tapom; dugmad su jedno ispod drugog, pa rade i na `fontScale` 2.0 i 360dp. */
@Composable
private fun ChoiceGroup(
    title: String,
    options: List<Choice>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.semantics { heading() })
        options.forEach { option ->
            TgButton(
                text = option.label,
                onClick = option.onClick,
                variant = if (option.selected) TgButtonVariant.Default else TgButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth().testTag(option.tag),
            )
        }
    }
}

@Composable
private fun painLevelLabels(): Map<Int, String> {
    val low = stringResource(R.string.lakat_pain_level_low)
    val mid = stringResource(R.string.lakat_pain_level_mid)
    val high = stringResource(R.string.lakat_pain_level_high)
    return (0..MAX_SCORE).associateWith { score ->
        when {
            score <= OK_MAX -> low
            score <= REPEAT_MAX -> mid
            else -> high
        }
    }
}

@Composable
private fun PainSaved(
    state: PainState.Saved,
    handlers: PainHandlers,
) {
    PainFrame(
        bottom = {
            TgButton(
                text = stringResource(R.string.lakat_pain_done),
                onClick = handlers.onClose,
                size = TgButtonSize.Large,
                modifier = Modifier.fillMaxWidth().testTag(LAKAT_PAIN_DONE_TAG),
            )
        },
    ) {
        TgAlert(
            title = stringResource(R.string.lakat_pain_saved_title),
            modifier = Modifier.testTag(LAKAT_PAIN_SAVED_TAG),
        )
        state.safetyStop?.let { SafetyStopAlert(it, handlers.onReport) }
        val evaluation = state.evaluation
        if (evaluation.regressed.isNotEmpty()) {
            TgAlert(
                title = stringResource(R.string.lakat_pain_regressed),
                variant = TgAlertVariant.Warning,
                modifier = Modifier.testTag(LAKAT_PAIN_REGRESSED_TAG),
            )
        }
        if (evaluation.proposed.isNotEmpty()) {
            TgAlert(
                title = stringResource(R.string.lakat_pain_proposed),
                modifier = Modifier.testTag(LAKAT_PAIN_PROPOSED_TAG),
            )
        }
        if (evaluation.failed) BodyText(stringResource(R.string.lakat_pain_eval_failed))
    }
}

/** Stop zbog gubitka funkcije (D229): šta se desilo i put do uputstva na "Prijavi problem". */
@Composable
private fun SafetyStopAlert(
    stop: ReportOutcome,
    onGuide: () -> Unit,
) {
    val lines =
        buildList {
            if (stop.repeated) {
                add(stringResource(R.string.lakat_pain_stop_repeated))
            } else {
                if (stop.sessionClosed) add(stringResource(R.string.lakat_pain_stop_closed))
                if (stop.todaySkipped) add(stringResource(R.string.lakat_pain_stop_skipped))
                if (stop.elbow?.kind == ElbowChangeKind.TIGHTENED) {
                    add(stringResource(R.string.lakat_pain_stop_tightened))
                }
            }
            add(stringResource(R.string.lakat_pain_stop_body))
        }
    TgAlert(
        title = stringResource(R.string.lakat_pain_stop_title),
        description = lines.joinToString(" "),
        variant = TgAlertVariant.Destructive,
        modifier = Modifier.testTag(LAKAT_PAIN_STOP_TAG),
        action = {
            TgButton(
                text = stringResource(R.string.lakat_pain_stop_guide),
                onClick = onGuide,
                variant = TgButtonVariant.Outline,
                modifier = Modifier.testTag(LAKAT_PAIN_STOP_GUIDE_TAG),
            )
        },
    )
}

private fun notAllowedText(reason: PainNotAllowed): Int =
    when (reason) {
        PainNotAllowed.NO_ELBOW_MODE -> R.string.lakat_pain_not_allowed_off
        PainNotAllowed.MORNING_TOO_EARLY -> R.string.lakat_pain_not_allowed_early
        PainNotAllowed.OUT_OF_RANGE, PainNotAllowed.WRONG_MOMENT -> R.string.lakat_pain_not_allowed_range
    }

private const val MAX_NOTE = 1000
private const val MAX_SCORE = 10
private const val OK_MAX = 3
private const val REPEAT_MAX = 5
