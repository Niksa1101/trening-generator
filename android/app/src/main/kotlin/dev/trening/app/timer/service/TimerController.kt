package dev.trening.app.timer.service

import dev.trening.app.timer.logic.ActiveTimer
import dev.trening.app.timer.logic.ClockMode
import dev.trening.app.timer.logic.EmomTimerState
import dev.trening.app.timer.logic.Moment
import dev.trening.app.timer.logic.TimerClock
import dev.trening.app.timer.logic.countdownEndElapsed
import dev.trening.app.timer.logic.extendClock
import dev.trening.app.timer.logic.pauseClock
import dev.trening.app.timer.logic.resumeClock
import dev.trening.app.timer.logic.skipClock
import dev.trening.data.prefs.AppPreferences
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

internal data class TimerRun(
    val running: Boolean = false,
    val timer: ActiveTimer? = null,
    val eventId: String? = null,
    val idleSince: Moment? = null,
    val finished: Boolean = false,
)

/** Procesni tajmer. Servis i ekran dele isto stanje, bez zavisnosti od otvorene baze. */
class TimerController internal constructor(
    private val preferences: AppPreferences,
    private val now: () -> Moment,
    private val startService: () -> Unit,
) {
    private val mutex = Mutex()
    private val run = MutableStateFlow(TimerRun())
    private val timer = MutableStateFlow<ActiveTimer?>(null)
    private val running = MutableStateFlow(false)
    private var restored = false

    val state: StateFlow<ActiveTimer?> = timer.asStateFlow()
    val sessionRunning: StateFlow<Boolean> = running.asStateFlow()
    internal val runtime: StateFlow<TimerRun> = run.asStateFlow()
    internal val alarmEventId: String? get() = run.value.eventId

    fun now(): Moment = now.invoke()

    /** Zove se iz prvog plana kada počne trening, pre prvog pojedinačnog tajmera. */
    suspend fun startSession() =
        startInForeground { current ->
            if (current.running) current else TimerRun(running = true, idleSince = now())
        }

    /** Koristi se pri čekiranju serije ili početku intervala iz ekrana treninga. */
    suspend fun start(timer: ActiveTimer) =
        startInForeground {
            TimerRun(
                running = true,
                timer = timer,
                eventId = UUID.randomUUID().toString(),
                idleSince = if (timer.clock.paused) now() else null,
            )
        }

    suspend fun pauseOrResume(eventId: String? = null) =
        changeTimer(eventId) { current, timer, now ->
            if (current.finished || timer.endElapsed()?.let { it <= now.elapsedMs && !timer.clock.paused } == true) {
                return@changeTimer current
            }
            val clock = timer.clock
            current.copy(
                timer = timer.withClock(if (clock.paused) resumeClock(clock, now) else pauseClock(clock, now)),
                idleSince = if (clock.paused) null else now,
            )
        }

    suspend fun extend(eventId: String? = null) =
        changeTimer(eventId) { current, timer, now ->
            if (timer.clock.mode !is ClockMode.Countdown) return@changeTimer current
            // Kada je tajmer već završen, +15 s počinje od sada, čak i u prikazu prekoračenja.
            val expired = timer.endElapsed()?.let { it <= now.elapsedMs && !timer.clock.paused } == true
            if (current.finished || expired) {
                current.copy(
                    timer = timer.withClock(TimerClock.countdown(now, EXTENSION_MS)),
                    eventId = UUID.randomUUID().toString(),
                    idleSince = null,
                    finished = false,
                )
            } else {
                current.copy(timer = timer.withClock(extendClock(timer.clock, EXTENSION_MS)))
            }
        }

    suspend fun skip(eventId: String? = null) =
        changeTimer(eventId) { current, timer, now ->
            if (current.finished || timer.clock.mode !is ClockMode.Countdown) return@changeTimer current
            current.copy(timer = timer.withClock(skipClock(timer.clock, now)), idleSince = now, finished = true)
        }

    /** Gasi aktivan tajmer (EMOM završen, "Nisam stigao"), a sesija ostaje; servis se gasi posle mirovanja. */
    suspend fun stopTimer(eventId: String? = null) =
        changeTimer(eventId) { current, _, now ->
            current.copy(timer = null, eventId = null, idleSince = now, finished = false)
        }

    /** Ekran EMOM-a: intervali do [intervalIndex] (uključivo) su čekirani; broj se nikad ne smanjuje (T062). */
    suspend fun markEmomChecked(
        intervalIndex: Int,
        eventId: String? = null,
    ) = changeTimer(eventId) { current, timer, _ ->
        if (timer !is EmomTimerState || timer.checked > intervalIndex) return@changeTimer current
        current.copy(timer = timer.copy(checked = intervalIndex + 1))
    }

    suspend fun endSession() {
        mutex.withLock {
            restored = true
            save(TimerRun())
        }
    }

    internal suspend fun endSessionIf(matches: (ActiveTimer?) -> Boolean) {
        mutex.withLock {
            if (run.value.running && matches(run.value.timer)) save(TimerRun())
        }
    }

    internal suspend fun restore() {
        mutex.withLock { restoreLocked() }
    }

    internal suspend fun tick() {
        mutex.withLock {
            val idleSince = run.value.idleSince ?: return
            if (now().elapsedMs - idleSince.elapsedMs >= IDLE_TIMEOUT_MS) save(TimerRun())
        }
    }

    /** Zakašneli/stari alarm i istovremeni pozivi sa servisa ne ponavljaju signal. */
    internal suspend fun fire(eventId: String): Boolean =
        mutex.withLock {
            val current = run.value
            val timer = current.timer ?: return false
            if (current.finished || current.eventId != eventId || timer.clock.paused) return false
            val end = timer.endElapsed() ?: return false
            val now = now()
            if (end > now.elapsedMs) return false

            save(current.copy(idleSince = Moment(end, now.wallMs - (now.elapsedMs - end)), finished = true))
        }

    private suspend fun changeTimer(
        eventId: String?,
        change: (TimerRun, ActiveTimer, Moment) -> TimerRun,
    ) {
        mutex.withLock {
            val current = run.value
            val active = current.timer ?: return
            if (eventId != null && eventId != current.eventId) return
            val next = change(current, active, now())
            if (next != current) save(next)
        }
    }

    private suspend fun startInForeground(nextRun: (TimerRun) -> TimerRun) {
        mutex.withLock {
            restoreLocked()
            val previous = run.value
            val next = nextRun(previous)
            if (next != previous) save(next)
            try {
                startService()
            } catch (failure: RuntimeException) {
                if (next != previous) save(previous)
                throw failure
            }
        }
    }

    private suspend fun restoreLocked() {
        if (restored) return
        val saved = preferences.timerState.first()
        val recovered = saved?.restore(now())
        if (saved != null && recovered == null) {
            save(TimerRun())
        } else if (recovered != null) {
            publish(recovered)
        }
        restored = true
    }

    private suspend fun save(value: TimerRun): Boolean =
        withContext(NonCancellable) {
            val persisted =
                try {
                    preferences.setTimerState(value.toPreferences())
                    true
                } catch (_: IOException) {
                    false
                }
            // Prikaz ostaje tačan u procesu; signal kraja zahteva trajan upis radi deduplikacije.
            publish(value)
            persisted
        }

    private fun publish(value: TimerRun) {
        timer.value = value.timer
        running.value = value.running
        run.value = value
    }

    internal companion object {
        const val IDLE_TIMEOUT_MS = 15 * 60_000L
        private const val EXTENSION_MS = 15_000L
    }
}

internal fun ActiveTimer.endElapsed(): Long? =
    when (val mode = clock.mode) {
        is ClockMode.Countdown -> countdownEndElapsed(clock)
        is ClockMode.Interval -> mode.rounds?.let { clock.startElapsed + clock.pausedMs + it * mode.intervalMs }
        ClockMode.Stopwatch -> null
    }
