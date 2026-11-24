package dev.trening.app.feature.checkin

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.data.repo.PostWorkoutOutcome
import dev.trening.data.repo.PostWorkoutSetup
import dev.trening.data.repo.ReactiveResult
import dev.trening.engine.model.EngineException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Kratka poruka ispod forme; ništa zdravstveno se ne loguje. */
internal enum class PostWorkoutMessage { FAILED, }

internal sealed interface PostWorkoutState {
    data object Loading : PostWorkoutState

    data object Failed : PostWorkoutState

    data class Form(
        val setup: PostWorkoutSetup,
        val draft: PostWorkoutDraft,
        val saving: Boolean = false,
        val message: PostWorkoutMessage? = null,
    ) : PostWorkoutState

    /** Sačuvano; [reactive] kaže da li je trend napravio predlog koji čeka potvrdu na "Danas". */
    data class Saved(
        val setup: PostWorkoutSetup,
        val reactive: ReactiveResult,
    ) : PostWorkoutState

    /** Trening još nije završen: unos se ne prima. */
    data class NotFinished(
        val setup: PostWorkoutSetup,
    ) : PostWorkoutState
}

/**
 * Stanje unosa posle treninga (T076). Upis je prirodno idempotentan (isti odgovori daju isto stanje), pa ponovljen
 * tap ili ubijen proces ne prave duplikat; dok upis traje dugme je isključeno.
 */
internal class PostWorkoutViewModel(
    private val actions: PostWorkoutActions,
    private val date: LocalDate,
) : ViewModel() {
    private val mutableState = MutableStateFlow<PostWorkoutState>(PostWorkoutState.Loading)
    val state: StateFlow<PostWorkoutState> = mutableState.asStateFlow()

    init {
        load()
    }

    fun load() {
        mutableState.value = PostWorkoutState.Loading
        viewModelScope.launch {
            mutableState.value =
                guarded(fallback = PostWorkoutState.Failed) {
                    val setup = actions.load(date)
                    if (!setup.open) {
                        PostWorkoutState.NotFinished(setup)
                    } else {
                        PostWorkoutState.Form(setup, setup.saved?.toDraft(setup) ?: PostWorkoutDraft())
                    }
                }
        }
    }

    fun update(change: (PostWorkoutDraft) -> PostWorkoutDraft) {
        val current = mutableState.value as? PostWorkoutState.Form ?: return
        mutableState.value = current.copy(draft = change(current.draft), message = null)
    }

    fun save() {
        val current = mutableState.value as? PostWorkoutState.Form ?: return
        if (current.saving || current.draft.missing(current.setup).isNotEmpty()) return
        mutableState.value = current.copy(saving = true, message = null)
        viewModelScope.launch {
            val outcome =
                withContext(NonCancellable) {
                    guarded(fallback = null) { actions.save(date, current.draft.toAnswers(current.setup)) }
                }
            ensureActive()
            mutableState.value =
                when (outcome) {
                    is PostWorkoutOutcome.Saved -> PostWorkoutState.Saved(outcome.setup, outcome.reactive)
                    is PostWorkoutOutcome.NotFinished -> PostWorkoutState.NotFinished(outcome.setup)
                    null -> current.copy(saving = false, message = PostWorkoutMessage.FAILED)
                }
        }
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
