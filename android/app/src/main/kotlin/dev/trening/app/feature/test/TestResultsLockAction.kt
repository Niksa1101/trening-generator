package dev.trening.app.feature.test

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import dev.trening.app.R
import dev.trening.app.format.Labels
import dev.trening.data.repo.isRetest
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgConfirmDialog
import dev.trening.designsystem.theme.TgTheme

const val TEST_DAN_LOCK_RESULTS_TAG = "test_dan_lock_results"

@Composable
internal fun TestResultsLockAction(
    model: TestDayModel,
    locking: Boolean,
    beepActive: Boolean,
    onLock: () -> Unit,
) {
    var confirming by rememberSaveable(model.batteryId) { mutableStateOf(false) }
    val enabled = !locking && !beepActive && model.missingTests.isEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        if (model.missingTests.isNotEmpty()) {
            val testNames = model.missingTests.joinToString { Labels.test(it) }
            Text(
                text = stringResource(R.string.test_dan_lock_missing, testNames),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (beepActive) {
            Text(
                text = stringResource(R.string.test_dan_lock_beep),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        TgButton(
            text = stringResource(if (locking) R.string.test_dan_lock_running else R.string.test_dan_lock_action),
            onClick = { confirming = true },
            enabled = enabled,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth().testTag(TEST_DAN_LOCK_RESULTS_TAG),
        )
        if (confirming && enabled) {
            TgConfirmDialog(
                title = stringResource(R.string.test_dan_lock_title),
                message =
                    when {
                        model.testsToDefer.isNotEmpty() ->
                            stringResource(
                                R.string.test_dan_lock_retest_defer,
                                model.testsToDefer.joinToString { Labels.test(it) },
                            )
                        model.kind.isRetest -> stringResource(R.string.test_dan_lock_retest_body)
                        else -> stringResource(R.string.test_dan_lock_body)
                    },
                confirmLabel = stringResource(R.string.test_dan_lock_action),
                onConfirm = {
                    confirming = false
                    onLock()
                },
                onDismiss = { confirming = false },
            )
        }
    }
}

@Composable
internal fun DeferRetestAction(
    enabled: Boolean,
    onDefer: () -> Unit,
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    TgButton(
        text = stringResource(R.string.test_dan_retest_defer_action),
        onClick = { confirming = true },
        enabled = enabled,
    )
    if (confirming && enabled) {
        TgConfirmDialog(
            title = stringResource(R.string.test_dan_retest_defer_action),
            message = stringResource(R.string.test_dan_retest_defer_body),
            confirmLabel = stringResource(R.string.test_dan_retest_defer_action),
            onConfirm = {
                confirming = false
                onDefer()
            },
            onDismiss = { confirming = false },
        )
    }
}
