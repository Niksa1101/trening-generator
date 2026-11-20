package dev.trening.app

import android.app.Application
import androidx.annotation.VisibleForTesting
import dev.trening.app.di.AppContainer
import dev.trening.app.lock.AutoLockObserver

/** Aplikacija: drži [AppContainer] (ručni DI, TECH 5.2), pravi kanale notifikacija i prati proces za auto-lock. */
class TreningApp : Application() {
    private val defaultContainer: AppContainer by lazy { AppContainer(this) }

    @Volatile private var containerOverride: AppContainer? = null

    val container: AppContainer get() = containerOverride ?: defaultContainer

    internal val autoLockObserver = AutoLockObserver { container.sessionManager }

    /** Samo za testove: zamenjuje kontejner (npr. `SessionManager` sa lažnim opener-om); `null` vraća produkcijski. */
    @VisibleForTesting
    fun overrideContainer(value: AppContainer?) {
        containerOverride = value
    }

    override fun onCreate() {
        super.onCreate()
        container.notificationChannels.ensureCreated()
    }
}
