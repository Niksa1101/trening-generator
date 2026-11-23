package dev.trening.app.feature.kljuc

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.data.security.DbOpenFailure
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Poruka o neuspehu na `KljucNevazi`; svaka kaže i da li je ostalo sve kako je bilo. */
internal enum class KljucNevaziMessage {
    WRONG_PASSWORD,
    NO_ESCROW,
    UNREADABLE,
    NOT_AUTHENTICATED,
    KEY_MISMATCH,
    KEYSTORE,
    BUSY,
    ERASE_DATABASE,
    ERASE_KEYS,
}

internal data class KljucNevaziUiState(
    /** Dok traje otključavanje ili brisanje, dugmad su isključena. */
    val working: Boolean = false,
    val message: KljucNevaziMessage? = null,
)

/**
 * Stanje ekrana `KljucNevazi` (T070). Živi u posebnom skladištu kapije ([RecoveryStoreHolder]), jer sesije nema.
 * Lozinka je samo u memoriji i briše se čim više ne treba.
 */
internal class KljucNevaziViewModel(
    private val useCase: KljucNevaziUseCase,
    private val failure: DbOpenFailure,
) : ViewModel() {
    private val mutableState = MutableStateFlow(KljucNevaziUiState())
    val state: StateFlow<KljucNevaziUiState> = mutableState.asStateFlow()

    var password: String by mutableStateOf("")
        private set

    fun onPasswordChange(value: String) {
        password = value
    }

    /** Opcija (a): lozinka za backup. Uspeh menja stanje kapije u otključano, pa ekran nestaje. */
    fun unlockWithPassword(authenticator: CipherAuthenticator) {
        val typed = password
        if (typed.isEmpty() || mutableState.value.working) return
        mutableState.value = KljucNevaziUiState(working = true)
        viewModelScope.launch {
            val result = useCase.unlockWithPassword(typed, authenticator)
            if (result == PasswordUnlockResult.Opened) {
                password = ""
                return@launch
            }
            mutableState.value = KljucNevaziUiState(message = result.toMessage())
        }
    }

    /** Opcija (c): [typed] je ono što je korisnik ukucao u dijalogu. */
    fun startOver(typed: String) {
        if (mutableState.value.working) return
        mutableState.value = KljucNevaziUiState(working = true)
        viewModelScope.launch {
            val message =
                when (val result = useCase.startOver(typed, failure)) {
                    StartOverResult.Started -> return@launch
                    StartOverResult.NotConfirmed, StartOverResult.NotAllowed -> null
                    StartOverResult.Busy -> KljucNevaziMessage.BUSY
                    is StartOverResult.Failed ->
                        if (result.outcome == EraseOutcome.DATABASE_NOT_DELETED) {
                            KljucNevaziMessage.ERASE_DATABASE
                        } else {
                            KljucNevaziMessage.ERASE_KEYS
                        }
                }
            mutableState.value = KljucNevaziUiState(message = message)
        }
    }

    fun dismissMessage() {
        mutableState.value = mutableState.value.copy(message = null)
    }

    override fun onCleared() {
        password = ""
    }

    private fun PasswordUnlockResult.toMessage(): KljucNevaziMessage? =
        when (this) {
            PasswordUnlockResult.Opened -> null
            PasswordUnlockResult.WrongPassword -> KljucNevaziMessage.WRONG_PASSWORD
            PasswordUnlockResult.NoEscrow -> KljucNevaziMessage.NO_ESCROW
            PasswordUnlockResult.Unreadable -> KljucNevaziMessage.UNREADABLE
            PasswordUnlockResult.NotAuthenticated -> KljucNevaziMessage.NOT_AUTHENTICATED
            PasswordUnlockResult.Busy -> KljucNevaziMessage.BUSY
            is PasswordUnlockResult.Failed ->
                when (failure) {
                    DbOpenFailure.WrongKey, DbOpenFailure.DatabaseCorrupt, DbOpenFailure.SchemaMismatch ->
                        KljucNevaziMessage.KEY_MISMATCH
                    else -> KljucNevaziMessage.KEYSTORE
                }
        }
}
