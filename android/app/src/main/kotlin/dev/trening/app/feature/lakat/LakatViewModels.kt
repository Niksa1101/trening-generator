package dev.trening.app.feature.lakat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.data.repo.ElbowOverview
import dev.trening.data.repo.OpenPhaseProposal
import dev.trening.data.repo.PainCellKey
import dev.trening.data.repo.PainEntry
import dev.trening.data.repo.PainEntrySetup
import dev.trening.data.repo.PainSaveOutcome
import dev.trening.data.repo.PhaseDecisionResult
import dev.trening.data.repo.PhaseEvaluation
import dev.trening.data.repo.ReportOutcome
import dev.trening.data.repo.TurnOffResult
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.RomStatus
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Kratka poruka ispod sadržaja ekrana Lakat. */
internal enum class LakatMessage { STALE, FAILED, TURNED_OFF }

internal sealed interface LakatState {
    data object Loading : LakatState

    data object Failed : LakatState

    data class Ready(
        val overview: ElbowOverview,
        val busy: Boolean = false,
        val message: LakatMessage? = null,
    ) : LakatState
}

/**
 * Stanje ekrana Lakat (T080): faze, ograničenja, predlozi, unosi koji se čekaju i isključivanje režima. Svaka
 * odluka je jedan tap (jedna potvrda); dok traje, dugmad su isključena, pa dupli tap ne radi dvaput.
 */
internal class LakatViewModel(
    private val actions: LakatActions,
) : ViewModel() {
    private val mutableState = MutableStateFlow<LakatState>(LakatState.Loading)
    val state: StateFlow<LakatState> = mutableState.asStateFlow()

    init {
        load()
    }

    fun refresh() {
        val current = mutableState.value as? LakatState.Ready
        if (current?.busy != true) load(current?.message)
    }

    fun load(message: LakatMessage? = null) {
        viewModelScope.launch {
            mutableState.value =
                lakatGuarded<LakatState>(LakatState.Failed) { LakatState.Ready(actions.overview(), message = message) }
        }
    }

    fun confirm(proposal: OpenPhaseProposal) = decide { actions.confirm(proposal.id, proposal.version) }

    fun reject(proposal: OpenPhaseProposal) = decide { actions.reject(proposal.id, proposal.version) }

    private fun decide(block: suspend () -> PhaseDecisionResult) {
        val current = mutableState.value as? LakatState.Ready ?: return
        if (current.busy) return
        mutableState.value = current.copy(busy = true, message = null)
        viewModelScope.launch {
            val result = withContext(NonCancellable) { lakatGuarded(null) { block() } }
            load(
                when (result) {
                    PhaseDecisionResult.Applied -> null
                    PhaseDecisionResult.Stale, PhaseDecisionResult.Missing -> LakatMessage.STALE
                    null -> LakatMessage.FAILED
                },
            )
        }
    }

    fun turnOff() {
        val current = mutableState.value as? LakatState.Ready ?: return
        val episode = current.overview.episode ?: return
        if (current.busy || !current.overview.canTurnOff) return
        mutableState.value = current.copy(busy = true, message = null)
        viewModelScope.launch {
            val result = withContext(NonCancellable) { lakatGuarded(null) { actions.turnOff(episode.version) } }
            load(
                when (result) {
                    TurnOffResult.Done -> LakatMessage.TURNED_OFF
                    TurnOffResult.NotAllowed, TurnOffResult.Stale -> LakatMessage.STALE
                    null -> LakatMessage.FAILED
                },
            )
        }
    }
}

/** Nacrt forme bola: `null` = još nije izabrano (bol se nikad ne pretpostavlja). */
internal data class PainDraft(
    val scores: Map<PainCellKey, Int?> = PainCellKey.ALL.associateWith { null },
    val functionLoss: FunctionLoss? = null,
    val rom: RomStatus? = null,
    val exercise: ExerciseCode? = null,
    val note: String = "",
) {
    val complete: Boolean get() = scores.values.all { it != null }

    fun toEntry(
        date: LocalDate,
        moment: PainMoment,
    ): PainEntry =
        PainEntry(
            date = date,
            moment = moment,
            scores = scores.mapValues { (_, score) -> checkNotNull(score) },
            rom = rom,
            functionLoss = functionLoss,
            exercise = exercise,
            note = note.trim().ifEmpty { null },
        )

    companion object {
        fun from(entry: PainEntry?): PainDraft =
            if (entry == null) {
                PainDraft()
            } else {
                PainDraft(
                    scores = PainCellKey.ALL.associateWith { entry.scores[it] },
                    functionLoss = entry.functionLoss,
                    rom = entry.rom,
                    exercise = entry.exercise,
                    note = entry.note.orEmpty(),
                )
            }
    }
}

internal sealed interface PainState {
    data object Loading : PainState

    data object Failed : PainState

    data class Form(
        val setup: PainEntrySetup,
        val draft: PainDraft,
        val saving: Boolean = false,
        val failed: Boolean = false,
    ) : PainState

    data class Saved(
        val evaluation: PhaseEvaluation,
        val safetyStop: ReportOutcome? = null,
    ) : PainState
}

/**
 * Unos bola (T080, F7.7): četiri skale jednim tapom, opciono funkcija, pokret, vežba i beleška. Upis je upsert po
 * prirodnom ključu, pa ponovljen tap ili ubijen proces ne pravi duplikat.
 */
internal class PainEntryViewModel(
    private val actions: LakatActions,
    private val date: LocalDate,
    private val moment: PainMoment,
) : ViewModel() {
    private val mutableState = MutableStateFlow<PainState>(PainState.Loading)
    val state: StateFlow<PainState> = mutableState.asStateFlow()

    init {
        load()
    }

    fun load() {
        mutableState.value = PainState.Loading
        viewModelScope.launch {
            mutableState.value =
                lakatGuarded<PainState>(PainState.Failed) {
                    val setup = actions.setup(date, moment)
                    PainState.Form(setup, PainDraft.from(setup.saved))
                }
        }
    }

    fun update(change: (PainDraft) -> PainDraft) {
        val current = mutableState.value as? PainState.Form ?: return
        mutableState.value = current.copy(draft = change(current.draft), failed = false)
    }

    fun save() {
        val current = mutableState.value as? PainState.Form ?: return
        if (current.saving || !current.draft.complete || current.setup.notAllowed != null) return
        mutableState.value = current.copy(saving = true, failed = false)
        viewModelScope.launch {
            val outcome =
                withContext(NonCancellable) {
                    lakatGuarded(null) { actions.save(current.draft.toEntry(date, moment)) }
                }
            mutableState.value =
                when (outcome) {
                    is PainSaveOutcome.Saved -> PainState.Saved(outcome.evaluation, outcome.safetyStop)
                    is PainSaveOutcome.NotAllowed ->
                        current.copy(setup = current.setup.copy(notAllowed = outcome.reason), saving = false)
                    null -> current.copy(saving = false, failed = true)
                }
        }
    }
}
