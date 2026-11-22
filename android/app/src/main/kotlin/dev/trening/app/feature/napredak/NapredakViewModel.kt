package dev.trening.app.feature.napredak

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.data.progress.ProgressSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

internal sealed interface NapredakContent {
    data object Loading : NapredakContent

    data object Failed : NapredakContent

    data class Ready(
        val snapshot: ProgressSnapshot,
    ) : NapredakContent
}

/**
 * Stanje Napretka je baza (TECH 5.6): tok se osvežava kad se promeni neka od čitanih tabela. Neuspeh čitanja ne
 * ruši ekran i ništa se ne loguje (zdravstveni podaci); "Pokušaj ponovo" ponovo otvara tok.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class NapredakViewModel(
    source: () -> Flow<ProgressSnapshot>,
) : ViewModel() {
    private val attempt = MutableStateFlow(0)

    val content: StateFlow<NapredakContent> =
        attempt
            .flatMapLatest {
                // `flow { }` odlaže pravljenje toka: i neuspeh otvaranja baze završava kao `Failed`, ne kao pad.
                flow { emitAll(source()) }
                    .map<ProgressSnapshot, NapredakContent> { NapredakContent.Ready(it) }
                    .catch { emit(NapredakContent.Failed) }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), NapredakContent.Loading)

    fun retry() {
        attempt.value += 1
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
