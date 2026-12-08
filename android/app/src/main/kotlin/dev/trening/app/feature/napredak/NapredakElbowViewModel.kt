package dev.trening.app.feature.napredak

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Da li je lakat režim uključen (isti izvor kao nekadašnje dugme Lakat na Danas, D243).
 * Neuspeh čitanja samo skriva karticu;
 * ništa se ne loguje (zdravstveni podaci).
 */
internal class NapredakElbowViewModel(
    private val load: suspend () -> Boolean,
) : ViewModel() {
    private val state = MutableStateFlow(false)
    val elbowMode: StateFlow<Boolean> = state.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            state.value =
                try {
                    load()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (ignored: Exception) {
                    false
                }
        }
    }
}
