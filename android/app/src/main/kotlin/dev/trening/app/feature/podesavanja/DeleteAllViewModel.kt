package dev.trening.app.feature.podesavanja

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.app.feature.backup.BackupResult
import dev.trening.app.feature.kljuc.EraseOutcome
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.data.backup.BackupFailureReason
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Šta se desilo sa kopijom ponuđenom pre brisanja. */
internal sealed interface DeleteExport {
    data object None : DeleteExport

    data object Writing : DeleteExport

    data object Done : DeleteExport

    data class Failed(
        val reason: BackupFailureReason?,
    ) : DeleteExport
}

/**
 * Zašto brisanje nije završeno. Posle zatvaranja sesije ViewModel nestaje, pa [DATABASE_NOT_DELETED] i
 * [KEYS_NOT_DELETED] ekran retko stigne da prikaže (kapija već prikazuje zaključan ekran); podaci su tada netaknuti.
 */
internal enum class DeleteAllFailure {
    NOT_AUTHENTICATED,
    KEY_UNAVAILABLE,
    BUSY,
    DATABASE_NOT_DELETED,
    KEYS_NOT_DELETED,
}

/** Koraci "Obriši sve podatke": ponuda izvoza, potvrda (reč + biometrija), brisanje. */
internal sealed interface DeleteAllState {
    data object Idle : DeleteAllState

    /** Prvi dijalog: "Prvo sačuvaj kopiju?" ([export] je ishod ponuđenog backupa). */
    data class OfferingExport(
        val export: DeleteExport = DeleteExport.None,
    ) : DeleteAllState

    /** Drugi dijalog: upozorenje, kucanje "OBRIŠI", pa biometrija. */
    data object Confirming : DeleteAllState

    data object Deleting : DeleteAllState

    data class Failed(
        val reason: DeleteAllFailure,
    ) : DeleteAllState
}

/**
 * Stanje brisanja svih podataka (T070). Backup se piše kroz [exportBackup] u dokument koji je korisnik izabrao
 * (`ACTION_CREATE_DOCUMENT`); posle uspešnog brisanja sesija nestaje, pa nestaje i ovaj ViewModel.
 */
internal class DeleteAllViewModel(
    /** Use case se pravi tek pri potvrdi, da otvaranje ekrana ne diže sesiju, ključeve ni WorkManager. */
    private val delete: () -> DeleteAllDataUseCase,
    private val exportBackup: suspend (String) -> BackupResult,
    private val suggestedBackupName: () -> String,
) : ViewModel() {
    private val mutableState = MutableStateFlow<DeleteAllState>(DeleteAllState.Idle)
    val state: StateFlow<DeleteAllState> = mutableState.asStateFlow()

    fun suggestedBackupFileName(): String = suggestedBackupName()

    /** Dugme "Obriši sve podatke": prvo se nudi kopija. */
    fun start() {
        mutableState.update { if (it is DeleteAllState.Idle || it is DeleteAllState.Failed) offering() else it }
    }

    fun cancel() {
        mutableState.update { if (it is DeleteAllState.Deleting || isWriting(it)) it else DeleteAllState.Idle }
    }

    /** Rezultat pickera za šifrovani backup; `null` je odustajanje. */
    fun backupFilePicked(target: Uri?) {
        if (target == null || mutableState.value !is DeleteAllState.OfferingExport) return
        mutableState.value = DeleteAllState.OfferingExport(DeleteExport.Writing)
        viewModelScope.launch {
            val export =
                when (val result = exportBackup(target.toString())) {
                    is BackupResult.Success -> DeleteExport.Done
                    is BackupResult.Failure -> DeleteExport.Failed(result.reason)
                    BackupResult.Locked -> DeleteExport.Failed(null)
                }
            mutableState.update {
                if (it is DeleteAllState.OfferingExport) {
                    DeleteAllState.OfferingExport(
                        export,
                    )
                } else {
                    it
                }
            }
        }
    }

    /** "Nastavi": prelazi na potvrdu (sa ili bez kopije). Ne radi dok se backup piše. */
    fun continueToConfirmation() {
        mutableState.update {
            if (it is DeleteAllState.OfferingExport &&
                !isWriting(it)
            ) {
                DeleteAllState.Confirming
            } else {
                it
            }
        }
    }

    /** Drugi dijalog: [typed] je ukucana reč; biometrija sledi u [DeleteAllDataUseCase]. */
    fun confirm(
        typed: String,
        authenticator: CipherAuthenticator,
    ) {
        if (mutableState.value != DeleteAllState.Confirming) return
        mutableState.value = DeleteAllState.Deleting
        viewModelScope.launch {
            val failure =
                when (val result = delete().delete(typed, authenticator)) {
                    DeleteAllResult.Deleted -> return@launch
                    DeleteAllResult.NotConfirmed -> {
                        // Dijalog ne dozvoljava potvrdu bez reči; ostaje na potvrdi.
                        mutableState.value = DeleteAllState.Confirming
                        return@launch
                    }
                    DeleteAllResult.NotAuthenticated -> DeleteAllFailure.NOT_AUTHENTICATED
                    DeleteAllResult.KeyUnavailable -> DeleteAllFailure.KEY_UNAVAILABLE
                    DeleteAllResult.Busy -> DeleteAllFailure.BUSY
                    is DeleteAllResult.Failed ->
                        if (result.outcome == EraseOutcome.DATABASE_NOT_DELETED) {
                            DeleteAllFailure.DATABASE_NOT_DELETED
                        } else {
                            DeleteAllFailure.KEYS_NOT_DELETED
                        }
                }
            mutableState.value = DeleteAllState.Failed(failure)
        }
    }

    fun dismissFailure() {
        mutableState.update { if (it is DeleteAllState.Failed) DeleteAllState.Idle else it }
    }

    private fun offering() = DeleteAllState.OfferingExport()

    private fun isWriting(state: DeleteAllState): Boolean =
        state is DeleteAllState.OfferingExport && state.export == DeleteExport.Writing
}
