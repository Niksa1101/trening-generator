package dev.trening.app.lock

/**
 * Prati vidljivost aplikacije na glavnoj niti. Poslednji `onStop` odmah beleži odlazak u pozadinu,
 * a prvi `onStart` proverava istek pre prikaza sadržaja. Rotacija zadržava otvorenu sesiju.
 */
internal class AutoLockObserver(
    private val manager: () -> SessionManager,
) {
    private var startedActivities = 0

    fun onStart() {
        startedActivities += 1
        if (startedActivities == 1) manager().onProcessStarted()
    }

    fun onStop(changingConfigurations: Boolean) {
        startedActivities -= 1
        if (startedActivities == 0 && !changingConfigurations) manager().onProcessStopped()
    }
}
