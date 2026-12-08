package dev.trening.app.feature.plan

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import dev.trening.app.R
import dev.trening.app.format.Labels
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgConfirmDialog

// Potvrde izmena ciklusa (prekid, odbacivanje) i poruka posle komande. Koriste ih kalendar (koren taba Plan) i
// pregled svih ciklusa (PlanCiklusi), oba preko istog PlanTimelineViewModel-a (D235-plan).

internal const val CYCLE_ACTION_NONE = 0
internal const val CYCLE_ACTION_ABORT = 1
internal const val CYCLE_ACTION_DISCARD = 2

/**
 * Jedna potvrda po komandi. [action] i [cycleId] čuva ekran (`rememberSaveable`), pa izbor preživi rotaciju;
 * [onClose] vraća izbor na [CYCLE_ACTION_NONE] pre slanja komande.
 */
@Composable
internal fun CycleEditDialogs(
    timeline: MacrocycleTimeline?,
    action: Int,
    cycleId: Long,
    onClose: () -> Unit,
    onAbort: (Long, Int) -> Unit,
    onDiscard: (Long, Int) -> Unit,
) {
    val target = timeline?.cycles?.firstOrNull { it.id == cycleId }
    if (target != null && action == CYCLE_ACTION_ABORT && target.running) {
        val message = stringResource(R.string.plan_abort_message, target.ordinal, Labels.template(target.template))
        val trainingWarning =
            if (target.hasSessionInProgress) "\n\n" + stringResource(R.string.plan_abort_in_progress) else ""
        TgConfirmDialog(
            title = stringResource(R.string.plan_abort_title),
            message = message + trainingWarning,
            confirmLabel = stringResource(R.string.plan_abort_confirm),
            dismissLabel = stringResource(R.string.plan_abort_dismiss),
            destructive = true,
            onConfirm = {
                onClose()
                onAbort(target.id, target.version)
            },
            onDismiss = onClose,
        )
    } else if (target != null && action == CYCLE_ACTION_DISCARD && target.discardCount > 0) {
        val name = Labels.template(target.template)
        TgConfirmDialog(
            title = stringResource(R.string.plan_discard_title),
            message =
                if (target.discardCount == 1) {
                    stringResource(R.string.plan_discard_message_one, target.ordinal, name)
                } else {
                    stringResource(R.string.plan_discard_message_many, target.ordinal, name, target.discardCount)
                },
            confirmLabel = stringResource(R.string.plan_discard_confirm),
            dismissLabel = stringResource(R.string.plan_discard_dismiss),
            destructive = true,
            onConfirm = {
                onClose()
                onDiscard(target.id, target.version)
            },
            onDismiss = onClose,
        )
    }
}

/** Poruka posle komande nad ciklusom; stoji dok je korisnik ne zatvori. */
@Composable
internal fun CycleNotice(
    notice: TimelineNotice,
    onDismiss: () -> Unit,
) {
    val (text, variant) =
        when (notice) {
            TimelineNotice.ABORTED -> R.string.plan_notice_aborted to TgAlertVariant.Default
            TimelineNotice.DISCARDED -> R.string.plan_notice_discarded to TgAlertVariant.Default
            TimelineNotice.STALE -> R.string.plan_notice_stale to TgAlertVariant.Warning
            TimelineNotice.NOT_ALLOWED -> R.string.plan_notice_not_allowed to TgAlertVariant.Warning
            TimelineNotice.FAILED -> R.string.plan_notice_failed to TgAlertVariant.Destructive
        }
    TgAlert(
        title = stringResource(text),
        variant = variant,
        onDismiss = onDismiss,
        modifier = Modifier.testTag(PLAN_NOTICE_TAG),
    )
}
