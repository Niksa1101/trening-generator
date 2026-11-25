package dev.trening.app.feature.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.trening.app.MainActivity
import dev.trening.app.R
import dev.trening.app.notification.NotificationChannels
import dev.trening.app.notification.privateWithPublicVersion
import dev.trening.data.prefs.ReminderKind

internal const val ACTION_OPEN_REMINDERS = "dev.trening.action.OPEN_REMINDERS"

internal class ReminderNotifier(
    private val context: Context,
) {
    private val manager = NotificationManagerCompat.from(context)
    private val channel = NotificationChannels.Channel.REMINDERS.id

    fun canNotify(): Boolean {
        val permission = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        return permission == PackageManager.PERMISSION_GRANTED &&
            manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    @SuppressLint("MissingPermission") // canNotify proverava runtime dozvolu, aplikaciju i kanal.
    fun post(kind: ReminderKind) {
        if (!canNotify()) return
        val (id, message) =
            when (kind) {
                ReminderKind.CHECK_IN -> CHECK_IN_ID to R.string.reminder_notification_check_in
                ReminderKind.MORNING_PAIN -> MORNING_ID to R.string.reminder_notification_morning
                ReminderKind.BACKUP_OVERDUE -> return // Zakazuje BackupJobs.
            }
        val open =
            PendingIntent.getActivity(
                context,
                id,
                Intent(context, MainActivity::class.java)
                    .setAction(ACTION_OPEN_REMINDERS)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val title = context.getString(R.string.reminder_notification_title)
        val notification =
            NotificationCompat
                .Builder(context, channel)
                .setSmallIcon(R.drawable.ic_timer_notification)
                .setContentTitle(title)
                .setContentText(context.getString(message))
                .setContentIntent(open)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .privateWithPublicVersion(context, channel, R.drawable.ic_timer_notification, title)
                .build()
        try {
            manager.notify(id, notification)
        } catch (_: SecurityException) {
            // Podešavanje je promenjeno između provere i objave; Danas može da prikaže podsetnik.
        }
    }

    fun clear(kind: ReminderKind) {
        when (kind) {
            ReminderKind.CHECK_IN -> manager.cancel(CHECK_IN_ID)
            ReminderKind.MORNING_PAIN -> manager.cancel(MORNING_ID)
            ReminderKind.BACKUP_OVERDUE -> Unit
        }
    }

    private companion object {
        const val CHECK_IN_ID = 7201
        const val MORNING_ID = 7202
    }
}
