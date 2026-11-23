package dev.trening.app.feature.checkin

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.trening.app.R
import dev.trening.app.format.Labels
import dev.trening.app.format.ReasonText
import dev.trening.data.repo.CheckInResult
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgBadge
import dev.trening.designsystem.component.TgBadgeVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.engine.model.ReadinessStatus

const val CHECKIN_RESULT_TAG = "checkin_result"
const val CHECKIN_STATUS_TAG = "checkin_status"
const val CHECKIN_CHANGES_TAG = "checkin_changes"
const val CHECKIN_REASONS_TAG = "checkin_reasons"
const val CHECKIN_REDUCE_TAG = "checkin_reduce"
const val CHECKIN_EDIT_TAG = "checkin_edit"
const val CHECKIN_DONE_TAG = "checkin_done"
const val CHECKIN_LOCKED_TAG = "checkin_locked"
const val CHECKIN_MISSING_REGIONS_TAG = "checkin_missing_regions"

/**
 * Ishod provere pre početka treninga (F16.2): status rečju, šta se danas menja i zašto, uz "Smanji dodatno" i
 * "Izmeni odgovore". Posle početka treninga ostaje samo pregled.
 */
@Composable
internal fun CheckInResultView(
    state: CheckInState.Result,
    handlers: CheckInHandlers,
) {
    val result = state.result
    CheckInFrame(
        bottom = {
            MessageAlert(state.message)
            TgButton(
                text = stringResource(R.string.checkin_done),
                onClick = handlers.onClose,
                size = TgButtonSize.Large,
                modifier = Modifier.fillMaxWidth().testTag(CHECKIN_DONE_TAG),
            )
        },
    ) {
        StatusCard(result)
        ChangesCard(result)
        ReasonsCard(result)
        result.missingRegions.takeIf { it.isNotEmpty() }?.let { regions ->
            TgAlert(
                title =
                    stringResource(
                        R.string.checkin_result_missing_regions,
                        regions.joinToString(", ") { Labels.region(it) },
                    ),
                variant = TgAlertVariant.Warning,
                modifier = Modifier.testTag(CHECKIN_MISSING_REGIONS_TAG),
            )
        }
        if (result.locked) {
            TgAlert(
                title = stringResource(R.string.checkin_result_locked),
                modifier = Modifier.testTag(CHECKIN_LOCKED_TAG),
            )
        } else {
            Text(
                text = stringResource(R.string.checkin_result_cap),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (result.canReduceFurther) {
                TgButton(
                    text = stringResource(R.string.checkin_reduce),
                    onClick = handlers.onReduce,
                    enabled = !state.busy,
                    variant = TgButtonVariant.Outline,
                    modifier = Modifier.fillMaxWidth().testTag(CHECKIN_REDUCE_TAG),
                )
            }
            TgButton(
                text = stringResource(R.string.checkin_edit),
                onClick = handlers.onEdit,
                enabled = !state.busy,
                variant = TgButtonVariant.Ghost,
                modifier = Modifier.fillMaxWidth().testTag(CHECKIN_EDIT_TAG),
            )
        }
    }
}

@Composable
private fun StatusCard(result: CheckInResult) {
    val hasChanges = result.changes.isNotEmpty()
    TgCard(modifier = Modifier.testTag(CHECKIN_RESULT_TAG)) {
        TgBadge(text = statusBadge(result.status), variant = badgeVariant(result.status))
        Text(
            text = statusText(result.status, hasChanges),
            style = MaterialTheme.typography.titleLarge,
            modifier =
                Modifier
                    .semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    }.testTag(CHECKIN_STATUS_TAG),
        )
        if (result.status == ReadinessStatus.RED) {
            Text(text = stringResource(R.string.checkin_red_body), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ChangesCard(result: CheckInResult) {
    TgCard(modifier = Modifier.testTag(CHECKIN_CHANGES_TAG)) {
        Text(
            text = stringResource(R.string.checkin_result_changes),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (result.changes.isEmpty()) {
            Text(text = stringResource(R.string.checkin_result_no_changes), style = MaterialTheme.typography.bodyMedium)
        }
        for (change in result.changes) {
            Text(text = ReasonText.of(change.reason, change.args), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Razlozi ocene koji nisu već ispisani kao izmena (npr. "Provera nije urađena"). */
@Composable
private fun ReasonsCard(result: CheckInResult) {
    val shown = result.changes.map { it.reason }.toSet()
    val others = result.reasons.filter { it !in shown }
    if (others.isEmpty()) return
    TgCard(modifier = Modifier.testTag(CHECKIN_REASONS_TAG)) {
        Text(
            text = stringResource(R.string.checkin_result_reasons),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        for (reason in others) {
            Text(text = ReasonText.of(reason), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun statusBadge(status: ReadinessStatus): String =
    stringResource(
        when (status) {
            ReadinessStatus.GREEN -> R.string.checkin_badge_green
            ReadinessStatus.YELLOW -> R.string.checkin_badge_yellow
            ReadinessStatus.RED -> R.string.checkin_badge_red
            ReadinessStatus.MISSING -> R.string.checkin_badge_missing
        },
    )

private fun badgeVariant(status: ReadinessStatus): TgBadgeVariant =
    when (status) {
        ReadinessStatus.GREEN -> TgBadgeVariant.Default
        ReadinessStatus.YELLOW -> TgBadgeVariant.Warning
        ReadinessStatus.RED -> TgBadgeVariant.Destructive
        ReadinessStatus.MISSING -> TgBadgeVariant.Outline
    }
