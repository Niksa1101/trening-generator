package dev.trening.app.feature.backup

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.app.lock.CipherAuthenticator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant

/** Koraci ekrana "Vraćanje iz backupa" (PRD F12.7): fajl, lozinka, pregled, potvrda. */
internal sealed interface RestoreUiState {
    /** Izbor fajla; [error] je greška prethodnog pokušaja. */
    data class Idle(
        val error: RestoreError? = null,
    ) : RestoreUiState

    data object Inspecting : RestoreUiState

    /** Zaglavlje je ispravno; čeka se lozinka. [error] je `WRONG_PASSWORD_OR_CORRUPT` posle neuspelog pokušaja. */
    data class NeedsPassword(
        val createdAt: Instant,
        val schemaVersion: Int,
        val error: RestoreError? = null,
    ) : RestoreUiState

    /** Dešifrovanje, provera i privremena baza. */
    data object Working : RestoreUiState

    /** Pregled pre potvrde; [error] je neuspela potvrda (otkazan prompt) koja se može ponoviti. */
    data class Preview(
        val prepared: PreparedRestore,
        val error: RestoreError? = null,
    ) : RestoreUiState

    data object Restoring : RestoreUiState

    /** Konačan neuspeh: lokalni podaci su netaknuti. */
    data class Failed(
        val error: RestoreError,
    ) : RestoreUiState

    /** Zamena je gotova; ekran obično više ne postoji (sesija se zamenila). */
    data object Done : RestoreUiState
}

/**
 * [recreateKek]: restore iz `KljucNevazi` (T070) pravi nov Keystore ključ, jer stari više ne važi
 * ([RestoreBackupUseCase.commit]); iz Podešavanja i pri prvom startu je `false`.
 */
internal class RestoreViewModel(
    private val restore: RestoreBackupUseCase,
    private val recreateKek: Boolean = false,
) : ViewModel() {
    private val mutableState = MutableStateFlow<RestoreUiState>(RestoreUiState.Idle())
    val state: StateFlow<RestoreUiState> = mutableState.asStateFlow()

    /** Lozinka iz polja; ne čuva se u saved state-u i briše se čim pripremi više ne treba. */
    var password: String by mutableStateOf("")
        private set

    private var pickedUri: String? = null
    private var inspected: RestoreUiState.NeedsPassword? = null

    fun onPasswordChange(value: String) {
        password = value
    }

    /** Rezultat sistemskog pickera; `null` je odustajanje. */
    fun filePicked(uri: Uri?) {
        if (uri == null || mutableState.value !is RestoreUiState.Idle) return
        val target = uri.toString()
        pickedUri = target
        password = ""
        mutableState.value = RestoreUiState.Inspecting
        viewModelScope.launch {
            mutableState.value =
                when (val result = restore.inspect(target)) {
                    is RestoreInspection.Ready ->
                        RestoreUiState.NeedsPassword(result.createdAt, result.schemaVersion).also { inspected = it }
                    is RestoreInspection.Failed -> RestoreUiState.Idle(result.error)
                }
        }
    }

    /** "Nastavi": dešifrovanje i provera. */
    fun continueWithPassword() {
        val target = pickedUri ?: return
        val header = inspected ?: return
        if (mutableState.value !is RestoreUiState.NeedsPassword || password.isEmpty()) return
        mutableState.value = RestoreUiState.Working
        viewModelScope.launch {
            mutableState.value =
                when (val result = restore.prepare(target, password)) {
                    is RestorePreparation.Ready -> {
                        password = ""
                        RestoreUiState.Preview(result.prepared)
                    }
                    is RestorePreparation.Failed ->
                        if (result.error == RestoreError.WRONG_PASSWORD_OR_CORRUPT) {
                            header.copy(error = result.error)
                        } else {
                            RestoreUiState.Failed(result.error)
                        }
                }
        }
    }

    /** "Vrati podatke": potvrda identiteta pa zamena. Posao radi u opsegu procesa, pa preživljava zaključavanje. */
    fun confirm(authenticator: CipherAuthenticator) {
        val preview = mutableState.value as? RestoreUiState.Preview ?: return
        mutableState.value = RestoreUiState.Restoring
        viewModelScope.launch {
            mutableState.value =
                when (val result = restore.commit(preview.prepared, authenticator, recreateKek)) {
                    RestoreCommit.Done -> RestoreUiState.Done
                    is RestoreCommit.Failed ->
                        if (result.error.keepsPreparation()) {
                            RestoreUiState.Preview(preview.prepared, result.error)
                        } else {
                            restore.discard(preview.prepared)
                            RestoreUiState.Failed(result.error)
                        }
                }
        }
    }

    /** "Odustani" posle pregleda: privremena baza i ključ nestaju. */
    fun cancelPreview() {
        val preview = mutableState.value as? RestoreUiState.Preview ?: return
        restore.discard(preview.prepared)
        mutableState.value = RestoreUiState.Idle()
    }

    /** "Pokušaj ponovo" / "Izaberi drugi fajl": nazad na izbor fajla. */
    fun reset() {
        if (mutableState.value is RestoreUiState.Working || mutableState.value is RestoreUiState.Restoring) return
        password = ""
        mutableState.value = RestoreUiState.Idle()
    }

    override fun onCleared() {
        restore.discardCurrent()
        password = ""
    }

    private fun RestoreError.keepsPreparation(): Boolean =
        this == RestoreError.NOT_AUTHENTICATED || this == RestoreError.KEY_UNAVAILABLE
}
