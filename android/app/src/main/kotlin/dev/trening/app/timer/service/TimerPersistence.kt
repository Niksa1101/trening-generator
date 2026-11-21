package dev.trening.app.timer.service

import dev.trening.app.timer.logic.ActiveTimer
import dev.trening.app.timer.logic.ActiveTimerCodec
import dev.trening.app.timer.logic.BeepTimerState
import dev.trening.app.timer.logic.ClockMode
import dev.trening.app.timer.logic.EmomTimerState
import dev.trening.app.timer.logic.Moment
import dev.trening.app.timer.logic.REBOOT_TOLERANCE_MS
import dev.trening.app.timer.logic.RestTimerState
import dev.trening.app.timer.logic.TimerClock
import dev.trening.app.timer.logic.isStale
import dev.trening.app.timer.logic.restoreClock
import dev.trening.data.prefs.TimerState

/** Čuvaju se vreme i reference, bez teksta iz plana u nešifrovanom DataStore-u. */
internal fun TimerRun.toPreferences(): TimerState? {
    if (!running) return null
    val clock = timer?.clock
    val mode = clock?.mode
    return TimerState(
        kind =
            when (mode) {
                is ClockMode.Countdown -> "countdown"
                is ClockMode.Interval -> "interval"
                ClockMode.Stopwatch -> "stopwatch"
                null -> SESSION_KIND
            },
        label = "",
        eventId = eventId.orEmpty(),
        startWallMs = clock?.startWall ?: 0L,
        startElapsedMs = clock?.startElapsed ?: 0L,
        durationMs = (mode as? ClockMode.Countdown)?.durationMs ?: 0L,
        pausedMs = clock?.pausedMs ?: 0L,
        pausedSinceElapsedMs = clock?.pausedAtElapsed,
        intervalMs = (mode as? ClockMode.Interval)?.intervalMs,
        rounds = (mode as? ClockMode.Interval)?.rounds,
        activeTimerJson = timer?.withoutDisplayText()?.let(ActiveTimerCodec::encode),
        idleSinceElapsedMs = idleSince?.elapsedMs,
        idleSinceWallMs = idleSince?.wallMs,
        finished = finished,
    )
}

internal fun TimerState.restore(now: Moment): TimerRun? {
    val idleSince = restoreIdleSince(now)
    if (idleSince != null && now.elapsedMs - idleSince.elapsedMs >= TimerController.IDLE_TIMEOUT_MS) return null
    if (kind == SESSION_KIND) return TimerRun(running = true, idleSince = idleSince ?: now)

    val saved = activeTimerJson?.let(ActiveTimerCodec::decode) ?: legacyTimer() ?: return null
    val clock = saved.clock
    val restoredClock =
        if (!clock.paused && clock.startWall > now.wallMs && clock.startElapsed > now.elapsedMs) {
            // Najava intervala može da ima vreme početka u budućnosti i u istom procesu.
            clock.copy(startElapsed = now.elapsedMs + (clock.startWall - now.wallMs))
        } else {
            restoreClock(clock, now)
        }
    val active = saved.withClock(restoredClock)
    if (isStale(active, now.elapsedMs)) return null
    return TimerRun(
        running = true,
        timer = active,
        eventId = eventId.ifEmpty { active.id },
        idleSince = idleSince ?: now.takeIf { active.clock.paused || finished },
        finished = finished,
    )
}

private fun ActiveTimer.withoutDisplayText(): ActiveTimer =
    when (this) {
        is RestTimerState -> copy(title = "", note = null)
        is EmomTimerState -> copy(title = "", intervals = intervals.map { it.copy(label = "") })
        is BeepTimerState -> copy(title = "")
    }

private fun TimerState.restoreIdleSince(now: Moment): Moment? {
    val elapsed = idleSinceElapsedMs ?: return null
    val wall = idleSinceWallMs ?: return null
    val elapsedDelta = now.elapsedMs - elapsed
    val wallDelta = now.wallMs - wall
    return if (elapsedDelta < 0 || wallDelta - elapsedDelta > REBOOT_TOLERANCE_MS) {
        Moment(now.elapsedMs - wallDelta.coerceAtLeast(0), wall)
    } else {
        Moment(elapsed, wall)
    }
}

private fun TimerState.legacyTimer(): ActiveTimer? {
    val mode =
        when (kind) {
            "countdown", "rest", "hold" -> ClockMode.Countdown(durationMs)
            "stopwatch" -> ClockMode.Stopwatch
            "interval", "emom" -> ClockMode.Interval(intervalMs?.takeIf { it > 0 } ?: return null, rounds)
            else -> return null
        }
    return RestTimerState(
        id = eventId,
        dayId = 0,
        title = "",
        clock =
            TimerClock(
                mode = mode,
                startElapsed = startElapsedMs,
                startWall = startWallMs,
                pausedAtElapsed = pausedSinceElapsedMs,
                pausedAtWall = pausedSinceElapsedMs?.let { startWallMs + (it - startElapsedMs) },
                pausedMs = pausedMs,
            ),
    )
}

private const val SESSION_KIND = "session"
