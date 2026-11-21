package dev.trening.app.timer.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import dev.trening.app.di.AppContainer
import dev.trening.app.timer.logic.BeepTimerState
import dev.trening.app.timer.logic.EmomTimerState
import dev.trening.app.timer.logic.RestTimerState
import kotlinx.coroutines.launch

// Ekrani tajmera povezani sa procesnim `TimerController`-om (T044). Feature tiketi (T054, T062 trening, ekran testa)
// ih postavljaju gde im treba; ne znaju ništa o bazi, a upis serije ili rezultata prosleđuju kroz povratne pozive.

/** List pauze za tajmer koji trenutno radi; ne prikazuje ništa ako aktivan tajmer nije pauza ili izdržaj. */
@Composable
fun ConnectedRestTimerSheet(
    app: AppContainer,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onSafetyStop: (() -> Unit)? = null,
) {
    val controller = app.timerController
    val timer = controller.state.collectAsState().value as? RestTimerState ?: return
    val scope = rememberCoroutineScope()
    RestTimerSheet(
        timer = timer,
        now = { controller.now().elapsedMs },
        onPauseResume = { scope.launch { controller.pauseOrResume() } },
        onExtend = { scope.launch { controller.extend() } },
        onSkip = { scope.launch { controller.skip() } },
        onDismiss = onDismiss,
        modifier = modifier,
        onSafetyStop = onSafetyStop,
    )
}

/**
 * Ekran EMOM-a za tajmer koji trenutno radi. "Prekini" i "Zatvori" gase tajmer ([onStop] se zove posle toga);
 * [onCheckInterval] dobija indeks intervala u [EmomTimerState.intervals].
 */
@Composable
fun ConnectedEmomTimerScreen(
    app: AppContainer,
    onCheckInterval: (timer: EmomTimerState, intervalIndex: Int) -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    onSafetyStop: (() -> Unit)? = null,
) {
    val controller = app.timerController
    val timer = controller.state.collectAsState().value as? EmomTimerState ?: return
    val keepScreenOn by app.preferences.keepScreenOn.collectAsState(initial = true)
    val scope = rememberCoroutineScope()
    EmomTimerScreen(
        timer = timer,
        now = { controller.now().elapsedMs },
        keepScreenOn = keepScreenOn,
        onCheckInterval = { onCheckInterval(timer, it) },
        onPauseResume = { scope.launch { controller.pauseOrResume() } },
        onStop = {
            scope.launch {
                controller.stopTimer()
                onStop()
            }
        },
        modifier = modifier,
        onSafetyStop = onSafetyStop,
    )
}

/**
 * Ekran beep testa za tajmer koji trenutno radi. "Nisam stigao" gasi tajmer i javlja poslednji završeni nivo
 * ([onResult]); pozivalac upisuje rezultat (F2.3).
 */
@Composable
fun ConnectedBeepTestScreen(
    app: AppContainer,
    onResult: (timer: BeepTimerState, completedLevel: Int) -> Unit,
    modifier: Modifier = Modifier,
    onSafetyStop: (() -> Unit)? = null,
) {
    val controller = app.timerController
    val timer = controller.state.collectAsState().value as? BeepTimerState ?: return
    val keepScreenOn by app.preferences.keepScreenOn.collectAsState(initial = true)
    val scope = rememberCoroutineScope()
    BeepTestScreen(
        timer = timer,
        now = { controller.now().elapsedMs },
        keepScreenOn = keepScreenOn,
        onMiss = { level ->
            scope.launch {
                controller.stopTimer()
                onResult(timer, level)
            }
        },
        modifier = modifier,
        onSafetyStop = onSafetyStop,
    )
}
