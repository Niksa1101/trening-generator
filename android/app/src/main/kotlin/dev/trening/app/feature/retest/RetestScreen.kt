package dev.trening.app.feature.retest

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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.trening.app.R
import dev.trening.app.format.DateFormat
import dev.trening.app.format.Labels
import dev.trening.app.format.ReasonText
import dev.trening.app.time.AppClock
import dev.trening.app.ui.FormSection
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.repo.RetestConfirmation
import dev.trening.data.repo.RetestPreparation
import dev.trening.data.repo.RetestRepository
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgCardTone
import dev.trening.designsystem.component.TgScreenHeader
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.RetestReadiness
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
internal fun RetestScreen(
    cycleId: Long,
    repository: RetestRepository,
    clock: AppClock,
    onBack: () -> Unit,
    onCheckIn: () -> Unit,
    onTestDay: (LocalDate, Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var state by remember(cycleId) { mutableStateOf<RetestPreparation?>(null) }
    var failed by remember(cycleId) { mutableStateOf(false) }
    var busy by remember(cycleId) { mutableStateOf(false) }

    fun refresh() {
        scope.launch {
            try {
                failed = false
                state = repository.prepare(cycleId, clock.today())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: RuntimeException) {
                failed = true
            }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh() }
    val opened = state as? RetestPreparation.Started
    val navigateToTest by rememberUpdatedState(onTestDay)
    LaunchedEffect(opened) {
        if (opened != null) {
            val today = clock.today()
            if (today >= opened.battery.startDate) {
                openBattery(opened.battery, today, navigateToTest)
            } else {
                state = RetestPreparation.Waiting(opened.battery.startDate)
            }
        }
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(TgTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        TgScreenHeader(stringResource(R.string.retest_title))
        if (failed) {
            TgAlert(
                title = stringResource(R.string.retest_unavailable),
                variant = TgAlertVariant.Warning,
            )
            PrimaryAction(stringResource(R.string.retest_retry), onClick = ::refresh)
        } else {
            when (val preparation = state) {
                null, is RetestPreparation.Started -> Text(stringResource(R.string.retest_loading))
                RetestPreparation.Unavailable -> Text(stringResource(R.string.retest_unavailable))
                RetestPreparation.CheckInRequired -> {
                    Text(stringResource(R.string.retest_check_in_body))
                    PrimaryAction(stringResource(R.string.retest_check_in_action), onClick = onCheckIn)
                }
                is RetestPreparation.Waiting ->
                    Text(stringResource(R.string.retest_waiting, DateFormat.format(preparation.until)))
                is RetestPreparation.Proposal ->
                    RetestProposal(
                        preparation,
                        busy,
                        onConfirm = {
                            if (!busy) {
                                busy = true
                                scope.launch {
                                    try {
                                        when (
                                            val outcome =
                                                repository.confirm(
                                                    preparation,
                                                    clock.today(),
                                                    clock.now(),
                                                )
                                        ) {
                                            RetestConfirmation.Stale -> refresh()
                                            is RetestConfirmation.Rescheduled ->
                                                state =
                                                    RetestPreparation.Waiting(outcome.startDate)
                                            is RetestConfirmation.Started ->
                                                state =
                                                    RetestPreparation.Started(outcome.battery)
                                        }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: RuntimeException) {
                                        failed = true
                                    } finally {
                                        busy = false
                                    }
                                }
                            }
                        },
                    )
            }
        }
        TgButton(
            text = stringResource(R.string.retest_back),
            onClick = onBack,
            enabled = !busy,
            variant = TgButtonVariant.Ghost,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun openBattery(
    battery: TestBatteryEntity,
    today: LocalDate,
    onTestDay: (LocalDate, Boolean) -> Unit,
) = onTestDay(minOf(today, battery.endDate), today >= battery.endDate)

@Composable
private fun RetestProposal(
    proposal: RetestPreparation.Proposal,
    busy: Boolean,
    onConfirm: () -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
    if (proposal.sessions.isNotEmpty()) {
        FormSection(stringResource(R.string.retest_sessions)) {
            for (session in proposal.sessions) {
                val label =
                    if (session.tolerated) R.string.retest_session_tolerated else R.string.retest_session_not_tolerated
                Text(stringResource(label, DateFormat.format(session.date)))
            }
        }
    }
    val outcome = proposal.outcome
    TgCard(modifier = Modifier.fillMaxWidth(), tone = TgCardTone.Highlight) {
        Text(
            text =
                stringResource(
                    when (outcome.decision) {
                        RetestReadiness.STANDARD -> R.string.retest_standard
                        RetestReadiness.SUBMAXIMAL -> R.string.retest_submaximal
                        RetestReadiness.PARTIAL -> R.string.retest_partial
                        RetestReadiness.DEFER -> R.string.retest_defer
                        RetestReadiness.BRIDGE -> R.string.retest_bridge
                    },
                ),
            style = MaterialTheme.typography.titleLarge,
        )
        if (proposal.previousStart == proposal.retestStart) {
            Text(stringResource(R.string.retest_start_date, DateFormat.format(proposal.retestStart)))
        } else {
            Text(
                stringResource(
                    R.string.retest_shift_preview,
                    DateFormat.format(proposal.previousStart),
                    DateFormat.format(proposal.retestStart),
                ),
            )
        }
        for (reason in outcome.missingConditions) Text(ReasonText.of(reason))
        if (outcome.recommendAssessment) Text(stringResource(R.string.retest_assessment))
        if (outcome.deferredTests.isNotEmpty()) {
            Text(stringResource(R.string.retest_deferred_tests, outcome.deferredTests.joinToString { Labels.test(it) }))
        }
    }
    val label =
        if (proposal.protocols.isEmpty()) R.string.retest_confirm_shift else R.string.retest_confirm_start
    PrimaryAction(stringResource(label), enabled = !busy, onClick = onConfirm)
}

@Composable
private fun PrimaryAction(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    TgButton(
        text = text,
        size = TgButtonSize.Large,
        enabled = enabled,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    )
}
