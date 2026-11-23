package dev.trening.app

import android.app.Application
import androidx.annotation.VisibleForTesting
import androidx.work.Configuration
import dev.trening.app.di.AppContainer
import dev.trening.app.lock.AutoLockObserver

/** Aplikacija: drži [AppContainer] (ručni DI, TECH 5.2), pravi kanale notifikacija i prati proces za auto-lock. */
class TreningApp :
    Application(),
    Configuration.Provider {
    private val defaultContainer: AppContainer by lazy { AppContainer(this) }

    @Volatile private var containerOverride: AppContainer? = null

    val container: AppContainer get() = containerOverride ?: defaultContainer

    internal val autoLockObserver = AutoLockObserver { container.sessionManager }

    /** Samo za testove: zamenjuje kontejner (npr. `SessionManager` sa lažnim opener-om); `null` vraća produkcijski. */
    @VisibleForTesting
    fun overrideContainer(value: AppContainer?) {
        containerOverride = value
    }

    /** WorkManager sa sopstvenom fabrikom (backup posao dobija pristup sesiji, TECH 5.2); podrazumevani init je isključen. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(container.backupWorkerFactory).build()

    override fun onCreate() {
        super.onCreate()
        container.notificationChannels.ensureCreated()
    }
}
