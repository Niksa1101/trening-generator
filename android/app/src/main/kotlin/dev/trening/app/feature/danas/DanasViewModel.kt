package dev.trening.app.feature.danas

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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

/**
 * Stanje "Danas" je baza: svako učitavanje čita sve ponovo (TECH 5.6), pa isto stanje vraća i novi proces.
 * Učitavanje koje je već u toku se ne ponavlja; prethodni prikaz ostaje dok novi ne stigne (bez treperenja).
 */
internal class DanasViewModel(
    private val loader: TodayLoader,
) : ViewModel() {
    private val mutableContent = MutableStateFlow<DanasContent>(DanasContent.Loading)
    val content: StateFlow<DanasContent> = mutableContent.asStateFlow()

    private var job: Job? = null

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

    /** Neuspeh ne ruši prikaz ako već imamo podatke; ništa se ne loguje (zdravstveni podaci). */
    private fun keepOrFail(): DanasContent =
        mutableContent.value.takeIf { it is DanasContent.Ready } ?: DanasContent.Failed
}
