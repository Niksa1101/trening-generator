package dev.trening.app.feature.wizard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.app.time.AppClock
import dev.trening.data.repo.WizardCompletionRepository
import dev.trening.data.repo.WizardDraftRepository
import dev.trening.engine.model.WizardStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Stanje ekrana wizarda. */
internal sealed interface WizardUiState {
    data object Loading : WizardUiState

    data object Complete : WizardUiState

    /** Nacrt se nije mogao procitati ili upisati (npr. zakljucano); ekran nudi izlaz. */
    data object Unavailable : WizardUiState

    data class Ready(
        val step: WizardStep,
        val payload: WizardPayload,
        val today: LocalDate,
        val busy: Boolean = false,
        val failed: Boolean = false,
    ) : WizardUiState {
        val position: Int get() = WizardFlow.position(step, payload)
        val total: Int get() = WizardFlow.total(payload)
        val hasPrevious: Boolean get() = step != WizardStep.BACKUP && WizardFlow.previous(step, payload) != null
        val proposal: WizardProposal? by lazy {
            if (step ==
                WizardStep.PROPOSAL
            ) {
                runCatching { payload.proposal(today) }.getOrNull()
            } else {
                null
            }
        }
        val canProceed: Boolean get() = WizardFlow.canProceed(step, payload, today)
        val hasNext: Boolean get() =
            !busy &&
                (proposal?.canConfirm == true || (canProceed && WizardFlow.next(step, payload) != null))
    }
}

/**
 * Wizard sa autosave-om (PRD F13.1, AT01). Stanje se menja odmah (ekran ne ceka bazu), a svaka izmena
 * (odgovor, korak) se odmah upisuje u `wizard_draft`; upisi idu jedan po jedan i uvek pisu poslednje stanje.
 * Pri pokretanju korak dolazi iz sacuvanog nacrta ([initialStep] vazi samo kad nacrta nema), pa nastavak posle
 * zakljucavanja ili ubijanja procesa vraca korisnika tacno gde je stao. Zdravstveni odgovori se ne loguju.
 */
internal class WizardViewModel(
    private val repository: WizardDraftRepository,
    private val clock: AppClock,
    private val initialStep: WizardStep = WizardFlow.first,
    private val completion: WizardCompletionRepository? = null,
    private val setupAutomaticBackup: suspend () -> Unit = {},
) : ViewModel() {
    private val mutableState = MutableStateFlow<WizardUiState>(WizardUiState.Loading)
    val state: StateFlow<WizardUiState> = mutableState.asStateFlow()
    private val writeLock = Mutex()

    init {
        viewModelScope.launch { restore() }
    }

    private suspend fun restore() {
        try {
            val draft = repository.load()
            val step = draft?.step ?: initialStep
            val payload = draft?.let { WizardPayloadCodec.decode(it.payloadJson) } ?: WizardPayload()
            mutableState.value = WizardUiState.Ready(step, payload, clock.today())
            // Prvi otvoreni wizard odmah dobija nacrt: Danas ga od tada nudi kao "Nastavi podesavanje" (D101).
            if (draft == null) persist()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            mutableState.value = WizardUiState.Unavailable
        }
    }

    /** Menja odgovore: [transform] je cista funkcija; rezultat se odmah prikazuje i upisuje. */
    fun update(transform: (WizardPayload) -> WizardPayload) {
        val changed =
            mutableState.updateReady { ready ->
                if (ready.busy || ready.step == WizardStep.BACKUP) return@updateReady ready
                val payload = transform(ready.payload)
                if (payload ==
                    ready.payload
                ) {
                    ready
                } else {
                    ready.copy(payload = payload, today = clock.today(), failed = false)
                }
            }
        if (changed) persist()
    }

    fun next() {
        if ((mutableState.value as? WizardUiState.Ready)?.step == WizardStep.PROPOSAL) {
            confirm()
            return
        }
        val changed =
            mutableState.updateReady { ready ->
                val target = WizardFlow.next(ready.step, ready.payload)
                if (target == null || !ready.canProceed) {
                    ready
                } else {
                    // "Dalje" na koraku `muscles` je potvrda: tek tada se podrazumevani profil čuva (D188).
                    val payload =
                        if (ready.step ==
                            WizardStep.MUSCLES
                        ) {
                            ready.payload.confirmMuscles()
                        } else {
                            ready.payload
                        }
                    ready.copy(step = target, payload = payload, today = clock.today())
                }
            }
        if (changed) persist()
    }

    fun back() {
        val changed =
            mutableState.updateReady { ready ->
                if (ready.busy || !ready.hasPrevious) return@updateReady ready
                val target = WizardFlow.previous(ready.step, ready.payload)
                if (target == null) ready else ready.copy(step = target, today = clock.today())
            }
        if (changed) persist()
    }

    private fun confirm() {
        val ready = mutableState.value as? WizardUiState.Ready ?: return
        val completer = completion ?: return
        if (ready.busy) return
        val proposal = ready.proposal?.takeIf { it.canConfirm } ?: return
        completeStep(ready) {
            val payloadJson = WizardPayloadCodec.encode(ready.payload)
            val draft = repository.save(WizardStep.PROPOSAL, payloadJson)
            completer.complete(ready.payload.confirmation(draft, proposal, clock.now(), ready.today, clock.zone().id))
            mutableState.value = ready.copy(step = WizardStep.BACKUP, busy = false, failed = false)
        }
    }

    fun finishBackup(configured: Boolean) {
        val ready = mutableState.value as? WizardUiState.Ready ?: return
        val completer = completion ?: return
        if (ready.busy || ready.step != WizardStep.BACKUP) return
        completeStep(ready) {
            val draft = repository.load()
            if (draft != null) {
                if (configured) setupAutomaticBackup()
                completer.finishBackup(draft.completionKey)
            }
            mutableState.value = WizardUiState.Complete
        }
    }

    private fun completeStep(
        ready: WizardUiState.Ready,
        action: suspend () -> Unit,
    ) {
        mutableState.value = ready.copy(busy = true, failed = false)
        viewModelScope.launch {
            writeLock.withLock {
                try {
                    action()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    mutableState.value = ready.copy(busy = false, failed = true)
                }
            }
        }
    }

    private fun persist() {
        viewModelScope.launch {
            // Upis se ne prekida ni kad se ekran zatvori usred njega; pise se najnovije stanje.
            withContext(NonCancellable) {
                writeLock.withLock {
                    val ready = mutableState.value as? WizardUiState.Ready ?: return@withLock
                    if (ready.step == WizardStep.BACKUP) return@withLock
                    try {
                        repository.save(ready.step, WizardPayloadCodec.encode(ready.payload))
                    } catch (_: Exception) {
                        // Sesija je zakljucana ili zatvorena: nacrt ostaje kakav je bio poslednji put.
                    }
                }
            }
        }
    }
}

/** `true` ako je stanje promenjeno. Menja samo [WizardUiState.Ready]. */
private inline fun MutableStateFlow<WizardUiState>.updateReady(
    crossinline change: (WizardUiState.Ready) -> WizardUiState.Ready,
): Boolean {
    var changed = false
    update { current ->
        if (current !is WizardUiState.Ready) {
            current
        } else {
            change(current).also { changed = it != current }
        }
    }
    return changed
}
