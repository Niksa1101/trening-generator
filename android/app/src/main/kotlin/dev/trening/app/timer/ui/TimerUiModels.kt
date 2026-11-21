package dev.trening.app.timer.ui

import android.content.res.Resources
import dev.trening.app.R
import dev.trening.app.timer.logic.BeepTest
import dev.trening.app.timer.logic.BeepTimerState
import dev.trening.app.timer.logic.ClockMode
import dev.trening.app.timer.logic.EmomTimerState
import dev.trening.app.timer.logic.RestTimerState
import dev.trening.app.timer.logic.RestVariant
import dev.trening.app.timer.logic.clockState
import dev.trening.app.timer.logic.formatClock

// Prikaz tajmera iz stanja (TECH 8.2, 9.5): čiste funkcije od `ActiveTimer` + `nowElapsed` do modela ekrana.
// Vreme se računa iz monotonog sata, ne iz brojača tikova, pa ekran ostaje tačan posle povratka iz pozadine.

/** Događaj za živu regiju `TgTimerDisplay`: [key] se menja samo kad se desi nešto novo (ne svake sekunde). */
data class TimerEventUi(
    val key: String,
    val text: String,
)

private const val LAST_SECONDS_MS = 10_000L
private const val CUE_SECONDS = 3L

/** "1 minut i 30 sekundi" (srpski oblici: 1 sekunda, 2–4 sekunde, ostalo sekundi). */
fun spokenDuration(
    res: Resources,
    totalSeconds: Long,
): String {
    val seconds = maxOf(0L, totalSeconds)
    val minutes = (seconds / 60).toInt()
    val rest = (seconds % 60).toInt()
    val minutePart =
        if (minutes == 0) {
            null
        } else if (isSingular(minutes)) {
            res.getString(R.string.timer_spoken_minute_one, minutes)
        } else {
            res.getString(R.string.timer_spoken_minute_other, minutes)
        }
    val secondPart =
        if (rest == 0 && minutes > 0) {
            null
        } else if (isSingular(rest)) {
            res.getString(R.string.timer_spoken_second_one, rest)
        } else if (isFew(rest)) {
            res.getString(R.string.timer_spoken_second_few, rest)
        } else {
            res.getString(R.string.timer_spoken_second_other, rest)
        }
    return when {
        minutePart != null && secondPart != null -> res.getString(R.string.timer_spoken_and, minutePart, secondPart)
        minutePart != null -> minutePart
        else -> secondPart.orEmpty()
    }
}

private fun isSingular(n: Int): Boolean = n % 10 == 1 && n % 100 != 11

private fun isFew(n: Int): Boolean = n % 10 in 2..4 && n % 100 !in 12..14

/** Zaokruženo nagore u sekunde, da "0:00" znači kraj (kao `formatClock(roundUp = true)`). */
private fun ceilSeconds(ms: Long): Long = Math.floorDiv(maxOf(0L, ms) + 999, 1000L)

// ---------------------------------------------------------------------------
// Pauza
// ---------------------------------------------------------------------------

data class RestTimerUi(
    val title: String,
    val time: String,
    val timeDescription: String,
    val note: String?,
    val hint: String?,
    val paused: Boolean,
    /** Odbrojavanje je isteklo (prikaz prekoračenja). */
    val finished: Boolean,
    /** Samo odbrojavanje ima "+15 s" i "Preskoči"; stoperica ("min") ih nema. */
    val countdown: Boolean,
    val event: TimerEventUi?,
)

fun restTimerUi(
    timer: RestTimerState,
    nowElapsed: Long,
    res: Resources,
): RestTimerUi {
    val state = clockState(timer.clock, nowElapsed)
    val hold = timer.variant == RestVariant.HOLD
    val title =
        timer.title.ifBlank {
            res.getString(
                if (hold) R.string.timer_hold_title else R.string.timer_rest_title,
            )
        }
    val hint = if (timer.upTo) res.getString(R.string.timer_up_to_hint) else null
    return when (timer.clock.mode) {
        is ClockMode.Countdown -> {
            val finished = state.expired && !state.paused
            val remaining = state.remainingMs ?: 0L
            val event =
                when {
                    state.paused -> TimerEventUi("paused", res.getString(R.string.timer_event_paused))
                    finished ->
                        TimerEventUi(
                            "done",
                            res.getString(if (hold) R.string.timer_event_hold_done else R.string.timer_event_rest_done),
                        )
                    remaining in 1..LAST_SECONDS_MS ->
                        TimerEventUi("last", res.getString(R.string.timer_event_last_seconds))
                    else -> null
                }
            val clock = formatClock(if (finished) state.overtimeMs else remaining, roundUp = !finished)
            RestTimerUi(
                title = title,
                time = if (finished) res.getString(R.string.timer_overtime, clock) else clock,
                timeDescription =
                    if (finished) {
                        res.getString(R.string.timer_overtime_description, spokenDuration(res, state.overtimeMs / 1000))
                    } else {
                        spokenDuration(res, ceilSeconds(remaining))
                    },
                note = timer.note,
                hint = hint,
                paused = state.paused,
                finished = finished,
                countdown = true,
                event = event,
            )
        }

        else ->
            RestTimerUi(
                title = title,
                time = formatClock(state.elapsedMs),
                timeDescription = spokenDuration(res, state.elapsedMs / 1000),
                note = timer.note,
                hint = hint,
                paused = state.paused,
                finished = false,
                countdown = false,
                event = if (state.paused) TimerEventUi("paused", res.getString(R.string.timer_event_paused)) else null,
            )
    }
}

// ---------------------------------------------------------------------------
// EMOM
// ---------------------------------------------------------------------------

enum class EmomPhase { PREPARING, RUNNING, FINISHED }

data class EmomTimerUi(
    val title: String,
    /** "Krug 4 od 15". */
    val roundLabel: String,
    val time: String,
    val timeDescription: String,
    /** Vežba ili par u tekućem intervalu (u pripremi: prvi interval). */
    val exercise: String,
    val next: String?,
    val phase: EmomPhase,
    val paused: Boolean,
    /** 3, 2 ili 1 dok traje upozorenje pred sledeći interval; inače `null`. */
    val cueSeconds: Int?,
    val cueLabel: String?,
    /** Indeks tekućeg intervala u [EmomTimerState.intervals]. */
    val intervalIndex: Int,
    val checked: Int,
    val intervalCount: Int,
    val checkedLabel: String,
    val event: TimerEventUi?,
)

fun emomTimerUi(
    timer: EmomTimerState,
    nowElapsed: Long,
    res: Resources,
): EmomTimerUi {
    val state = clockState(timer.clock, nowElapsed)
    val count = timer.intervals.size
    val last = (count - 1).coerceAtLeast(0)
    val index = state.round.coerceIn(0, last)
    val preparing = state.startsInMs > 0
    val finished = state.expired && !state.paused && !preparing
    val phase =
        when {
            preparing -> EmomPhase.PREPARING
            finished -> EmomPhase.FINISHED
            else -> EmomPhase.RUNNING
        }
    val msLeft = if (preparing) state.startsInMs else state.remainingMs ?: 0L
    val seconds = ceilSeconds(msLeft)
    val cue = if (!state.paused && !finished && seconds in 1..CUE_SECONDS) seconds.toInt() else null
    val perRound = timer.perRound.coerceAtLeast(1)
    val blockIndex = timer.offset + index
    val roundNo = blockIndex / perRound + 1
    val roundsTotal = (timer.total + perRound - 1) / perRound
    val roundLabel = res.getString(R.string.timer_emom_round, roundNo, roundsTotal)
    val exercise =
        timer.intervals
            .getOrNull(index)
            ?.label
            .orEmpty()
    val next =
        timer.intervals
            .getOrNull(index + 1)
            ?.label
            ?.takeIf { it.isNotBlank() }
    val event =
        when {
            state.paused -> TimerEventUi("paused", res.getString(R.string.timer_event_paused))
            finished -> TimerEventUi("done", res.getString(R.string.timer_emom_done))
            phase == EmomPhase.RUNNING ->
                TimerEventUi("r$index", res.getString(R.string.timer_emom_round_event, roundLabel, exercise))
            else -> null
        }
    return EmomTimerUi(
        title = timer.title.ifBlank { res.getString(R.string.timer_emom_title) },
        roundLabel = roundLabel,
        time = if (finished) formatClock(0) else formatClock(msLeft, roundUp = true),
        timeDescription = if (finished) spokenDuration(res, 0) else spokenDuration(res, seconds),
        exercise = exercise,
        next = if (phase == EmomPhase.RUNNING) next else null,
        phase = phase,
        paused = state.paused,
        cueSeconds = cue,
        cueLabel = cue?.let { res.getString(R.string.timer_emom_cue, it) },
        intervalIndex = index,
        checked = timer.checked,
        intervalCount = count,
        checkedLabel = res.getString(R.string.timer_emom_checked, timer.checked, count),
        event = event,
    )
}

// ---------------------------------------------------------------------------
// Beep test
// ---------------------------------------------------------------------------

data class BeepTestUi(
    val title: String,
    /** Nivo u toku (1 pre prvog signala); nivo n traži n ponavljanja. */
    val level: Int,
    val levelLabel: String,
    val repsLabel: String,
    val time: String,
    val timeDescription: String,
    val preparing: Boolean,
    val paused: Boolean,
    val cueSeconds: Int?,
    val cueLabel: String?,
    /** Poslednji završeni nivo (rezultat ako se test sada prekine). */
    val completedLevel: Int,
    val completedLabel: String,
    val event: TimerEventUi?,
)

fun beepTestUi(
    timer: BeepTimerState,
    nowElapsed: Long,
    res: Resources,
): BeepTestUi {
    val state = clockState(timer.clock, nowElapsed)
    val preparing = state.startsInMs > 0
    val level = BeepTest.level(if (preparing) 0 else state.completedRounds)
    val completed = if (preparing) 0 else BeepTest.result(state.completedRounds)
    val msLeft = if (preparing) state.startsInMs else state.remainingMs ?: 0L
    val seconds = ceilSeconds(msLeft)
    val cue = if (!state.paused && seconds in 1..CUE_SECONDS) seconds.toInt() else null
    val repsRes = if (isSingular(level)) R.string.timer_beep_reps_one else R.string.timer_beep_reps_other
    val event =
        when {
            state.paused -> TimerEventUi("paused", res.getString(R.string.timer_event_paused))
            !preparing -> TimerEventUi("l$level", res.getString(R.string.timer_beep_level_event, level))
            else -> null
        }
    return BeepTestUi(
        title = timer.title.ifBlank { res.getString(R.string.timer_beep_title) },
        level = level,
        levelLabel = res.getString(R.string.timer_beep_level, level),
        repsLabel = res.getString(repsRes, level),
        time = formatClock(msLeft, roundUp = true),
        timeDescription = spokenDuration(res, seconds),
        preparing = preparing,
        paused = state.paused,
        cueSeconds = cue,
        cueLabel = cue?.let { res.getString(R.string.timer_beep_cue, it) },
        completedLevel = completed,
        completedLabel = res.getString(R.string.timer_beep_completed, completed),
        event = event,
    )
}
