package dev.trening.app.feature.istorija

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.data.repo.HistoryOverview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

internal sealed interface IstorijaContent {
    data object Loading : IstorijaContent

    data object Unavailable : IstorijaContent

    data class Loaded(
        val overview: HistoryOverview,
    ) : IstorijaContent
}

internal class IstorijaViewModel(
    source: Flow<HistoryOverview>,
) : ViewModel() {
    val content =
        source
            .map<HistoryOverview, IstorijaContent> { IstorijaContent.Loaded(it) }
            .catch { emit(IstorijaContent.Unavailable) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), IstorijaContent.Loading)
}
