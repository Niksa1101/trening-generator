package dev.trening.app.feature.podesavanja.trening

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.app.di.SessionContainer
import dev.trening.app.domain.revision.ConfirmRevisionUseCase
import dev.trening.app.feature.wizard.WizardPayload
import dev.trening.app.time.AppClock
import dev.trening.data.repo.SettingsApplyResult
import dev.trening.data.repo.SettingsChange
import dev.trening.data.repo.SettingsConsequence
import dev.trening.data.repo.SettingsPreview
import dev.trening.data.repo.TrainingSettings
import dev.trening.data.repo.TrainingSettingsRepository
import dev.trening.data.revision.RevisionDecision
import dev.trening.engine.model.FixedItemSettings
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.rules.RuleOverrideKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Ishod potvrde izmene. */
sealed interface SettingsOutcome {
    /** Sačuvano; plan se ne menja (ili važi od sledećeg ciklusa / računanja). */
    data object Saved : SettingsOutcome

    /** Sačuvano i plan je revidiran od [from]. */
    data class Revised(
        val from: LocalDate,
    ) : SettingsOutcome

    /** Sačuvano; predlog promene plana čeka potvrdu na "Danas". */
    data object AwaitingConfirmation : SettingsOutcome

    /** Stanje se promenilo dok se računalo; treba izračunati ponovo. */
    data object Stale : SettingsOutcome

    /** Vrednost nije prošla proveru; ništa nije sačuvano. */
    data object Invalid : SettingsOutcome
}

/** Ono što ekran treba od baze; testovi ga zamenjuju lažnom implementacijom. */
interface TrainingSettingsActions {
    suspend fun load(): TrainingSettings?

    suspend fun preview(
        change: SettingsChange,
        basis: SettingsPreview? = null,
    ): SettingsPreview

    suspend fun apply(preview: SettingsPreview): SettingsOutcome
}

/**
 * Upis izmene i potvrda revizije jednim korakom korisnika (T059): repozitorijum u jednoj transakciji čuva izmenu i
 * upisuje predlog, a ovde se on odmah potvrđuje (isti ključ `confirm:plan_version:{id}:v{version}`).
 */
class TrainingSettingsUseCase(
    private val repository: TrainingSettingsRepository,
    private val confirm: ConfirmRevisionUseCase,
    private val clock: AppClock,
) : TrainingSettingsActions {
    constructor(session: SessionContainer, clock: AppClock) :
        this(session.trainingSettingsRepository, ConfirmRevisionUseCase(session, clock), clock)

    override suspend fun load(): TrainingSettings? = repository.load(clock.today())

    override suspend fun preview(
        change: SettingsChange,
        basis: SettingsPreview?,
    ): SettingsPreview = repository.preview(change, clock.today(), basis)

    override suspend fun apply(preview: SettingsPreview): SettingsOutcome {
        val result =
            repository.apply(
                preview,
                TrainingSettingsText.explanation(preview.change),
                clock.now(),
                clock.today(),
            )
        return when (result) {
            SettingsApplyResult.Saved -> SettingsOutcome.Saved
            SettingsApplyResult.Stale -> SettingsOutcome.Stale
            is SettingsApplyResult.Invalid -> SettingsOutcome.Invalid
            is SettingsApplyResult.Proposed ->
                when (val decision = confirm(result.planVersionId, result.version)) {
                    is RevisionDecision.Applied -> {
                        val from = (preview.consequence as? SettingsConsequence.Revision)?.from ?: clock.today()
                        SettingsOutcome.Revised(from)
                    }
                    RevisionDecision.Stale -> SettingsOutcome.Stale
                    is RevisionDecision.NotAllowed, RevisionDecision.Missing -> SettingsOutcome.AwaitingConfirmation
                }
        }
    }
}

/** Korak ekrana: izmena → pregled posledica → jedna potvrda. */
internal sealed interface SettingsStep {
    data object Loading : SettingsStep

    /** Nema profila (onboarding nije završen). */
    data object NoProfile : SettingsStep

    data object Editing : SettingsStep

    /** Računa se pregled ili se upisuje. */
    data object Working : SettingsStep

    data class Previewing(
        val preview: SettingsPreview,
    ) : SettingsStep

    data class Done(
        val outcome: SettingsOutcome,
        /** Pregled za "Izračunaj ponovo" kad je ishod [SettingsOutcome.Stale]. */
        val preview: SettingsPreview? = null,
    ) : SettingsStep

    data object Failed : SettingsStep
}

internal data class TrainingSettingsUiState(
    val step: SettingsStep = SettingsStep.Loading,
    val settings: TrainingSettings? = null,
    val draft: TrainingSettingsDraft = TrainingSettingsDraft(),
    /** Nacrt kakav je učitan; "Pregledaj posledice" je dostupno tek kad se izmena razlikuje. */
    val initial: TrainingSettingsDraft = TrainingSettingsDraft(),
)

internal class TrainingSettingsViewModel(
    val kind: TrainingSettingsKind,
    private val actions: TrainingSettingsActions,
) : ViewModel() {
    private val mutableState = MutableStateFlow(TrainingSettingsUiState())
    val state: StateFlow<TrainingSettingsUiState> = mutableState.asStateFlow()

    init {
        reload()
    }

    /** Izmena je ispravna i razlikuje se od sačuvane. */
    fun canPreview(current: TrainingSettingsUiState = state.value): Boolean {
        val change = TrainingSettingsDrafts.change(kind, current.draft) ?: return false
        return change != TrainingSettingsDrafts.change(kind, current.initial)
    }

    fun updatePayload(edit: (WizardPayload) -> WizardPayload) = editDraft { it.copy(payload = edit(it.payload)) }

    fun updateFixed(fixed: FixedItemSettings) = editDraft { it.copy(fixed = fixed) }

    fun updateOverride(
        key: RuleOverrideKey,
        value: Double,
    ) = editDraft { it.copy(overrides = it.overrides + (key to value)) }

    /** Vraća sve pragove na podrazumevane vrednosti konfiguracije. */
    fun resetOverrides() =
        editDraft { draft ->
            val config = RuleConfigs.current
            draft.copy(overrides = RuleOverrideKey.entries.associateWith { it.valueIn(config) })
        }

    private fun editDraft(edit: (TrainingSettingsDraft) -> TrainingSettingsDraft) {
        mutableState.update { current ->
            if (current.step == SettingsStep.Working || current.settings == null) {
                current
            } else {
                current.copy(draft = edit(current.draft), step = SettingsStep.Editing)
            }
        }
    }

    fun preview() {
        val current = state.value
        if (current.step != SettingsStep.Editing || !canPreview(current)) return
        val change = TrainingSettingsDrafts.change(kind, current.draft) ?: return
        run {
            val preview = actions.preview(change)
            mutableState.update { it.copy(step = SettingsStep.Previewing(preview)) }
        }
    }

    /** Nazad sa pregleda na izmenu (ništa nije upisano). */
    fun edit() {
        mutableState.update { if (it.step is SettingsStep.Previewing) it.copy(step = SettingsStep.Editing) else it }
    }

    /** Jedina potvrda: upis izmene i (kad menja plan) revizija. */
    fun confirm() {
        val step = state.value.step as? SettingsStep.Previewing ?: return
        run {
            val outcome = actions.apply(step.preview)
            if (outcome == SettingsOutcome.Stale || outcome == SettingsOutcome.Invalid) {
                mutableState.update { it.copy(step = SettingsStep.Done(outcome, step.preview)) }
            } else {
                load(SettingsStep.Done(outcome))
            }
        }
    }

    /** Posle "Stanje se promenilo": isti pregled nad novim stanjem plana. */
    fun recompute() {
        val done = state.value.step as? SettingsStep.Done ?: return
        val basis = done.preview ?: return
        run {
            val preview = actions.preview(basis.change, basis)
            mutableState.update { it.copy(step = SettingsStep.Previewing(preview)) }
        }
    }

    fun reload() = run { load(SettingsStep.Editing) }

    private suspend fun load(next: SettingsStep) {
        val settings = actions.load()
        mutableState.update {
            if (settings == null) {
                TrainingSettingsUiState(step = SettingsStep.NoProfile)
            } else {
                val draft = TrainingSettingsDrafts.from(settings)
                TrainingSettingsUiState(step = next, settings = settings, draft = draft, initial = draft)
            }
        }
    }

    /** Jedan posao u isto vreme; greška (npr. zaključana baza) daje `Failed`, bez detalja o zdravlju. */
    private fun run(block: suspend () -> Unit) {
        if (state.value.step == SettingsStep.Working) return
        val previous = state.value.step
        mutableState.update { it.copy(step = SettingsStep.Working) }
        viewModelScope.launch {
            try {
                block()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                mutableState.update { it.copy(step = SettingsStep.Failed) }
            } finally {
                mutableState.update { if (it.step == SettingsStep.Working) it.copy(step = previous) else it }
            }
        }
    }
}
