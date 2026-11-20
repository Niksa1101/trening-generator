package dev.trening.app.feature.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

internal sealed interface PlanContent<out T> {
    data object Loading : PlanContent<Nothing>

    data object Unavailable : PlanContent<Nothing>

    data class Loaded<T>(
        val value: T?,
    ) : PlanContent<T>
}

internal class PlanViewModel<T>(
    source: Flow<T?>,
) : ViewModel() {
    val content =
        source
            .map<T?, PlanContent<T>> { PlanContent.Loaded(it) }
            .catch { emit(PlanContent.Unavailable) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanContent.Loading)
}
