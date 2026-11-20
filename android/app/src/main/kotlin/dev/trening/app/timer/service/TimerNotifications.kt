package dev.trening.app.timer.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import dev.trening.app.MainActivity
import dev.trening.app.R
import dev.trening.app.notification.NotificationChannels.Channel
import dev.trening.app.notification.privateWithPublicVersion
import dev.trening.app.timer.logic.ActiveTimer
import dev.trening.app.timer.logic.ClockMode
import dev.trening.app.timer.logic.Moment
import dev.trening.app.timer.logic.clockState
import dev.trening.app.timer.logic.formatClock

internal class TimerNotifications(
    private val context: Context,
) {
    fun ongoing(
        activeTimer: ActiveTimer?,
        now: Moment,
        eventId: String?,
    ): Notification {
        val builder =
            builder(Channel.TIMER_ONGOING)
                .setContentTitle(context.getString(R.string.timer_public_title))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (activeTimer != null && eventId != null) {
            val clock = activeTimer.clock
            val state = clockState(clock, now.elapsedMs)
            val end = activeTimer.endElapsed()
            when {
                state.expired -> builder.setContentText(context.getString(R.string.timer_ended))
                state.paused -> {
                    val time = formatClock(state.remainingMs ?: state.elapsedMs, roundUp = state.remainingMs != null)
                    builder.setContentText(context.getString(R.string.timer_paused, time))
                }

                end != null ->
                    builder
                        .setShowWhen(true)
                        .setUsesChronometer(true)
                        .setChronometerCountDown(true)
                        .setWhen(now.wallMs + (end - now.elapsedMs))

                clock.mode == ClockMode.Stopwatch ->
                    builder
                        .setShowWhen(true)
                        .setUsesChronometer(true)
                        .setWhen(now.wallMs - state.elapsedMs)
            }
            if (clock.mode is ClockMode.Countdown) {
                builder.action(R.string.timer_extend, TimerService.ACTION_EXTEND, 1, eventId)
                if (!state.expired) builder.action(R.string.timer_skip, TimerService.ACTION_SKIP, 2, eventId)
            }
            if (!state.expired) {
                val label = if (state.paused) R.string.timer_resume else R.string.timer_pause
                builder.action(label, TimerService.ACTION_PAUSE, 3, eventId)
            }
        }
        return builder.build()
    }

    fun alert(): Notification =
        builder(Channel.TIMER_ALERT)
            .setContentTitle(context.getString(R.string.timer_ended))
            .setAutoCancel(true)
            .build()

    private fun builder(channel: Channel): NotificationCompat.Builder {
        val open = Intent(context, MainActivity::class.java)
        return NotificationCompat
            .Builder(context, channel.id)
            .setShowWhen(false)
            .setSmallIcon(R.drawable.ic_timer_notification)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE))
            .privateWithPublicVersion(
                context,
                channel.id,
                R.drawable.ic_timer_notification,
                context.getString(R.string.timer_public_title),
            )
    }

    private fun NotificationCompat.Builder.action(
        titleRes: Int,
        command: String,
        requestCode: Int,
        eventId: String,
    ) {
        val intent =
            Intent(context, TimerService::class.java)
                .setAction(command)
                .setData(Uri.fromParts("trening-timer", eventId, null))
                .putExtra(TimerService.EXTRA_EVENT_ID, eventId)
        val pending = PendingIntent.getService(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE)
        addAction(0, context.getString(titleRes), pending)
    }
}
