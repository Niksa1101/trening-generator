package dev.trening.app.timer.ui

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import dev.trening.app.R
import dev.trening.app.timer.logic.EmomTimerState
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgTimerDisplay
import dev.trening.designsystem.theme.TgTheme

/**
 * Ekran EMOM-a (F6.2): naziv bloka, krug, vežba ili par u tekućem intervalu, 3-2-1 upozorenje i vreme do
 * sledećeg intervala. Ekran drži telo upaljenim ako je [keepScreenOn] (TECH 8.3). [onCheckInterval] dobija indeks
 * intervala u [EmomTimerState.intervals]; upis serije radi pozivalac (T062, `RecordSet`).
 */
@Composable
fun EmomTimerScreen(
    timer: EmomTimerState,
    now: () -> Long,
    keepScreenOn: Boolean,
    onCheckInterval: (Int) -> Unit,
    onPauseResume: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    onSafetyStop: (() -> Unit)? = null,
) {
    KeepScreenOn(keepScreenOn)
    val ui = emomTimerUi(timer, rememberNowElapsed(now), LocalContext.current.resources)
    EmomTimerContent(
        ui = ui,
        onCheckInterval = { onCheckInterval(ui.intervalIndex) },
        onPauseResume = onPauseResume,
        onStop = onStop,
        onSafetyStop = onSafetyStop,
        modifier = modifier,
    )
}

/** Sadržaj ekrana EMOM-a, bez sata (testira se direktno). */
@Composable
internal fun EmomTimerContent(
    ui: EmomTimerUi,
    onCheckInterval: () -> Unit,
    onPauseResume: () -> Unit,
    onStop: () -> Unit,
    onSafetyStop: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val finished = ui.phase == EmomPhase.FINISHED
    val checkedAll = ui.checked >= (if (finished) ui.intervalCount else ui.intervalIndex + 1)
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TgTheme.spacing.gutter, vertical = TgTheme.spacing.lg),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = ui.title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = ui.roundLabel,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { testTag = TIMER_ROUND_TAG },
        )
        TgTimerDisplay(
            time = ui.time,
            event = rememberTimerEvent(ui.event),
            timeDescription = ui.timeDescription,
        )
        ui.cueLabel?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.headlineSmall,
                color = TgTheme.colors.primaryEmphasis,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { testTag = TIMER_CUE_TAG },
            )
        }
        if (ui.phase == EmomPhase.PREPARING) {
            Text(text = stringResource(R.string.timer_emom_prepare), style = MaterialTheme.typography.titleMedium)
        }
        if (!finished) {
            Text(
                text =
                    if (ui.phase == EmomPhase.PREPARING) {
                        stringResource(R.string.timer_emom_prepare_exercise, ui.exercise)
                    } else {
                        ui.exercise
                    },
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().semantics { testTag = TIMER_EXERCISE_TAG },
            )
        }
        ui.next?.let {
            Text(
                text = stringResource(R.string.timer_emom_next, it),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Text(text = ui.checkedLabel, style = MaterialTheme.typography.bodyMedium)
        TgButton(
            text = stringResource(R.string.timer_emom_check),
            onClick = onCheckInterval,
            enabled = ui.phase != EmomPhase.PREPARING && !checkedAll,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth().semantics { testTag = TIMER_CHECK_TAG },
        )
        if (!finished) {
            TgButton(
                text = stringResource(if (ui.paused) R.string.timer_resume else R.string.timer_pause),
                onClick = onPauseResume,
                variant = TgButtonVariant.Secondary,
                size = TgButtonSize.Large,
                modifier = Modifier.fillMaxWidth().semantics { testTag = TIMER_PAUSE_TAG },
            )
        }
        TgButton(
            text = stringResource(if (finished) R.string.timer_close else R.string.timer_stop),
            onClick = onStop,
            variant = TgButtonVariant.Outline,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth().semantics { testTag = TIMER_STOP_TAG },
        )
        onSafetyStop?.let {
            TgButton(
                text = stringResource(R.string.timer_safety_stop),
                onClick = it,
                variant = TgButtonVariant.Ghost,
                modifier = Modifier.fillMaxWidth().semantics { testTag = TIMER_SAFETY_TAG },
            )
        }
    }
}
