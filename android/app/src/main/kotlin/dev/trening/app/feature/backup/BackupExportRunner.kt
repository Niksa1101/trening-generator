package dev.trening.app.feature.backup

import dev.trening.app.notification.BackupAlerts
import dev.trening.data.prefs.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Jedini ulaz za izvoz backupa (ručni, kartica "fajl po fajl", worker): jedan izvoz u jednom trenutku (Argon2id traži
 * 64 MiB, a fajlovi se imenuju po minutu), posao radi u opsegu procesa pa ga zaključavanje ekrana ne otkazuje, a
 * posle ishoda dopunjuje [ExportBackupUseCase]:
 * - uspeh: briše obaveštenja o backupu; za [BackupDestination.Document] pamti lokaciju za sledeći picker;
 * - neuspeh zakazanog izvoza: obaveštenje sa razlogom (ručni neuspeh vidi korisnik na ekranu).
 */
class BackupExportRunner(
    private val export: ExportBackupUseCase,
    private val preferences: AppPreferences,
    private val alerts: BackupAlerts,
    private val scope: CoroutineScope,
) {
    private val lock = Mutex()
    private val mutableRunning = MutableStateFlow(false)

    /** `true` dok izvoz traje (ekran isključuje dugmad). */
    val running: StateFlow<Boolean> = mutableRunning.asStateFlow()

    suspend fun run(
        destination: BackupDestination? = null,
        trigger: BackupTrigger = BackupTrigger.MANUAL,
    ): BackupResult = scope.async { runLocked(destination, trigger) }.await()

    private suspend fun runLocked(
        destination: BackupDestination?,
        trigger: BackupTrigger,
    ): BackupResult =
        lock.withLock {
            mutableRunning.value = true
            try {
                val result = export.export(destination, trigger)
                afterExport(result, destination, trigger)
                result
            } finally {
                mutableRunning.value = false
            }
        }

    private suspend fun afterExport(
        result: BackupResult,
        destination: BackupDestination?,
        trigger: BackupTrigger,
    ) {
        when (result) {
            is BackupResult.Success -> {
                alerts.clear()
                if (destination is BackupDestination.Document) preferences.setBackupLastLocationUri(destination.uri)
            }
            is BackupResult.Failure -> if (trigger == BackupTrigger.SCHEDULED) alerts.failed(result.reason.code)
            BackupResult.Locked -> Unit
        }
    }
}
