package dev.trening.app.feature.istorija

import dev.trening.app.di.SessionContainer

/** Zavisnosti Istorije (T065): samo čitanje iz baze, bez engine-a i bez sata. */
class IstorijaDependencies(
    session: SessionContainer,
) {
    val repository by lazy { session.historyRepository }
}
