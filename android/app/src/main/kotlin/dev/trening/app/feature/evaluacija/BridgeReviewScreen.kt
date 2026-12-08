package dev.trening.app.feature.evaluacija

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.trening.app.R
import dev.trening.app.format.Labels
import dev.trening.app.format.ReasonText
import dev.trening.data.repo.BridgeContinuation
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgCardTone
import dev.trening.designsystem.component.TgScreenHeader
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.ReasonCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun BridgeReviewScreen(
    onConfirm: suspend () -> BridgeContinuation,
    onCheckIn: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var outcome by remember { mutableStateOf<BridgeContinuation?>(null) }
    var busy by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(TgTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        TgScreenHeader(stringResource(R.string.bridge_review_title))
        TgCard(modifier = Modifier.fillMaxWidth(), tone = TgCardTone.Highlight) {
            Text(stringResource(R.string.bridge_review_body))
        }
        when (val result = outcome) {
            is BridgeContinuation.Blocked -> {
                val reason =
                    when {
                        result.missing.isNotEmpty() ->
                            stringResource(
                                R.string.bridge_review_missing,
                                result.missing.joinToString { Labels.test(it) },
                            )
                        result.reason == ReasonCode.GUARD_BASELINE_MISSING ->
                            stringResource(R.string.bridge_review_no_dose)
                        result.reason == ReasonCode.GUARD_CRITERIA_UNMET ->
                            stringResource(R.string.bridge_review_readiness)
                        else -> ReasonText.of(result.reason)
                    }
                TgAlert(title = reason, variant = TgAlertVariant.Warning)
                Text(stringResource(R.string.bridge_review_recheck))
            }
            BridgeContinuation.Unavailable ->
                TgAlert(title = stringResource(R.string.bridge_review_stale), variant = TgAlertVariant.Warning)
            null, BridgeContinuation.Continued -> Unit
        }
        TgButton(
            text = stringResource(R.string.bridge_review_check_in),
            onClick = onCheckIn,
            enabled = !busy,
            variant = TgButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth(),
        )
        TgButton(
            text = stringResource(R.string.bridge_review_confirm),
            enabled = !busy,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                busy = true
                scope.launch {
                    try {
                        val result = onConfirm()
                        outcome = result
                        if (result == BridgeContinuation.Continued) onBack()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: RuntimeException) {
                        outcome = BridgeContinuation.Unavailable
                    } finally {
                        busy = false
                    }
                }
            },
        )
        TgButton(
            text = stringResource(R.string.bridge_review_back),
            onClick = onBack,
            enabled = !busy,
            variant = TgButtonVariant.Ghost,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
