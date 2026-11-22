package dev.trening.app.lock

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Odlaganje auto-locka dok traje trening sa tajmer servisom (TECH 6.2 izuzetak, T062). Aktivno je dok servis
 * radi ([sessionRunning]); gornju granicu od 3 h drži [LockPolicy.shouldAutoLock], a kraj treninga zaključava
 * odmah ako je app u pozadini ([SessionManager.onDeferralEnded]).
 */
internal class TrainingLockDeferral(
    private val sessionRunning: StateFlow<Boolean>,
) : LockDeferral {
    override fun isActive(): Boolean = sessionRunning.value

    companion object {
        /** Vezuje [manager] za tok `sessionRunning`; vraća posao koji prati kraj treninga. */
        fun install(
            manager: SessionManager,
            sessionRunning: StateFlow<Boolean>,
            scope: CoroutineScope,
        ): Job {
            manager.setLockDeferral(TrainingLockDeferral(sessionRunning))
            return scope.launch {
                var wasRunning = sessionRunning.value
                sessionRunning.collect { running ->
                    if (wasRunning && !running) manager.onDeferralEnded()
                    wasRunning = running
                }
            }
        }
    }
}
