package dev.trening.app.feature.evaluacija

import kotlinx.coroutines.CancellationException

/** Greška postaje `null`, pa je ekran prikazuje umesto da aplikacija padne. Otkazivanje korutine prolazi dalje. */
internal suspend fun <T> attemptOrNull(action: suspend () -> T): T? =
    try {
        action()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
