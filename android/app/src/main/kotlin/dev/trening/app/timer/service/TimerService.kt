package dev.trening.app.timer.service

import android.Manifest
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.trening.app.TreningApp
import dev.trening.app.timer.logic.ActiveTimer
import dev.trening.app.timer.logic.ClockMode
import dev.trening.app.timer.logic.Cue
import dev.trening.app.timer.logic.CueTone
import dev.trening.app.timer.logic.clockState
import dev.trening.app.timer.logic.upcomingCues
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class TimerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app get() = (application as TreningApp).container
    private val controller get() = app.timerController
    private val notifications by lazy { TimerNotifications(this) }
    private val notificationManager by lazy { NotificationManagerCompat.from(this) }
    private val alarm by lazy { TimerAlarm(this) }
    private val power by lazy { requireNotNull(getSystemService(PowerManager::class.java)) }
    private val wakeLock by lazy {
        power
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:workout-timer")
            .apply { setReferenceCounted(false) }
    }

    private var observer: Job? = null
    private var schedule: Job? = null
    private var latestStartId = 0
    private var cueTimer: String? = null
    private val played = mutableSetOf<String>()

    override fun onCreate() {
        super.onCreate()
        showForeground(controller.runtime.value)
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        latestStartId = startId
        scope.launch {
            controller.restore()
            val eventId = intent?.getStringExtra(EXTRA_EVENT_ID)
            when (intent?.action) {
                ACTION_FIRE -> eventId?.let { finishTimer(it) }
                ACTION_EXTEND -> eventId?.let { controller.extend(it) }
                ACTION_PAUSE -> eventId?.let { controller.pauseOrResume(it) }
                ACTION_SKIP -> eventId?.let { controller.skip(it) }
            }
            if (observer == null) {
                observer = scope.launch { controller.runtime.collect(::update) }
            } else if (!controller.runtime.value.running) {
                stopWhenIdle()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    private fun update(run: TimerRun) {
        schedule?.cancel()
        if (!run.running) {
            stopWhenIdle()
            return
        }

        val timer = run.timer
        if (cueTimer != run.eventId) {
            played.clear()
            cueTimer = run.eventId
        }
        showForeground(run)
        if (timer == null || timer.clock.paused || run.finished) {
            alarm.update(null, null)
            releaseWakeLock()
            schedule =
                scope.launch {
                    val idleAt = run.idleSince ?: return@launch
                    val idleDeadline = idleAt.elapsedMs + TimerController.IDLE_TIMEOUT_MS
                    delay((idleDeadline - controller.now().elapsedMs).coerceAtLeast(0))
                    controller.tick()
                }
            return
        }

        val end = timer.endElapsed()
        val remaining = end?.let { it - controller.now().elapsedMs }
        alarm.update(run.eventId, end?.takeIf { remaining != null && remaining > 0 })
        when {
            remaining != null && remaining > 0 -> wakeLock.acquire(remaining + WAKE_LOCK_GRACE_MS)
            timer.clock.mode !is ClockMode.Interval -> releaseWakeLock()
        }
        schedule = scope.launch { drive(run, timer, end) }
    }

    private fun stopWhenIdle() {
        alarm.update(null, null)
        releaseWakeLock()
        if (stopSelfResult(latestStartId)) stopForeground(STOP_FOREGROUND_REMOVE)
    }

    /** Čeka stvarni sledeći signal, bez brojanja tikova ili osvežavanja notifikacije svake sekunde. */
    private suspend fun drive(
        run: TimerRun,
        timer: ActiveTimer,
        end: Long?,
    ) {
        if (timer.clock.mode == ClockMode.Stopwatch) return
        while (controller.runtime.value == run) {
            val now = controller.now().elapsedMs
            if (end != null && now >= end) {
                // Promena stanja završetka otkazuje ovaj raspored, pa se signal isporučuje odvojeno.
                run.eventId?.let { scope.launch { finishTimer(it) } }
                return
            }
            val state = clockState(timer.clock, now)
            val remaining = state.startsInMs + (state.remainingMs ?: 0L)
            if (end == null) wakeLock.acquire(remaining + WAKE_LOCK_GRACE_MS)

            val next =
                upcomingCues(timer.clock, now - CUE_LATENESS_MS, remaining + CUE_LATENESS_MS)
                    .filter { it.tone != CueTone.END && it.keyFor(timer) !in played }
                    .minByOrNull(Cue::atElapsed)
            val at = next?.atElapsed ?: end ?: now + remaining
            delay((at - now).coerceAtLeast(0))
            if (next != null && controller.runtime.value == run) {
                played += next.keyFor(timer)
                if (controller.now().elapsedMs - at <= CUE_LATENESS_MS) signal(next.tone)
            }
        }
    }

    private fun Cue.keyFor(timer: ActiveTimer): String {
        val durationMs = (timer.clock.mode as? ClockMode.Countdown)?.durationMs
        return "$durationMs:$key"
    }

    private suspend fun finishTimer(eventId: String) {
        if (!controller.fire(eventId)) return
        signal(CueTone.END)
        if (!power.isInteractive && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationManager.notify(ALERT_ID, notifications.alert())
        }
    }

    private fun signal(tone: CueTone) {
        app.timerSound.play(tone)
        app.timerVibration.vibrate(tone)
    }

    private fun showForeground(run: TimerRun) {
        ServiceCompat.startForeground(
            this,
            ONGOING_ID,
            notifications.ongoing(run.timer, controller.now(), run.eventId),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
    }

    private fun releaseWakeLock() {
        if (wakeLock.isHeld) wakeLock.release()
    }

    companion object {
        const val ACTION_FIRE = "dev.trening.timer.FIRE"
        const val EXTRA_EVENT_ID = "eventId"
        internal const val ACTION_START_SESSION = "dev.trening.timer.START_SESSION"
        internal const val ACTION_EXTEND = "dev.trening.timer.EXTEND"
        internal const val ACTION_PAUSE = "dev.trening.timer.PAUSE"
        internal const val ACTION_SKIP = "dev.trening.timer.SKIP"
        private const val ONGOING_ID = 101
        private const val ALERT_ID = 102
        private const val WAKE_LOCK_GRACE_MS = 30_000L
        private const val CUE_LATENESS_MS = 250L
    }
}
