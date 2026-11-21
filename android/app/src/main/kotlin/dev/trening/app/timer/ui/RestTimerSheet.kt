package dev.trening.app.timer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import dev.trening.app.R
import dev.trening.app.timer.logic.RestTimerState
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgSheet
import dev.trening.designsystem.component.TgTimerDisplay
import dev.trening.designsystem.theme.TgTheme

/**
 * List sa tajmerom pauze (F6.1) ili izdržaja TH/BH. Prikaz se računa iz [now] (monotoni sat), pa je tačan i
 * posle povratka iz pozadine. Kontrole: pauza/nastavak, "+15 s" i "Preskoči" (samo odbrojavanje), uz opcioni
 * izlaz za sigurnosni stop (F6.5, F22).
 */
@Composable
fun RestTimerSheet(
    timer: RestTimerState,
    now: () -> Long,
    onPauseResume: () -> Unit,
    onExtend: () -> Unit,
    onSkip: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onSafetyStop: (() -> Unit)? = null,
) {
    val res = LocalContext.current.resources
    val ui = restTimerUi(timer, rememberNowElapsed(now), res)
    TgSheet(onDismissRequest = onDismiss, title = ui.title, modifier = modifier) {
        RestTimerContent(
            ui = ui,
            onPauseResume = onPauseResume,
            onExtend = onExtend,
            onSkip = onSkip,
            onSafetyStop = onSafetyStop,
        )
    }
}

/** Sadržaj lista pauze, bez sata (testira se direktno). */
@Composable
internal fun RestTimerContent(
    ui: RestTimerUi,
    onPauseResume: () -> Unit,
    onExtend: () -> Unit,
    onSkip: () -> Unit,
    onSafetyStop: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        ui.note?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        TgTimerDisplay(
            time = ui.time,
            event = rememberTimerEvent(ui.event),
            timeDescription = ui.timeDescription,
        )
        ui.hint?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        TgButton(
            text = stringResource(if (ui.paused) R.string.timer_resume else R.string.timer_pause),
            onClick = onPauseResume,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth().semantics { testTag = TIMER_PAUSE_TAG },
        )
        if (ui.countdown) {
            TgButton(
                text = stringResource(R.string.timer_extend),
                onClick = onExtend,
                variant = TgButtonVariant.Secondary,
                size = TgButtonSize.Large,
                modifier = Modifier.fillMaxWidth().semantics { testTag = TIMER_EXTEND_TAG },
            )
            TgButton(
                text = stringResource(R.string.timer_skip),
                onClick = onSkip,
                variant = TgButtonVariant.Outline,
                size = TgButtonSize.Large,
                modifier = Modifier.fillMaxWidth().semantics { testTag = TIMER_SKIP_TAG },
            )
        }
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
