package dev.trening.app.feature.backup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.data.backup.PasswordCheck
import dev.trening.data.db.dao.AuditDao
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.prefs.BackupMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Poruka o poslednjoj radnji na ekranu Backup; nikad ne nosi lozinku. */
internal sealed interface BackupNotice {
    data class Exported(
        val fileName: String,
    ) : BackupNotice

    data class ExportFailed(
        val reasonCode: String,
        val fileName: String?,
    ) : BackupNotice

    /** Zaključavanje je zaustavilo izvoz pre početka (`backupDue` je postavljen). */
    data object ExportLocked : BackupNotice

    data object PasswordSaved : BackupNotice

    data class PasswordRejected(
        val check: PasswordCheck,
    ) : BackupNotice

    /** Potvrda identiteta je otkazana; ništa nije promenjeno. */
    data object PasswordNotConfirmed : BackupNotice

    /** Ključ ili fajlovi lozinke nisu dostupni; prethodno stanje je vraćeno. */
    data object PasswordFailed : BackupNotice

    data object FolderSaved : BackupNotice

    data object FolderNotSaved : BackupNotice
}

internal data class BackupUiState(
    /** `null` dok se činjenice ne učitaju. */
    val snapshot: BackupSnapshot? = null,
    val running: Boolean = false,
    val notice: BackupNotice? = null,
    /** Čeka se potvrda identiteta i upis lozinke. */
    val savingPassword: Boolean = false,
    /** Ekran treba da otvori picker za novi fajl (jednom, pa [BackupViewModel.documentRequestHandled]). */
    val documentRequest: BackupDocumentRequest? = null,
)

/**
 * Ekran Backup (PRD F11, F12): folder ili "fajl po fajl", backup lozinka, nedeljni automatski backup, "Napravi backup
 * sada" i status poslednjeg backupa. Izvoz ide kroz [BackupExportRunner], pa ga zaključavanje ekrana ne prekida.
 */
internal class BackupViewModel(
    private val preferences: AppPreferences,
    private val status: BackupStatusReader,
    private val runner: BackupExportRunner,
    private val scheduler: (Boolean) -> Unit,
    private val changePassword: ChangeBackupPasswordUseCase,
    private val auditDao: () -> AuditDao?,
    private val folders: FolderAccess,
    private val documents: BackupDocuments,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    /** Obrazac lozinke živi koliko ViewModel; briše se kad je lozinka sačuvana. */
    val passwordForm = BackupPasswordFormState()

    private val local = MutableStateFlow(BackupUiState())
    private val reload = MutableStateFlow(0)

    private val snapshot: StateFlow<BackupSnapshot?> =
        merge(
            reload.map { },
            preferences.lastBackupAttempt.map { },
            preferences.lastBackupSuccess.map { },
            preferences.backupFolderUri.map { },
            preferences.backupMode.map { },
            preferences.backupAutoEnabled.map { },
            preferences.backupDue.map { },
        ).onStart { emit(Unit) }
            .map { facts() }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val state: StateFlow<BackupUiState> =
        combine(local, snapshot, runner.running) { current, facts, running ->
            current.copy(snapshot = facts, running = running)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, BackupUiState())

    private suspend fun facts(): BackupSnapshot = withContext(io) { status.read() }

    fun setMode(mode: BackupMode) {
        viewModelScope.launch { preferences.setBackupMode(mode) }
    }

    fun setAutomatic(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setBackupAutoEnabled(enabled)
            scheduler(enabled)
        }
    }

    /** Izabran folder (`null` = odustajanje). Trajna dozvola se uzima pre upisa; bez nje se folder ne pamti. */
    fun folderPicked(uri: String?) {
        if (uri == null) return
        viewModelScope.launch {
            val previous = facts().folderUri
            if (withContext(io) { folders.persist(uri) }) {
                preferences.setBackupFolderUri(uri)
                if (previous != null && previous != uri) withContext(io) { folders.release(previous) }
                notice(BackupNotice.FolderSaved)
            } else {
                notice(BackupNotice.FolderNotSaved)
            }
        }
    }

    /**
     * "Napravi backup sada": u folder režimu sa izabranim folderom odmah, inače traži picker za novi fajl
     * ([BackupUiState.documentRequest]).
     */
    fun makeBackupNow() {
        viewModelScope.launch {
            val current = facts()
            if (current.mode == BackupMode.FOLDER && current.folderUri != null) {
                report(runner.run(null, BackupTrigger.MANUAL))
            } else {
                local.update { it.copy(documentRequest = documents.request()) }
            }
        }
    }

    fun documentRequestHandled() {
        local.update { it.copy(documentRequest = null) }
    }

    /** Dokument iz pickera ([BackupDestination.Document]); `null` = odustajanje. */
    fun documentPicked(uri: String?) {
        documentRequestHandled()
        if (uri == null) return
        viewModelScope.launch { report(runner.run(BackupDestination.Document(uri), BackupTrigger.MANUAL)) }
    }

    /** Čuva lozinku iz obrasca posle jedne potvrde identiteta; obrazac se briše samo kad je lozinka sačuvana. */
    fun savePassword(authenticator: CipherAuthenticator) {
        if (local.value.savingPassword) return
        val password = passwordForm.password
        val confirmation = passwordForm.confirmation
        local.update { it.copy(savingPassword = true, notice = null) }
        viewModelScope.launch {
            val result = changePassword.change(password, confirmation, authenticator, auditDao())
            val notice =
                when (result) {
                    PasswordChangeResult.Changed -> {
                        passwordForm.clear()
                        BackupNotice.PasswordSaved
                    }
                    is PasswordChangeResult.Rejected -> BackupNotice.PasswordRejected(result.check)
                    PasswordChangeResult.NotAuthenticated -> BackupNotice.PasswordNotConfirmed
                    is PasswordChangeResult.KeyUnavailable, PasswordChangeResult.StorageFailed ->
                        BackupNotice.PasswordFailed
                }
            local.update { it.copy(savingPassword = false, notice = notice) }
            reload.update { it + 1 }
        }
    }

    fun dismissNotice() {
        local.update { it.copy(notice = null) }
    }

    private fun report(result: BackupResult) {
        notice(
            when (result) {
                is BackupResult.Success -> BackupNotice.Exported(result.fileName)
                is BackupResult.Failure -> BackupNotice.ExportFailed(result.reason.code, result.fileName)
                BackupResult.Locked -> BackupNotice.ExportLocked
            },
        )
        reload.update { it + 1 }
    }

    private fun notice(value: BackupNotice) {
        local.update { it.copy(notice = value) }
    }

    override fun onCleared() {
        passwordForm.clear()
    }
}
