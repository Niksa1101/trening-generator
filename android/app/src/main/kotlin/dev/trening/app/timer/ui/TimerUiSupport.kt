package dev.trening.app.timer.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import dev.trening.designsystem.component.TgTimerEvent
import kotlinx.coroutines.delay

/** Test tagovi ekrana tajmera. */
const val TIMER_PAUSE_TAG = "timer_pause"
const val TIMER_EXTEND_TAG = "timer_extend"
const val TIMER_SKIP_TAG = "timer_skip"
const val TIMER_STOP_TAG = "timer_stop"
const val TIMER_SAFETY_TAG = "timer_safety"
const val TIMER_CHECK_TAG = "timer_check_interval"
const val TIMER_MISSED_TAG = "timer_beep_missed"
const val TIMER_CUE_TAG = "timer_cue"
const val TIMER_EXERCISE_TAG = "timer_exercise"
const val TIMER_ROUND_TAG = "timer_round"
const val TIMER_LEVEL_TAG = "timer_level"

private const val TICK_MS = 200L

/** Trenutni monotoni trenutak, osvežen oko 5 puta u sekundi dok je ekran vidljiv (vreme se računa iz sata). */
@Composable
internal fun rememberNowElapsed(now: () -> Long): Long {
    val current by rememberUpdatedState(now)
    var value by remember { mutableLongStateOf(current()) }
    LaunchedEffect(Unit) {
        while (true) {
            value = current()
            delay(TICK_MS)
        }
    }
    return value
}

/** Događaj za živu regiju: redni broj raste samo kad se promeni [TimerEventUi.key], ne svake sekunde. */
@Composable
internal fun rememberTimerEvent(event: TimerEventUi?): TgTimerEvent? {
    val counter = remember { intArrayOf(0) }
    val sequence = remember(event?.key) { ++counter[0] }
    return event?.let { TgTimerEvent(it.text, sequence) }
}

/**
 * Drži ekran upaljen dok je poziv u kompoziciji i [enabled] (TECH 8.3). Zove se samo sa ekrana EMOM-a i beep
 * testa; pauza između serija ne drži ekran.
 */
@Composable
fun KeepScreenOn(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        if (enabled) view.keepScreenOn = true
        onDispose { if (enabled) view.keepScreenOn = false }
    }
}
