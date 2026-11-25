package dev.trening.app.feature.napredak

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import dev.trening.app.R
import dev.trening.app.format.Labels
import dev.trening.data.progress.TrainingMaxSeries
import dev.trening.data.repo.TrainingMaxProposal
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgSheet
import dev.trening.designsystem.component.TgTextField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun TrainingMaxEditSheet(
    series: TrainingMaxSeries,
    onDismiss: () -> Unit,
    onPropose: suspend (Int) -> TrainingMaxProposal,
    onReady: (Long) -> Unit,
) {
    var text by rememberSaveable(series.baseCode) { mutableStateOf(series.current.value.toString()) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    val value = text.toIntOrNull()?.takeIf { it in 0..500 && it != series.current.value }
    val scope = rememberCoroutineScope()
    TgSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        title = stringResource(R.string.napredak_tm_edit_title, Labels.base(series.baseCode)),
    ) {
        Text(NapredakText.trainingMaxCurrent(series), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.napredak_tm_edit_hint), style = MaterialTheme.typography.bodyMedium)
        TgTextField(
            value = text,
            onValueChange = {
                if (!saving) {
                    text = it.filter { c -> c in '0'..'9' }.take(3)
                    message = null
                }
            },
            label = stringResource(R.string.napredak_tm_new_value),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        message?.let {
            TgAlert(title = stringResource(it), variant = TgAlertVariant.Warning)
        }
        TgButton(
            text = stringResource(if (saving) R.string.napredak_tm_saving else R.string.napredak_tm_propose),
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth(),
            enabled = value != null && !saving,
            onClick = {
                if (value != null && !saving) {
                    saving = true
                    scope.launch {
                        try {
                            when (val result = onPropose(value)) {
                                is TrainingMaxProposal.Ready -> onReady(result.planVersionId)
                                is TrainingMaxProposal.Unavailable -> message = result.message()
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            message = R.string.napredak_tm_failed
                        } finally {
                            saving = false
                        }
                    }
                }
            },
        )
    }
}

private fun TrainingMaxProposal.Unavailable.message(): Int =
    when (this) {
        TrainingMaxProposal.Unavailable.NO_PLAN -> R.string.napredak_tm_no_plan
        TrainingMaxProposal.Unavailable.OPEN_PROPOSAL -> R.string.napredak_tm_open_proposal
        TrainingMaxProposal.Unavailable.STALE -> R.string.napredak_tm_stale
        TrainingMaxProposal.Unavailable.LIMIT -> R.string.napredak_tm_limit
    }
