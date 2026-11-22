package dev.trening.app.feature.trening

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.trening.app.R
import dev.trening.app.di.AppContainer
import dev.trening.app.timer.logic.ActiveTimer
import dev.trening.app.timer.logic.BeepTimerState
import dev.trening.app.timer.logic.EmomTimerState
import dev.trening.app.timer.logic.RestTimerState
import dev.trening.app.timer.logic.TimerOwner
import dev.trening.app.timer.ui.ConnectedBeepTestScreen
import dev.trening.app.timer.ui.ConnectedEmomTimerScreen
import dev.trening.app.timer.ui.ConnectedRestTimerSheet
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.theme.TgTheme

const val TRENING_TIMER_BAR_TAG = "trening_timer_bar"
const val TRENING_TIMER_SHOW_TAG = "trening_timer_show"

/**
 * Stanje prikaza tajmera ekrana Trening (T062): koji tajmer dana je aktivan i da li je njegov ekran sklonjen.
 * Sklonjen tajmer radi dalje (servis, notifikacija); traka na ekranu ga vraca.
 */
internal class TimerPresentation(
    val active: ActiveTimer?,
    private val hiddenId: String?,
    private val setHidden: (String?) -> Unit,
) {
    val hidden: Boolean get() = active != null && active.id == hiddenId

    fun hide() = setHidden(active?.id)

    fun show() = setHidden(null)
}

@Composable
internal fun rememberTimerPresentation(
    timers: TreningTimers,
    ownerId: Long?,
    owner: TimerOwner,
): TimerPresentation {
    val timer by timers.timer.collectAsStateWithLifecycle()
    var hiddenId by rememberSaveable { mutableStateOf<String?>(null) }
    val active = timer?.takeIf { it.owner == owner && it.dayId == ownerId }
    return TimerPresentation(active, hiddenId) { hiddenId = it }
}

/** Traka iznad liste dok je ekran tajmera sklonjen: tekst i dugme od 56dp (F22.2). */
@Composable
internal fun TimerBar(
    presentation: TimerPresentation,
    modifier: Modifier = Modifier,
) {
    val active = presentation.active
    if (active == null || !presentation.hidden) return
    TgCard(
        modifier = modifier.fillMaxWidth().padding(horizontal = TgTheme.spacing.gutter).testTag(TRENING_TIMER_BAR_TAG),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
            Text(
                text = stringResource(R.string.trening_timer_running, active.title),
                style = MaterialTheme.typography.titleMedium,
            )
            TgButton(
                text = stringResource(R.string.trening_timer_show),
                onClick = presentation::show,
                size = TgButtonSize.Large,
                variant = TgButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth().testTag(TRENING_TIMER_SHOW_TAG),
            )
        }
    }
}

/**
 * Ekrani tajmera nad ekranom Trening: pauza kao list, EMOM i beep test preko celog ekrana. Svaki ima sigurnosni
 * stop (F6.5); Nazad sklanja EMOM i beep ekran, ali tajmer radi dalje.
 */
@Composable
internal fun TreningTimerHost(
    app: AppContainer,
    presentation: TimerPresentation,
    onSafetyStop: () -> Unit,
    onCheckInterval: (EmomTimerState, Int) -> Unit,
    onBeepResult: (BeepTimerState, Int) -> Unit,
) {
    val active = presentation.active
    if (active == null || presentation.hidden) return
    when (active) {
        is RestTimerState ->
            ConnectedRestTimerSheet(app, onDismiss = presentation::hide, onSafetyStop = onSafetyStop)
        is EmomTimerState -> {
            BackHandler(onBack = presentation::hide)
            FullScreen {
                ConnectedEmomTimerScreen(
                    app = app,
                    onCheckInterval = onCheckInterval,
                    onStop = {},
                    onSafetyStop = onSafetyStop,
                )
            }
        }
        is BeepTimerState -> {
            BackHandler(onBack = presentation::hide)
            FullScreen {
                ConnectedBeepTestScreen(app = app, onResult = onBeepResult, onSafetyStop = onSafetyStop)
            }
        }
    }
}

@Composable
private fun FullScreen(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
}
