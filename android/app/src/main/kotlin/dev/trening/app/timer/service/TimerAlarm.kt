package dev.trening.app.timer.service

import android.app.AlarmManager
import android.app.ForegroundServiceStartNotAllowedException
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat

/** Rezervno buđenje na kraju, i ponovni ulaz u servis ako je proces u međuvremenu ugašen. */
internal class TimerAlarm(
    private val context: Context,
) {
    private val alarms = requireNotNull(context.getSystemService(AlarmManager::class.java))
    private var scheduled: Scheduled? = null

    fun update(
        eventId: String?,
        endElapsed: Long?,
    ) {
        val next = if (eventId != null && endElapsed != null) Scheduled(eventId, endElapsed) else null
        if (next == scheduled) return
        scheduled?.let { alarms.cancel(pending(it.eventId)) }
        scheduled = null
        if (next == null || !alarms.canScheduleExactAlarms()) return
        try {
            alarms.setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                next.endElapsed,
                pending(next.eventId),
            )
            scheduled = next
        } catch (_: SecurityException) {
            // Servis i wake lock nastavljaju ako sistem promeni pristup alarmima baš pri zakazivanju.
        }
    }

    private fun pending(eventId: String): PendingIntent {
        val intent =
            Intent(context, TimerAlarmReceiver::class.java)
                .setAction(TimerService.ACTION_FIRE)
                .setData(Uri.fromParts("trening-timer", eventId, null))
                .putExtra(TimerService.EXTRA_EVENT_ID, eventId)
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    private data class Scheduled(
        val eventId: String,
        val endElapsed: Long,
    )
}

class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != TimerService.ACTION_FIRE) return
        val eventId = intent.getStringExtra(TimerService.EXTRA_EVENT_ID) ?: return
        val fire =
            Intent(context, TimerService::class.java)
                .setAction(TimerService.ACTION_FIRE)
                .putExtra(TimerService.EXTRA_EVENT_ID, eventId)
        try {
            ContextCompat.startForegroundService(context, fire)
        } catch (_: ForegroundServiceStartNotAllowedException) {
            // Van dozvoljenog exact alarm prozora ostaje primarni servisni tajmer.
        }
    }
}
