package dev.trening.app.feature.evaluacija

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.data.repo.CycleEvaluation
import dev.trening.engine.model.Goal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed interface EvaluacijaState {
    data object Loading : EvaluacijaState

    data object Unavailable : EvaluacijaState

    data object Continued : EvaluacijaState

    data class Ready(
        val evaluation: CycleEvaluation,
        val busy: Boolean = false,
        val saveFailed: Boolean = false,
    ) : EvaluacijaState
}

internal class EvaluacijaViewModel(
    private val cycleId: Long,
    private val dependencies: EvaluacijaDependencies,
) : ViewModel() {
    private val mutable = MutableStateFlow<EvaluacijaState>(EvaluacijaState.Loading)
    val state = mutable.asStateFlow()

    init {
        viewModelScope.launch { mutable.value = read() }
    }

    fun continueAfterRetest(goal: Goal?) =
        applyChange(leaveOnSuccess = { it.plannedNext != null }) { dependencies.continueAfterRetest(it, goal) }

    fun complete() = applyChange { dependencies.complete(it) }

    private fun applyChange(
        leaveOnSuccess: (CycleEvaluation) -> Boolean = { false },
        action: suspend (CycleEvaluation) -> Boolean,
    ) {
        val current = mutable.value as? EvaluacijaState.Ready ?: return
        if (current.busy) return
        mutable.value = current.copy(busy = true, saveFailed = false)
        viewModelScope.launch {
            val applied = attempt { action(current.evaluation) } == true
            if (applied && leaveOnSuccess(current.evaluation)) {
                mutable.value = EvaluacijaState.Continued
                return@launch
            }
            val latest = read(saveFailed = !applied)
            mutable.value = if (latest is EvaluacijaState.Ready || applied) latest else current.copy(saveFailed = true)
        }
    }

    private suspend fun read(saveFailed: Boolean = false): EvaluacijaState =
        attempt { dependencies.read(cycleId) }?.let { EvaluacijaState.Ready(it, saveFailed = saveFailed) }
            ?: EvaluacijaState.Unavailable

    private suspend fun <T> attempt(action: suspend () -> T): T? =
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
}
