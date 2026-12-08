package dev.trening.app.feature.evaluacija

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import dev.trening.app.R
import dev.trening.app.domain.plan.GenerateCyclePlanUseCase
import dev.trening.app.feature.wizard.StartDate
import dev.trening.app.feature.wizard.StartDateCheck
import dev.trening.app.format.DateFormat
import dev.trening.app.format.DateStyle
import dev.trening.app.format.Labels
import dev.trening.app.ui.isCompactScreen
import dev.trening.data.repo.AbortContinuationPreview
import dev.trening.data.repo.CycleEvaluation
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgBottomAction
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgScreenHeader
import dev.trening.designsystem.component.TgSectionTitle
import dev.trening.designsystem.component.TgTextField
import dev.trening.designsystem.theme.TgTheme
import kotlinx.coroutines.launch

internal const val ABORT_EVALUATION_TAG = "abort_evaluation"

@Suppress("LongMethod")
@Composable
internal fun AbortEvaluationRoute(
    evaluation: CycleEvaluation,
    dependencies: EvaluacijaDependencies,
    onBack: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val session = dependencies.session
    val clock = dependencies.app.clock
    val repository = remember(session) { session.abortContinuationRepository }
    val generate = remember(session, clock) { GenerateCyclePlanUseCase(session, clock) }
    val today = clock.today()
    val canContinue = evaluation.plannedNext != null
    var choseEnd by rememberSaveable(evaluation.cycle.id) { mutableStateOf(false) }
    var input by rememberSaveable(evaluation.cycle.id) { mutableStateOf<String?>(null) }
    var preview by remember(evaluation) { mutableStateOf<AbortContinuationPreview?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val check = input?.let { StartDate.check(it, today) }
    val selected = (check as? StartDateCheck.Valid)?.date
    val finishing = choseEnd || !canContinue

    LaunchedEffect(evaluation, input, today, finishing) {
        if (finishing || (input != null && selected == null)) {
            preview = null
        } else {
            val read = attemptOrNull { preview = repository.preview(evaluation, selected, today, clock.zone()) }
            if (read == null) {
                preview = null
                failed = true
            }
        }
    }
    val confirmed = preview?.takeIf { (input == null || selected == it.start) && it.start >= it.earliestStart }

    // Na velikom fontu sporedne akcije idu na kraj skrola, da zakačena zona ne pojede ekran.
    val compact = isCompactScreen()
    val secondary: @Composable () -> Unit = {
        if (canContinue) {
            TgButton(
                text = stringResource(R.string.abort_evaluation_edit),
                variant = TgButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
                onClick = { choseEnd = !choseEnd },
            )
        }
        TgButton(
            text = stringResource(R.string.common_back),
            variant = TgButtonVariant.Ghost,
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
            onClick = onBack,
        )
    }

    Column(modifier = modifier.fillMaxSize().testTag(ABORT_EVALUATION_TAG)) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = TgTheme.spacing.gutter, vertical = TgTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
        ) {
            TgScreenHeader(stringResource(R.string.abort_evaluation_title))
            evaluation.cycle.endDate?.let { end ->
                Text(stringResource(R.string.abort_evaluation_date, DateFormat.format(end, DateStyle.LONG)))
            }
            if (finishing) {
                Text(stringResource(R.string.abort_evaluation_end_reason))
            } else {
                val next = checkNotNull(evaluation.plannedNext)
                Text(stringResource(R.string.abort_evaluation_next_reason, Labels.goal(next.goal)))
                AbortDateField(input, preview, check, onEdit = { input = it })
            }
            if (failed) {
                TgAlert(title = stringResource(R.string.abort_evaluation_changed), variant = TgAlertVariant.Destructive)
            }
            AbortSessionList(evaluation)
            if (compact) secondary()
        }
        TgBottomAction {
            TgButton(
                text =
                    stringResource(
                        if (finishing) R.string.abort_evaluation_end else R.string.abort_evaluation_continue,
                    ),
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy && (finishing || confirmed != null),
                size = TgButtonSize.Large,
                onClick = {
                    if (!busy) {
                        busy = true
                        failed = false
                        scope.launch {
                            try {
                                val applied =
                                    attemptOrNull {
                                        if (finishing) {
                                            repository.finishMacrocycle(evaluation, clock.now(), clock.today())
                                        } else {
                                            repository.startNext(
                                                evaluation,
                                                checkNotNull(confirmed),
                                                clock.now(),
                                                clock.today(),
                                                clock.zone(),
                                                generate::invoke,
                                            )
                                        }
                                    } == true
                                if (applied) onDone() else failed = true
                            } finally {
                                busy = false
                            }
                        }
                    }
                },
            )
            if (!compact) secondary()
        }
    }
}

@Composable
private fun AbortSessionList(evaluation: CycleEvaluation) {
    val sessions = evaluation.completedSessionDates
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        TgSectionTitle(stringResource(R.string.abort_evaluation_sessions, sessions.size))
        for (date in sessions) {
            Text(DateFormat.format(date, DateStyle.LONG), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun AbortDateField(
    input: String?,
    preview: AbortContinuationPreview?,
    check: StartDateCheck?,
    onEdit: (String) -> Unit,
) {
    val error =
        when (check) {
            StartDateCheck.Malformed -> stringResource(R.string.wizard_start_malformed)
            StartDateCheck.InPast -> stringResource(R.string.wizard_start_past)
            StartDateCheck.TooFar -> stringResource(R.string.wizard_start_far)
            else ->
                preview?.takeIf { it.start < it.earliestStart }?.let {
                    stringResource(
                        R.string.abort_evaluation_earliest,
                        DateFormat.format(it.earliestStart, DateStyle.LONG),
                    )
                }
        }
    val support =
        preview?.let {
            val res =
                if (it.reusedBatteryId ==
                    null
                ) {
                    R.string.abort_evaluation_fresh
                } else {
                    R.string.abort_evaluation_reused
                }
            stringResource(res)
        }
    TgTextField(
        value = input ?: preview?.start?.let(StartDate::formatInput).orEmpty(),
        onValueChange = { onEdit(it.take(12)) },
        label = stringResource(R.string.abort_evaluation_start),
        placeholder = stringResource(R.string.wizard_target_date_hint),
        supportingText = support,
        errorText = error,
        modifier = Modifier.fillMaxWidth(),
    )
}
