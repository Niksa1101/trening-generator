package dev.trening.app.feature.backup

import dev.trening.app.lock.LockState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Veže otključavanje za [BackupScheduler.onUnlocked] (TECH 7.4): pri svakom prelasku u `Unlocked` proverava da li je
 * backup dospeo i po potrebi pokreće jednokratan izvoz. Zaključavanje samo vraća stanje na "zaključano", bez posla.
 */
object BackupUnlockHook {
    fun install(
        state: StateFlow<LockState>,
        scope: CoroutineScope,
        scheduler: BackupScheduler,
    ): Job =
        scope.launch {
            state
                .map { it is LockState.Unlocked }
                .distinctUntilChanged()
                .collect { unlocked -> if (unlocked) scheduler.onUnlocked() }
        }
}
