package dev.trening.app.feature.revision

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.app.domain.revision.RevisionRecomputer
import dev.trening.data.revision.ProposeResult
import dev.trening.data.revision.RevisionDecision
import dev.trening.data.revision.RevisionPreview
import dev.trening.data.revision.RevisionPreviewState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Ishod koji list javlja ekranu koji ga je otvorio. */
enum class RevisionOutcome { CONFIRMED, REJECTED }

internal sealed interface RevisionSheetState {
    data object Loading : RevisionSheetState

    /** Predlog ne postoji (obrisan ili pogrešan id). */
    data object Missing : RevisionSheetState

    /** Otvoren predlog koji još važi; [failed] = poslednji pokušaj nije uspeo (ostaje na istom predlogu). */
    data class Open(
        val preview: RevisionPreview,
        val busy: Boolean = false,
        val failed: Boolean = false,
    ) : RevisionSheetState

    /** "Stanje se promenilo": predlog više ne važi; [recomputing] dok se računa nov. */
    data class Stale(
        val canRecompute: Boolean,
        val recomputing: Boolean = false,
        val failed: Boolean = false,
    ) : RevisionSheetState

    data class Decided(
        val outcome: RevisionOutcome,
        val preview: RevisionPreview?,
    ) : RevisionSheetState
}

/**
 * Stanje lista "Potvrdi promenu" (T059, F13.1, F22.2): jedan korak potvrde, razlog i "pre → posle". Ključ potvrde je
 * deterministički (`confirm:plan_version:{id}:v{version}`), pa dupli tap i ponovljen poziv posle ubijenog procesa
 * vraćaju isti ishod. Komande idu jedna po jedna (`busy` + [Mutex]).
 */
internal class RevisionViewModel(
    initialPlanVersionId: Long,
    private val actions: RevisionActions,
    private val recomputer: RevisionRecomputer? = null,
) : ViewModel() {
    private val mutableState = MutableStateFlow<RevisionSheetState>(RevisionSheetState.Loading)
    val state: StateFlow<RevisionSheetState> = mutableState.asStateFlow()

    private val commands = Mutex()
    private var planVersionId = initialPlanVersionId

    init {
        load()
    }

    fun load() {
        viewModelScope.launch { commands.withLock { refresh() } }
    }

    fun confirm() = decide(RevisionOutcome.CONFIRMED) { actions.confirm(it.planVersionId, it.version) }

    fun reject() = decide(RevisionOutcome.REJECTED) { actions.reject(it.planVersionId, it.version) }

    private fun decide(
        outcome: RevisionOutcome,
        command: suspend (RevisionPreview) -> RevisionDecision,
    ) {
        val open = mutableState.value as? RevisionSheetState.Open ?: return
        if (open.busy) return
        mutableState.value = open.copy(busy = true, failed = false)
        viewModelScope.launch {
            commands.withLock {
                try {
                    when (command(open.preview)) {
                        is RevisionDecision.Applied ->
                            mutableState.value =
                                RevisionSheetState.Decided(outcome, open.preview)
                        RevisionDecision.Stale -> mutableState.value = RevisionSheetState.Stale(recomputer != null)
                        RevisionDecision.Missing -> mutableState.value = RevisionSheetState.Missing
                        // Predlog je u međuvremenu odlučen ili zatvoren: prikaz se osvežava iz baze.
                        is RevisionDecision.NotAllowed -> refresh()
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: SQLiteException) {
                    mutableState.value = open.copy(busy = false, failed = true)
                }
            }
        }
    }

    /** Posle "Stanje se promenilo": tok koji je predložio promenu računa ponovo, pa se prikazuje nov predlog. */
    fun recompute() {
        val source = recomputer ?: return
        val stale = mutableState.value as? RevisionSheetState.Stale ?: return
        if (stale.recomputing) return
        mutableState.value = stale.copy(recomputing = true, failed = false)
        viewModelScope.launch {
            commands.withLock {
                try {
                    when (val result = source.recompute(planVersionId)) {
                        is ProposeResult.Proposed -> {
                            planVersionId = result.planVersionId
                            refresh()
                        }
                        else -> mutableState.value = stale.copy(recomputing = false, failed = true)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: SQLiteException) {
                    mutableState.value = stale.copy(recomputing = false, failed = true)
                }
            }
        }
    }

    private suspend fun refresh() {
        val preview =
            try {
                actions.preview(planVersionId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: SQLiteException) {
                mutableState.value = RevisionSheetState.Missing
                return
            }
        mutableState.value =
            when {
                preview == null -> RevisionSheetState.Missing
                preview.state == RevisionPreviewState.OPEN -> RevisionSheetState.Open(preview)
                preview.state == RevisionPreviewState.STALE -> RevisionSheetState.Stale(recomputer != null)
                preview.state == RevisionPreviewState.CONFIRMED ->
                    RevisionSheetState.Decided(RevisionOutcome.CONFIRMED, preview)
                else -> RevisionSheetState.Decided(RevisionOutcome.REJECTED, preview)
            }
    }
}
