package dev.trening.app.feature.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import dev.trening.data.prefs.ReminderEntry
import dev.trening.data.prefs.ReminderKind
import dev.trening.data.prefs.ReminderPlan
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

internal const val ACTION_FIRE_REMINDER = "dev.trening.action.FIRE_REMINDER"
internal const val EXTRA_REMINDER_KIND = "reminder_kind"
internal const val EXTRA_REMINDER_TIME = "reminder_time"

/** Dve vrste alarma, najviše po jedan termin vrste dnevno. Nema tačnih alarma ni podataka iz baze u Intent-u. */
internal class AlarmScheduler(
    private val context: Context,
) {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    fun update(
        previous: ReminderPlan,
        next: ReminderPlan,
        now: Instant,
        zone: ZoneId,
        rescheduleFuture: Boolean = false,
    ) {
        val previousZone = previous.zoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zone
        val oldAlarms = previous.entries.filter { it.kind in SCHEDULED_KINDS }.toSet()
        val newAlarms = next.entries.filter { it.kind in SCHEDULED_KINDS }.toSet()
        for (removed in oldAlarms - newAlarms) {
            cancel(removed.kind, localDate(removed, previousZone).dayOfWeek.value)
        }

        val today = LocalDate.ofInstant(now, zone)
        val through = today.plusDays(REMINDER_WINDOW_DAYS - 1)
        for (entry in newAlarms) {
            val date = localDate(entry, zone)
            // Već zakazan termin Android može još da isporuči unutar prozora posle početka.
            if (entry.atEpochMs <= now.toEpochMilli() || date !in today..through) continue
            val dayOfWeek = date.dayOfWeek.value
            if (rescheduleFuture || entry !in oldAlarms ||
                alarmIntent(entry.kind, dayOfWeek, PendingIntent.FLAG_NO_CREATE) == null
            ) {
                val request =
                    requireNotNull(alarmIntent(entry.kind, dayOfWeek, PendingIntent.FLAG_UPDATE_CURRENT, entry))
                alarmManager.setWindow(AlarmManager.RTC_WAKEUP, entry.atEpochMs, WINDOW_MS, request)
            }
        }
    }

    fun cancelAll() {
        for (kind in SCHEDULED_KINDS) {
            for (dayOfWeek in 1..7) {
                cancel(kind, dayOfWeek)
            }
        }
    }

    private fun cancel(
        kind: ReminderKind,
        dayOfWeek: Int,
    ) {
        alarmIntent(kind, dayOfWeek, PendingIntent.FLAG_NO_CREATE)?.let {
            alarmManager.cancel(it)
            it.cancel()
        }
    }

    private fun alarmIntent(
        kind: ReminderKind,
        dayOfWeek: Int,
        flags: Int,
        entry: ReminderEntry? = null,
    ): PendingIntent? {
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE_REMINDER)
        if (entry != null) {
            intent.putExtra(EXTRA_REMINDER_KIND, entry.kind.name)
            intent.putExtra(EXTRA_REMINDER_TIME, entry.atEpochMs)
        }
        val requestCode = 8000 + SCHEDULED_KINDS.indexOf(kind) * 7 + dayOfWeek
        return PendingIntent.getBroadcast(context, requestCode, intent, flags or PendingIntent.FLAG_IMMUTABLE)
    }

    private companion object {
        val SCHEDULED_KINDS = listOf(ReminderKind.CHECK_IN, ReminderKind.MORNING_PAIN)
        val WINDOW_MS = TimeUnit.MINUTES.toMillis(10)
    }
}

private fun localDate(
    entry: ReminderEntry,
    zone: ZoneId,
): LocalDate = LocalDate.ofInstant(Instant.ofEpochMilli(entry.atEpochMs), zone)
