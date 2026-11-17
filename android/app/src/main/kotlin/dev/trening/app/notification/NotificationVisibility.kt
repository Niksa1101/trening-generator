package dev.trening.app.notification

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.core.app.NotificationCompat

/**
 * Notifikacija je na zaključanom ekranu privatna (TECH 6.6): sadržaj se ne vidi, a umesto njega
 * sistem prikazuje javnu verziju sa naslovom [publicTitle]. Naslov ne sme da sadrži zdravstvene
 * podatke (bol, lakat, povreda), samo opšti tekst (npr. ime aplikacije ili "Podsetnik").
 *
 * Kanal ne postavlja vidljivost (sistem je ignoriše za kanale koje pravi aplikacija), pa svaki
 * builder (tajmer T044, podsetnici T084) poziva ovo.
 */
fun NotificationCompat.Builder.privateWithPublicVersion(
    context: Context,
    channelId: String,
    @DrawableRes smallIcon: Int,
    publicTitle: CharSequence,
): NotificationCompat.Builder {
    val publicVersion =
        NotificationCompat
            .Builder(context, channelId)
            .setSmallIcon(smallIcon)
            .setContentTitle(publicTitle)
            .build()
    return setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(publicVersion)
}
