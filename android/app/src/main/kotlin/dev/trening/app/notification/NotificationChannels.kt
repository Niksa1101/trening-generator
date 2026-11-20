package dev.trening.app.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.annotation.StringRes
import dev.trening.app.R

/**
 * Registar kanala notifikacija (TECH 8.5). Vidljivost na zaključanom ekranu se ne postavlja na
 * kanalu (sistem to ignoriše, odluka je korisnikova); zato svaka notifikacija sama postavlja
 * [privateWithPublicVersion]. Kanali se prave pri svakom startu procesa;
 * `createNotificationChannel` je idempotentan (postojeći kanal zadržava korisnikova podešavanja,
 * menja se samo ime i opis).
 */
class NotificationChannels(
    private val context: Context,
) {
    /** Jedan kanal: stalni id, važnost i srpski naziv/opis. */
    enum class Channel(
        val id: String,
        val importance: Int,
        @param:StringRes val nameRes: Int,
        @param:StringRes val descriptionRes: Int,
    ) {
        /** FGS notifikacija tajmera sa hronometrom i akcijama (T044). */
        TIMER_ONGOING(
            id = "timer_ongoing",
            importance = NotificationManager.IMPORTANCE_LOW,
            nameRes = R.string.common_channel_timer_ongoing_name,
            descriptionRes = R.string.common_channel_timer_ongoing_description,
        ),

        /** Kraj pauze pri isključenom ekranu; zvuk ide kroz SoundPool, kanal je bez zvuka (T044/T055). */
        TIMER_ALERT(
            id = "timer_alert",
            importance = NotificationManager.IMPORTANCE_HIGH,
            nameRes = R.string.common_channel_timer_alert_name,
            descriptionRes = R.string.common_channel_timer_alert_description,
        ),

        /** Check-in, jutarnji bol, backup (T084, T069); tekst nikad ne otkriva zdravstvene podatke. */
        REMINDERS(
            id = "reminders",
            importance = NotificationManager.IMPORTANCE_DEFAULT,
            nameRes = R.string.common_channel_reminders_name,
            descriptionRes = R.string.common_channel_reminders_description,
        ),
    }

    /** Pravi (ili osvežava) sve kanale; bezbedno je zvati više puta. */
    fun ensureCreated() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channels =
            Channel.entries.map { channel ->
                NotificationChannel(channel.id, context.getString(channel.nameRes), channel.importance).apply {
                    description = context.getString(channel.descriptionRes)
                    if (channel == Channel.TIMER_ALERT) setSound(null, null)
                }
            }
        manager.createNotificationChannels(channels)
    }
}
