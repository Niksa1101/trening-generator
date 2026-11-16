package dev.trening.app

import android.app.Application
import dev.trening.app.di.AppContainer

/** Aplikacija: drži [AppContainer] (ručni DI, TECH 5.2) i pri startu pravi kanale notifikacija. */
class TreningApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        container.notificationChannels.ensureCreated()
    }
}
