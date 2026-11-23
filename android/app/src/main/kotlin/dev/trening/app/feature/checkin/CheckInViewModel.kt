package dev.trening.app.feature.checkin

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.app.domain.IdempotencyKeys
import dev.trening.data.repo.CheckInOutcome
import dev.trening.data.repo.CheckInResult
import dev.trening.data.repo.CheckInSetup
import dev.trening.engine.model.EngineException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Kratka poruka ispod forme; ništa zdravstveno se ne loguje. */
internal enum class CheckInMessage { FAILED, LOCKED }

internal sealed interface CheckInState {
    data object Loading : CheckInState

    data object Failed : CheckInState

    data class Form(
        val setup: CheckInSetup,
        val draft: CheckInDraft,
        val saving: Boolean = false,
        val message: CheckInMessage? = null,
    ) : CheckInState

    data class Result(
        val setup: CheckInSetup,
        val result: CheckInResult,
        val busy: Boolean = false,
        val message: CheckInMessage? = null,
    ) : CheckInState
}

private const val ACTION_SUBMIT = "checkin:submit"
private const val ACTION_REDUCE = "checkin:reduce"

/**
 * Stanje provere spremnosti (T071). Ključ komande se pravi pri prvom pokušaju i čuva u `SavedStateHandle` do kraja
 * akcije (D102), pa ponovljen tap ili ubijen proces ne upisuju drugi put. Posle upisa ekran uvek prikazuje stanje
 * iz baze.
 */
internal class CheckInViewModel(
    private val actions: CheckInActions,
    private val keys: IdempotencyKeys,
) : ViewModel() {
    private val mutableState = MutableStateFlow<CheckInState>(CheckInState.Loading)
    val state: StateFlow<CheckInState> = mutableState.asStateFlow()

    init {
        load()
    }

    fun load() {
        mutableState.value = CheckInState.Loading
        viewModelScope.launch {
            mutableState.value =
                guarded(fallback = CheckInState.Failed) {
                    val setup = actions.load()
                    setup.existing?.let { CheckInState.Result(setup, it) }
                        ?: CheckInState.Form(setup, CheckInDraft())
                }
        }
    }

    fun update(change: (CheckInDraft) -> CheckInDraft) {
        val current = mutableState.value as? CheckInState.Form ?: return
        mutableState.value = current.copy(draft = change(current.draft), message = null)
    }

    fun save() {
        val current = mutableState.value as? CheckInState.Form ?: return
        if (current.saving || current.draft.missing(current.setup).isNotEmpty()) return
        mutableState.value = current.copy(saving = true, message = null)
        viewModelScope.launch {
            val key = keys.forAction(ACTION_SUBMIT)
            val outcome = guarded(fallback = null) { actions.submit(current.draft.toAnswers(current.setup), key) }
            when (outcome) {
                is CheckInOutcome.Saved -> {
                    keys.clear(ACTION_SUBMIT)
                    mutableState.value = CheckInState.Result(current.setup, outcome.result)
                }
                is CheckInOutcome.Locked -> {
                    keys.clear(ACTION_SUBMIT)
                    mutableState.value =
                        outcome.result?.let { CheckInState.Result(current.setup, it, message = CheckInMessage.LOCKED) }
                            ?: current.copy(saving = false, message = CheckInMessage.LOCKED)
                }
                null -> mutableState.value = current.copy(saving = false, message = CheckInMessage.FAILED)
            }
        }
    }

    /** Dodatno smanjenje današnjeg dana (F16.2): nikad iznad trenutne doze. */
    fun reduceFurther() {
        val current = mutableState.value as? CheckInState.Result ?: return
        if (current.busy || !current.result.canReduceFurther) return
        mutableState.value = current.copy(busy = true, message = null)
        viewModelScope.launch {
            val key = keys.forAction(ACTION_REDUCE)
            val outcome = guarded(fallback = null) { actions.reduceFurther(key) }
            keys.clear(ACTION_REDUCE)
            mutableState.value =
                when (outcome) {
                    is CheckInOutcome.Saved -> CheckInState.Result(current.setup, outcome.result)
                    is CheckInOutcome.Locked ->
                        current.copy(
                            busy = false,
                            result = outcome.result ?: current.result,
                            message = CheckInMessage.LOCKED,
                        )
                    null -> current.copy(busy = false, message = CheckInMessage.FAILED)
                }
        }
    }

    /** "Izmeni odgovore": forma popunjena sačuvanim odgovorima (samo pre početka treninga). */
    fun edit() {
        val current = mutableState.value as? CheckInState.Result ?: return
        if (current.result.locked) return
        mutableState.value = CheckInState.Form(current.setup, current.result.answers.toDraft(current.setup))
    }

    private suspend fun <T> guarded(
        fallback: T,
        block: suspend () -> T,
    ): T =
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: SQLiteException) {
            fallback
        } catch (_: IllegalStateException) {
            fallback
        } catch (_: IllegalArgumentException) {
            fallback
        } catch (_: EngineException) {
            fallback
        }
}
