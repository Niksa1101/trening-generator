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
import dev.trening.app.timer.logic.BeepTest
import dev.trening.app.timer.logic.BeepTimerState
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgTimerDisplay
import dev.trening.designsystem.theme.TgTheme

/**
 * Ekran beep testa (F2.3, F6.3): nivo u toku (nivo n traži n ponavljanja), vreme do sledećeg signala i
 * "Nisam stigao". [onMiss] dobija poslednji završeni nivo u trenutku dodira (nivo u toku nije završen);
 * upis rezultata i gašenje tajmera radi pozivalac. Ekran drži telo upaljenim ako je [keepScreenOn] (TECH 8.3).
 */
@Composable
fun BeepTestScreen(
    timer: BeepTimerState,
    now: () -> Long,
    keepScreenOn: Boolean,
    onMiss: (completedLevel: Int) -> Unit,
    modifier: Modifier = Modifier,
    onSafetyStop: (() -> Unit)? = null,
) {
    KeepScreenOn(keepScreenOn)
    val ui = beepTestUi(timer, rememberNowElapsed(now), LocalContext.current.resources)
    BeepTestContent(
        ui = ui,
        onMiss = { onMiss(BeepTest.resultAt(timer.clock, now())) },
        onSafetyStop = onSafetyStop,
        modifier = modifier,
    )
}

/** Sadržaj ekrana beep testa, bez sata (testira se direktno). */
@Composable
internal fun BeepTestContent(
    ui: BeepTestUi,
    onMiss: () -> Unit,
    onSafetyStop: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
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
        if (ui.preparing) {
            Text(text = stringResource(R.string.timer_beep_prepare), style = MaterialTheme.typography.titleMedium)
        } else {
            Text(
                text = ui.levelLabel,
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { testTag = TIMER_LEVEL_TAG },
            )
            Text(text = ui.repsLabel, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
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
        Text(text = ui.completedLabel, style = MaterialTheme.typography.bodyLarge)
        TgButton(
            text = stringResource(R.string.timer_beep_missed),
            onClick = onMiss,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth().semantics { testTag = TIMER_MISSED_TAG },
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
