package dev.trening.app.lock

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/**
 * Veza `ProcessLifecycleOwner` -> [SessionManager] (TECH 6.2): `ON_STOP` pamti vreme odlaska u pozadinu,
 * `ON_START` zaključava posle isteka. [manager] se čita pri svakom događaju (kontejner se može zameniti u testu).
 */
class AutoLockObserver(
    private val manager: () -> SessionManager,
) : DefaultLifecycleObserver {
    override fun onStart(owner: LifecycleOwner) {
        manager().onProcessStarted()
    }

    override fun onStop(owner: LifecycleOwner) {
        manager().onProcessStopped()
    }
}
