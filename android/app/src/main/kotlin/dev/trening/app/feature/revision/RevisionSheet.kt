package dev.trening.app.feature.revision

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.domain.revision.RevisionRecomputer
import dev.trening.data.revision.RevisionDiff
import dev.trening.data.revision.RevisionPreview
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgSheet
import dev.trening.designsystem.theme.TgTheme

const val REVISION_SHEET_TAG = "revision_sheet"
const val REVISION_REASON_TAG = "revision_reason"
const val REVISION_DIFF_TAG = "revision_diff"
const val REVISION_CONFIRM_TAG = "revision_confirm"
const val REVISION_REJECT_TAG = "revision_reject"
const val REVISION_STALE_TAG = "revision_stale"
const val REVISION_RECOMPUTE_TAG = "revision_recompute"
const val REVISION_DECIDED_TAG = "revision_decided"
const val REVISION_FAILED_TAG = "revision_failed"

/**
 * List "Potvrdi promenu" za otvoren predlog revizije plana (T059, F13.1, F16.3, F22.2): razlog, "pre → posle" i
 * **jedna** potvrda, bez drugog dijaloga. [onDismiss] se zove kad korisnik zatvori list (predlog tada ostaje
 * otvoren), [onDecide] kad je predlog potvrđen ili odbijen. [recomputer] je opcion: bez njega "Stanje se promenilo"
 * nema dugme za ponovno računanje (ekran koji je otvorio list ga pokreće sam).
 */
@Composable
internal fun RevisionSheetHost(
    dependencies: RevisionDependencies,
    planVersionId: Long,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    recomputer: RevisionRecomputer? = null,
    onDecide: (RevisionOutcome) -> Unit = {},
    viewModel: RevisionViewModel =
        viewModel(key = "revision:$planVersionId") {
            RevisionViewModel(planVersionId, dependencies.actions, recomputer)
        },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val currentOnDecide by rememberUpdatedState(onDecide)
    (state as? RevisionSheetState.Decided)?.let { decided ->
        LaunchedEffect(decided.outcome) { currentOnDecide(decided.outcome) }
    }
    RevisionSheet(
        state = state,
        onDismiss = onDismiss,
        onConfirm = viewModel::confirm,
        onReject = viewModel::reject,
        onRecompute = viewModel::recompute,
        modifier = modifier,
    )
}

@Composable
internal fun RevisionSheet(
    state: RevisionSheetState,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    onReject: () -> Unit,
    onRecompute: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TgSheet(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.revision_title),
        modifier = modifier.testTag(REVISION_SHEET_TAG),
    ) {
        when (state) {
            RevisionSheetState.Loading -> Text(stringResource(R.string.revision_loading))
            RevisionSheetState.Missing -> TgAlert(title = stringResource(R.string.revision_missing))
            is RevisionSheetState.Open -> OpenContent(state, onConfirm, onReject)
            is RevisionSheetState.Stale -> StaleContent(state, onRecompute)
            is RevisionSheetState.Decided -> DecidedContent(state)
        }
    }
}

@Composable
private fun OpenContent(
    state: RevisionSheetState.Open,
    onConfirm: () -> Unit,
    onReject: () -> Unit,
) {
    val preview = state.preview
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.lg)) {
        ReasonCard(preview)
        DiffCard(preview.diff)
        if (state.failed) {
            TgAlert(
                title = stringResource(R.string.revision_failed),
                variant = TgAlertVariant.Destructive,
                modifier = Modifier.testTag(REVISION_FAILED_TAG),
            )
        }
        Actions(state, onConfirm, onReject)
    }
}

@Composable
private fun Actions(
    state: RevisionSheetState.Open,
    onConfirm: () -> Unit,
    onReject: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        // Jedina potvrda: nema dijaloga posle tapa (F22.2).
        TgButton(
            text = stringResource(R.string.revision_confirm),
            onClick = onConfirm,
            size = TgButtonSize.Large,
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth().testTag(REVISION_CONFIRM_TAG),
        )
        TgButton(
            text = stringResource(R.string.revision_reject),
            onClick = onReject,
            variant = TgButtonVariant.Outline,
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth().testTag(REVISION_REJECT_TAG),
        )
        Text(
            text = stringResource(R.string.revision_reject_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ReasonCard(preview: RevisionPreview) {
    TgCard(modifier = Modifier.testTag(REVISION_REASON_TAG)) {
        SectionHeading(stringResource(R.string.revision_reason_heading))
        Text(RevisionText.reason(preview))
        preview.explanation?.takeIf { it.isNotBlank() }?.let { Text(it) }
    }
}

@Composable
private fun DiffCard(diff: RevisionDiff?) {
    TgCard(modifier = Modifier.testTag(REVISION_DIFF_TAG)) {
        SectionHeading(stringResource(R.string.revision_diff_heading))
        if (diff == null) {
            Text(stringResource(R.string.revision_diff_unreadable))
            return@TgCard
        }
        Text(RevisionText.headline(diff))
        Text(RevisionText.sets(diff))
        RevisionText.end(diff)?.let { Text(it) }
        diff.families.forEach { Text(RevisionText.family(it)) }
        diff.days.take(RevisionText.MAX_DAY_LINES).forEach { Text(RevisionText.day(it)) }
        RevisionText.moreDays(diff)?.let { Text(it) }
    }
}

@Composable
private fun StaleContent(
    state: RevisionSheetState.Stale,
    onRecompute: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.lg)) {
        TgAlert(
            title = stringResource(R.string.revision_stale_title),
            description = stringResource(R.string.revision_stale_body),
            variant = TgAlertVariant.Warning,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag(REVISION_STALE_TAG)
                    .semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (state.failed) {
            TgAlert(title = stringResource(R.string.revision_recompute_failed), variant = TgAlertVariant.Destructive)
        }
        if (state.canRecompute) {
            TgButton(
                text = stringResource(R.string.revision_recompute),
                onClick = onRecompute,
                size = TgButtonSize.Large,
                enabled = !state.recomputing,
                modifier = Modifier.fillMaxWidth().testTag(REVISION_RECOMPUTE_TAG),
            )
        }
    }
}

@Composable
private fun DecidedContent(state: RevisionSheetState.Decided) {
    val confirmed = state.outcome == RevisionOutcome.CONFIRMED
    TgAlert(
        title = stringResource(if (confirmed) R.string.revision_confirmed_title else R.string.revision_rejected_title),
        description =
            stringResource(
                if (confirmed) R.string.revision_confirmed_body else R.string.revision_rejected_body,
            ),
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(
                    REVISION_DECIDED_TAG,
                ).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { heading() },
    )
}
