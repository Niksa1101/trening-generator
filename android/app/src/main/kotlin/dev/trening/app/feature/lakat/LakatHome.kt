package dev.trening.app.feature.lakat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.feature.revision.RevisionDependencies
import dev.trening.app.feature.revision.RevisionSheetHost
import dev.trening.app.format.DateFormat
import dev.trening.app.format.DateStyle
import dev.trening.app.format.ElbowLabels
import dev.trening.app.format.ElbowPhaseText
import dev.trening.app.format.PhaseProposalText
import dev.trening.data.repo.ElbowEpisode
import dev.trening.data.repo.ElbowOverview
import dev.trening.data.repo.OpenPhaseProposal
import dev.trening.data.repo.PendingPainLog
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgCardHeader
import dev.trening.designsystem.component.TgConfirmDialog
import dev.trening.designsystem.component.TgEmptyState
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseDecisionKind
import java.time.LocalDate
import java.time.temporal.ChronoUnit

const val LAKAT_SCREEN_TAG = "lakat_screen"
const val LAKAT_BACK_TAG = "lakat_back"
const val LAKAT_DISCLAIMER_TAG = "lakat_disclaimer"
const val LAKAT_OFF_TAG = "lakat_off"
const val LAKAT_REPORT_TAG = "lakat_report"
const val LAKAT_PHASES_TAG = "lakat_phases"
const val LAKAT_HISTORY_TAG = "lakat_history"
const val LAKAT_MISSING_TAG = "lakat_missing"
const val LAKAT_EXIT_TAG = "lakat_exit"
const val LAKAT_EXIT_ACTION_TAG = "lakat_exit_action"
const val LAKAT_MESSAGE_TAG = "lakat_message"

fun lakatPendingTag(moment: PainMoment): String = "lakat_pending_${moment.code}"

fun lakatProposalTag(id: Long): String = "lakat_proposal_$id"

fun lakatProposalConfirmTag(id: Long): String = "lakat_proposal_confirm_$id"

fun lakatProposalRejectTag(id: Long): String = "lakat_proposal_reject_$id"

/** Ekran Lakat (T080, PRD F7.1, F7.7-F7.11, §1.4). */
@Composable
internal fun LakatHomeScreen(
    dependencies: LakatDependencies,
    title: String,
    onBack: () -> Unit,
    onPain: (LocalDate, PainMoment) -> Unit,
    onReport: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LakatViewModel = viewModel(key = "lakat") { LakatViewModel(dependencies.lakatActions()) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    var sheet by rememberSaveable { mutableStateOf<Long?>(null) }
    val revision = remember(dependencies) { RevisionDependencies(dependencies.app, dependencies.session) }
    LakatView(
        state = state,
        title = title,
        handlers =
            LakatHandlers(
                onBack = onBack,
                onPain = onPain,
                onReport = onReport,
                onReview = { sheet = it },
                onConfirm = viewModel::confirm,
                onReject = viewModel::reject,
                onTurnOff = viewModel::turnOff,
                onRetry = { viewModel.load() },
            ),
        modifier = modifier,
    )
    sheet?.let { id ->
        RevisionSheetHost(
            dependencies = revision,
            planVersionId = id,
            onDismiss = { sheet = null },
            onDecide = {
                sheet = null
                viewModel.load()
            },
        )
    }
}

internal class LakatHandlers(
    val onBack: () -> Unit = {},
    val onPain: (LocalDate, PainMoment) -> Unit = { _, _ -> },
    val onReport: () -> Unit = {},
    val onReview: (Long) -> Unit = {},
    val onConfirm: (OpenPhaseProposal) -> Unit = {},
    val onReject: (OpenPhaseProposal) -> Unit = {},
    val onTurnOff: () -> Unit = {},
    val onRetry: () -> Unit = {},
)

@Composable
internal fun LakatView(
    state: LakatState,
    title: String,
    handlers: LakatHandlers,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .testTag(LAKAT_SCREEN_TAG),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = TgTheme.spacing.sm, end = TgTheme.spacing.gutter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        ) {
            TgButton(
                text = stringResource(R.string.lakat_back),
                onClick = handlers.onBack,
                variant = TgButtonVariant.Ghost,
                modifier = Modifier.testTag(LAKAT_BACK_TAG),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
        }
        when (state) {
            LakatState.Loading ->
                Text(
                    text = stringResource(R.string.lakat_loading),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(TgTheme.spacing.gutter),
                )
            LakatState.Failed ->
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
            is LakatState.Ready -> LakatContent(state, handlers)
        }
    }
}

@Composable
private fun LakatContent(
    state: LakatState.Ready,
    handlers: LakatHandlers,
) {
    val overview = state.overview
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TgTheme.spacing.gutter, vertical = TgTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        state.message?.let { LakatMessageAlert(it) }
        val episode = overview.episode
        if (episode == null) {
            TgCard(modifier = Modifier.testTag(LAKAT_OFF_TAG)) {
                TgCardHeader(
                    title = stringResource(R.string.lakat_off_title),
                    description = stringResource(R.string.lakat_off_body),
                )
                TgButton(
                    text = stringResource(R.string.lakat_report),
                    onClick = handlers.onReport,
                    size = TgButtonSize.Large,
                    modifier = Modifier.fillMaxWidth().testTag(LAKAT_REPORT_TAG),
                )
            }
        } else {
            overview.pending.forEachIndexed { index, pending -> PendingCard(pending, primary = index == 0, handlers) }
            PhasesCard(episode, overview.today)
            overview.proposals.forEach {
                ProposalCard(
                    it,
                    overview.today,
                    overview.blockingPlanVersionId,
                    state.busy,
                    handlers,
                )
            }
            MissingCard(overview)
            HistoryCard(overview)
            ExitCard(overview, state.busy, handlers)
        }
        Disclaimer()
    }
}

@Composable
internal fun Disclaimer() {
    TgAlert(
        title = stringResource(R.string.lakat_disclaimer_title),
        description = stringResource(R.string.lakat_disclaimer_body),
        variant = TgAlertVariant.Warning,
        modifier = Modifier.testTag(LAKAT_DISCLAIMER_TAG),
    )
}

@Composable
private fun LakatMessageAlert(message: LakatMessage) {
    val text =
        when (message) {
            LakatMessage.STALE -> R.string.lakat_proposal_stale
            LakatMessage.FAILED -> R.string.lakat_proposal_failed
            LakatMessage.TURNED_OFF -> R.string.lakat_exit_done
        }
    TgAlert(
        title = stringResource(text),
        variant = if (message == LakatMessage.FAILED) TgAlertVariant.Warning else TgAlertVariant.Default,
        modifier = Modifier.testTag(LAKAT_MESSAGE_TAG),
    )
}

@Composable
private fun PendingCard(
    pending: PendingPainLog,
    primary: Boolean,
    handlers: LakatHandlers,
) {
    val morning = pending.moment == PainMoment.SUTRADAN
    val date = DateFormat.format(pending.date, DateStyle.WEEKDAY)
    TgCard(modifier = Modifier.testTag(lakatPendingTag(pending.moment))) {
        TgCardHeader(
            title =
                stringResource(
                    if (morning) R.string.lakat_pending_morning_title else R.string.lakat_pending_during_title,
                ),
            description =
                stringResource(
                    if (morning) R.string.lakat_pending_morning_body else R.string.lakat_pending_during_body,
                    date,
                ),
        )
        TgButton(
            text =
                stringResource(
                    if (morning) R.string.lakat_pending_morning_action else R.string.lakat_pending_during_action,
                ),
            onClick = { handlers.onPain(pending.date, pending.moment) },
            size = if (primary) TgButtonSize.Large else TgButtonSize.Default,
            variant = if (primary) TgButtonVariant.Default else TgButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PhasesCard(
    episode: ElbowEpisode,
    today: LocalDate,
) {
    val lWeek = weekIn(episode.elbowSince, today)
    val pWeek = weekIn(episode.dipsSince, today)
    val elbow = ElbowPhaseText.elbow(episode.elbow, lWeek)
    val dips = ElbowPhaseText.dips(episode.dips, pWeek)
    TgCard(modifier = Modifier.testTag(LAKAT_PHASES_TAG)) {
        TgCardHeader(title = stringResource(R.string.lakat_phases_title))
        when (episode.status) {
            InjuryStatus.PAUSED -> BodyText(stringResource(R.string.lakat_status_paused))
            InjuryStatus.ASSESSMENT_REQUIRED -> BodyText(stringResource(R.string.lakat_status_assessment))
            else -> Unit
        }
        PhaseBlock(
            stringResource(R.string.lakat_phase_l, "${elbow.phase} (${elbow.title})"),
            episode.elbowSince,
            elbow.lines,
        )
        PhaseBlock(
            stringResource(R.string.lakat_phase_p, "${dips.phase} (${dips.title})"),
            episode.dipsSince,
            dips.lines,
        )
    }
}

@Composable
private fun PhaseBlock(
    title: String,
    since: LocalDate?,
    lines: List<String>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs)) {
        Text(text = title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        since?.let { BodyText(stringResource(R.string.lakat_phase_since, DateFormat.format(it, DateStyle.MEDIUM))) }
        Text(
            text = stringResource(R.string.lakat_restrictions_title),
            style = MaterialTheme.typography.labelLarge,
        )
        lines.forEach { BodyText("• $it") }
    }
}

@Composable
private fun ProposalCard(
    proposal: OpenPhaseProposal,
    today: LocalDate,
    blockingPlanVersionId: Long?,
    busy: Boolean,
    handlers: LakatHandlers,
) {
    val change =
        "${ElbowLabels.phaseKind(proposal.kind)}: ${ElbowLabels.phaseDecision(proposal.decision)} " +
            ElbowLabels.phaseChange(proposal.from ?: proposal.to, proposal.to)
    val reason = proposal.proposal?.let { PhaseProposalText.reason(it, today) } ?: proposal.explanation
    TgCard(modifier = Modifier.testTag(lakatProposalTag(proposal.id))) {
        TgCardHeader(title = stringResource(R.string.lakat_proposals_title), description = change)
        reason?.let { BodyText(it) }
        // Sačuvani dani se samo pooštravaju (D214), pa se to kaže pre potvrde.
        if (proposal.decision == PhaseDecisionKind.NAPRED) {
            BodyText(stringResource(R.string.lakat_proposal_forward_note))
        }
        val plan = proposal.planVersionId
        if (plan != null) {
            TgButton(
                text = stringResource(R.string.lakat_proposal_review),
                onClick = { handlers.onReview(plan) },
                size = TgButtonSize.Large,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().testTag(lakatProposalConfirmTag(proposal.id)),
            )
        } else {
            if (blockingPlanVersionId != null) {
                BodyText(stringResource(R.string.lakat_proposal_blocked))
                TgButton(
                    text = stringResource(R.string.lakat_proposal_review_other),
                    onClick = { handlers.onReview(blockingPlanVersionId) },
                    size = TgButtonSize.Large,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag(lakatProposalConfirmTag(proposal.id)),
                )
            } else {
                TgButton(
                    text = stringResource(R.string.lakat_proposal_confirm),
                    onClick = { handlers.onConfirm(proposal) },
                    size = TgButtonSize.Large,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag(lakatProposalConfirmTag(proposal.id)),
                )
            }
            TgButton(
                text = stringResource(R.string.lakat_proposal_reject),
                onClick = { handlers.onReject(proposal) },
                variant = TgButtonVariant.Outline,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().testTag(lakatProposalRejectTag(proposal.id)),
            )
        }
    }
}

@Composable
private fun MissingCard(overview: ElbowOverview) {
    if (overview.missing.isEmpty()) return
    TgCard(modifier = Modifier.testTag(LAKAT_MISSING_TAG)) {
        TgCardHeader(title = stringResource(R.string.lakat_missing_title))
        LakatText.missing(overview.missing).forEach { (res, date) ->
            BodyText("• " + stringResource(res, DateFormat.format(date, DateStyle.WEEKDAY)))
        }
    }
}

@Composable
private fun HistoryCard(overview: ElbowOverview) {
    TgCard(modifier = Modifier.testTag(LAKAT_HISTORY_TAG)) {
        TgCardHeader(title = stringResource(R.string.lakat_history_title))
        if (overview.history.isEmpty()) {
            BodyText(stringResource(R.string.lakat_history_empty))
        }
        overview.history.forEach { row ->
            val change =
                "${ElbowLabels.phaseDecision(row.decision)}, " +
                    ElbowLabels.phaseChange(row.from ?: row.to, row.to)
            BodyText(stringResource(R.string.lakat_history_row, DateFormat.format(row.date, DateStyle.MEDIUM), change))
        }
    }
}

@Composable
private fun ExitCard(
    overview: ElbowOverview,
    busy: Boolean,
    handlers: LakatHandlers,
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    TgCard(modifier = Modifier.testTag(LAKAT_EXIT_TAG)) {
        TgCardHeader(title = stringResource(R.string.lakat_exit_title))
        if (overview.canTurnOff) {
            BodyText(stringResource(R.string.lakat_exit_ready))
            TgButton(
                text = stringResource(R.string.lakat_exit_action),
                onClick = { confirming = true },
                variant = TgButtonVariant.Outline,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().testTag(LAKAT_EXIT_ACTION_TAG),
            )
        } else {
            BodyText(stringResource(R.string.lakat_exit_not_yet))
            LakatText.exitReasons(overview).forEach { BodyText("• " + stringResource(it)) }
        }
    }
    if (confirming) {
        TgConfirmDialog(
            title = stringResource(R.string.lakat_exit_confirm_title),
            message = stringResource(R.string.lakat_exit_confirm_body),
            confirmLabel = stringResource(R.string.lakat_exit_confirm),
            onConfirm = {
                confirming = false
                handlers.onTurnOff()
            },
            onDismiss = { confirming = false },
        )
    }
}

@Composable
internal fun BodyText(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
}

private fun weekIn(
    since: LocalDate?,
    today: LocalDate,
): Int = since?.let { (ChronoUnit.DAYS.between(it, today).coerceAtLeast(0) / DAYS_IN_WEEK).toInt() } ?: 0

private const val DAYS_IN_WEEK = 7
