package dev.trening.app.notification

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.trening.app.MainActivity
import dev.trening.app.R
import dev.trening.app.format.BackupText

/** Šta backup posao javlja korisniku kad aplikacija nije otvorena (TECH 7.5, 8.5). */
interface BackupAlerts {
    /** Izvoz nije uspeo; [reasonCode] je kod iz `BackupFailureReason`. */
    fun failed(reasonCode: String?)

    /** Nema uspešnog backupa više od 14 dana, ili nikad posle onboarding-a. */
    fun overdue(neverMade: Boolean)

    /** Backup posle ručnog izvoza ili restore-a i dalje traži podešavanje odredišta. */
    fun setupNeeded()

    /** Režim "fajl po fajl": backup je dospeo, jedan tap otvara aplikaciju (kartica na "Danas"). */
    fun fileDue()

    /** Backup je uspeo: sva obaveštenja o backupu nestaju. */
    fun clear()

    /** Opcioni podsetnici se gase odmah, status neuspeha se i dalje prikazuje. */
    fun clearReminders() = Unit
}

/**
 * Notifikacije backupa na kanalu `reminders` (TECH 8.5). Tekst je opšti: ništa o zdravlju, treningu ili bolu, samo
 * razlog iz [BackupText]. Svaka vrsta ima svoj stalni id, pa nova zamenjuje staru bez gomilanja i bez novog zvuka.
 * Bez dozvole za obaveštenja (`POST_NOTIFICATIONS`) ne radi ništa: isto upozorenje je i na "Danas".
 */
class BackupNotifier(
    private val context: Context,
) : BackupAlerts {
    override fun failed(reasonCode: String?) =
        post(
            id = ID_FAILED,
            title = context.getString(R.string.backup_notification_failed_title),
            text = BackupText.failureMessage(reasonCode),
        )

    override fun overdue(neverMade: Boolean) =
        post(
            id = ID_OVERDUE,
            title = context.getString(R.string.backup_notification_overdue_title),
            text = BackupText.overdueMessage(neverMade),
        )

    override fun setupNeeded() =
        post(
            id = ID_OVERDUE,
            title = context.getString(R.string.backup_notification_setup_title),
            text = context.getString(R.string.backup_notification_setup_text),
        )

    override fun fileDue() =
        post(
            id = ID_FILE_DUE,
            title = BackupText.FILE_DUE_TITLE,
            text = context.getString(R.string.backup_notification_file_due_text),
            action = ACTION_SAVE_BACKUP,
        )

    override fun clear() {
        clearReminders()
        NotificationManagerCompat.from(context).cancel(ID_FAILED)
    }

    override fun clearReminders() {
        val manager = NotificationManagerCompat.from(context)
        manager.cancel(ID_OVERDUE)
        manager.cancel(ID_FILE_DUE)
    }

    @SuppressLint("MissingPermission") // proverava se `areNotificationsEnabled()` (uključuje POST_NOTIFICATIONS)
    private fun post(
        id: Int,
        title: String,
        text: String,
        action: String? = null,
    ) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        val open =
            PendingIntent.getActivity(
                context,
                id,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .apply { if (action != null) setAction(action) },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val notification =
            NotificationCompat
                .Builder(context, NotificationChannels.Channel.REMINDERS.id)
                .setSmallIcon(R.drawable.ic_timer_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .privateWithPublicVersion(
                    context,
                    NotificationChannels.Channel.REMINDERS.id,
                    R.drawable.ic_timer_notification,
                    context.getString(R.string.reminder_notification_title),
                ).build()
        try {
            manager.notify(id, notification)
        } catch (_: SecurityException) {
            // dozvola opozvana između provere i objave; upozorenje ostaje na "Danas"
        }
    }

    private companion object {
        const val ID_FAILED = 7101
        const val ID_OVERDUE = 7102
        const val ID_FILE_DUE = 7103
    }
}
