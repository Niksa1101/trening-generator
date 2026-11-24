package dev.trening.app.feature.danas

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.app.feature.backup.BackupDestination
import dev.trening.app.feature.backup.BackupDocumentRequest
import dev.trening.app.feature.backup.BackupDocuments
import dev.trening.app.feature.backup.BackupExportRunner
import dev.trening.app.feature.backup.BackupResult
import dev.trening.app.feature.backup.BackupTrigger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed interface DanasContent {
    data object Loading : DanasContent

    data object Failed : DanasContent

    data class Ready(
        val data: DanasData,
    ) : DanasContent
}

/** Čuvanje nedeljnog backupa u režimu "fajl po fajl" sa kartice na "Danas" (T069). */
internal sealed interface DanasBackupSave {
    val isBusy: Boolean get() = this is Choosing || this is Picking || this is Saving

    data object Idle : DanasBackupSave

    /** Ekran treba da otvori picker (jednom); posle toga [DanasViewModel.backupDocumentPicked]. */
    data class Choosing(
        val request: BackupDocumentRequest,
    ) : DanasBackupSave

    /** Picker je otvoren i čeka se rezultat. */
    data object Picking : DanasBackupSave

    data object Saving : DanasBackupSave

    data class Failed(
        val reasonCode: String?,
    ) : DanasBackupSave
}

/**
 * Stanje "Danas" je baza: svako učitavanje čita sve ponovo (TECH 5.6), pa isto stanje vraća i novi proces.
 * Učitavanje koje je već u toku se ne ponavlja; prethodni prikaz ostaje dok novi ne stigne (bez treperenja).
 */
internal class DanasViewModel(
    private val loader: TodayLoader,
    private val backupDocuments: BackupDocuments? = null,
    private val backupRunner: BackupExportRunner? = null,
) : ViewModel() {
    private val mutableContent = MutableStateFlow<DanasContent>(DanasContent.Loading)
    val content: StateFlow<DanasContent> = mutableContent.asStateFlow()

    private val mutableBackupSave = MutableStateFlow<DanasBackupSave>(DanasBackupSave.Idle)
    val backupSave: StateFlow<DanasBackupSave> = mutableBackupSave.asStateFlow()

    private var job: Job? = null
    private var backupRequestJob: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        if (job?.isActive == true) return
        job =
            viewModelScope.launch {
                mutableContent.value =
                    try {
                        DanasContent.Ready(loader.load())
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: SQLiteException) {
                        keepOrFail()
                    } catch (_: IllegalStateException) {
                        keepOrFail()
                    }
            }
    }

    /** Dugme kartice "Sačuvaj backup": traži od ekrana picker sa datiranim imenom i poslednjom lokacijom. */
    fun saveBackup() {
        val documents = backupDocuments ?: return
        if (mutableBackupSave.value.isBusy || backupRequestJob?.isActive == true) return
        backupRequestJob =
            viewModelScope.launch {
                mutableBackupSave.value = DanasBackupSave.Choosing(documents.request())
            }
    }

    fun backupPickerLaunched() {
        if (mutableBackupSave.value is DanasBackupSave.Choosing) mutableBackupSave.value = DanasBackupSave.Picking
    }

    /** Rezultat pickera (`null` = odustajanje): upisuje backup u izabrani dokument i osvežava ekran. */
    fun backupDocumentPicked(uri: String?) {
        val runner = backupRunner
        if (uri == null || runner == null) {
            mutableBackupSave.value = DanasBackupSave.Idle
            return
        }
        mutableBackupSave.value = DanasBackupSave.Saving
        viewModelScope.launch {
            val result = runner.run(BackupDestination.Document(uri), BackupTrigger.MANUAL)
            mutableBackupSave.value =
                when (result) {
                    is BackupResult.Success -> DanasBackupSave.Idle
                    is BackupResult.Failure -> DanasBackupSave.Failed(result.reason.code)
                    BackupResult.Locked -> DanasBackupSave.Failed(null)
                }
            refresh()
        }
    }

    /** Neuspeh ne ruši prikaz ako već imamo podatke; ništa se ne loguje (zdravstveni podaci). */
    private fun keepOrFail(): DanasContent =
        mutableContent.value.takeIf { it is DanasContent.Ready } ?: DanasContent.Failed
}
