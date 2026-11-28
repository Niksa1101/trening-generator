package dev.trening.app.feature.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.trening.app.TreningApp
import dev.trening.app.log.Logx
import dev.trening.data.prefs.ReminderEntry
import dev.trening.data.prefs.ReminderKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.IOException

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION_FIRE_REMINDER) return
        val kind = ReminderKind.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_REMINDER_KIND) } ?: return
        val time = intent.getLongExtra(EXTRA_REMINDER_TIME, Long.MIN_VALUE)
        if (time == Long.MIN_VALUE) return
        launchReminderWork(context) { fire(ReminderEntry(kind, time)) }
    }
}

class ReminderRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action !in RESCHEDULE_ACTIONS) return
        launchReminderWork(context) { reschedule() }
    }

    private companion object {
        val RESCHEDULE_ACTIONS =
            setOf(
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
            )
    }
}

private fun BroadcastReceiver.launchReminderWork(
    context: Context,
    block: suspend ReminderCoordinator.() -> Unit,
) {
    val result = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
        try {
            (context.applicationContext as TreningApp).container.reminderCoordinator.block()
        } catch (_: IOException) {
            Logx.w("Reminders", "reminder_background_work_failed")
        } catch (cancelled: CancellationException) {
            // Mora pre RuntimeException grane: otkazivanje je njena podklasa.
            throw cancelled
        } catch (e: RuntimeException) {
            Logx.w("Reminders", "reminder_background_work_failed", e)
        } finally {
            result.finish()
        }
    }
}
