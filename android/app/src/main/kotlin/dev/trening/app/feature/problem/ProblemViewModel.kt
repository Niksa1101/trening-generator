package dev.trening.app.feature.problem

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.app.domain.IdempotencyKeys
import dev.trening.data.repo.ProblemReport
import dev.trening.data.repo.ProblemState
import dev.trening.data.repo.ReportOutcome
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.RomStatus
import dev.trening.engine.model.SafetySymptom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ACTION_STOP = "problem:hard_stop"
private const val ACTION_LIMIT = "problem:limitation"

/** Lokalni simptomi traže regiju; sistemski (grudi, nesvestica, gušenje, palpitacije, bolest) ne. */
internal val LOCAL_SYMPTOMS =
    setOf(
        SafetySymptom.SHARP_PAIN,
        SafetySymptom.TINGLING,
        SafetySymptom.NUMBNESS,
        SafetySymptom.NEW_SWELLING,
        SafetySymptom.SUDDEN_WEAKNESS,
        SafetySymptom.PROGRESSIVE_PAIN,
        SafetySymptom.NIGHT_PAIN,
    )

/** Odgovori na ekranu (preživljavaju samo dok je ViewModel živ; upis je jedan tap). */
internal data class ProblemForm(
    val symptoms: Set<SafetySymptom> = emptySet(),
    val region: BodyRegion = BodyRegion.ELBOW,
    val rom: RomStatus? = null,
    val functionLoss: FunctionLoss? = null,
) {
    val needsRegion: Boolean get() = symptoms.any { it in LOCAL_SYMPTOMS }

    fun hardStop(): ProblemReport.HardStop = ProblemReport.HardStop(symptoms, region.takeIf { needsRegion })

    fun limitation(): ProblemReport.Limitation = ProblemReport.Limitation(rom, functionLoss)
}

internal sealed interface ProblemUiState {
    data object Loading : ProblemUiState

    data object Failed : ProblemUiState

    data class Ready(
        val state: ProblemState,
        val form: ProblemForm = ProblemForm(),
        val submitting: Boolean = false,
        val failed: Boolean = false,
        /** Id događaja za koji se traži potvrda "Simptomi su prošli". */
        val confirmResolve: Long? = null,
    ) : ProblemUiState

    /** Upisano: ishod i novo stanje (uputstvo ostaje vidljivo dok se ne reši). */
    data class Done(
        val outcome: ReportOutcome,
        val state: ProblemState,
    ) : ProblemUiState
}

/** Sadržaj prijave kao deo ključa: isti sadržaj daje isti ključ, izmenjen nov. */
private fun fingerprint(report: ProblemReport): String =
    when (report) {
        is ProblemReport.HardStop ->
            "${report.symptoms.map { it.code }.sorted().joinToString(",")}|${report.region?.code.orEmpty()}"
        is ProblemReport.Limitation -> "${report.rom?.code.orEmpty()}|${report.functionLoss?.code.orEmpty()}"
    }

/**
 * Stanje ekrana "Prijavi problem" (T079). Ključ komande zavisi od sadržaja prijave i čuva se u `SavedStateHandle`
 * (D102), pa dupli tap ili ubijen proces ne prave drugi upis (AT23), a izmenjena prijava se upisuje. Ekran nema
 * nijednu akciju koja vraća zaustavljen rad (AT11).
 */
internal class ProblemViewModel(
    private val actions: ProblemActions,
    private val keys: IdempotencyKeys,
) : ViewModel() {
    private val mutableState = MutableStateFlow<ProblemUiState>(ProblemUiState.Loading)
    val state: StateFlow<ProblemUiState> = mutableState.asStateFlow()

    init {
        load()
    }

    fun load() {
        mutableState.value = ProblemUiState.Loading
        viewModelScope.launch {
            mutableState.value = guarded(ProblemUiState.Failed) { ProblemUiState.Ready(actions.load()) }
        }
    }

    fun update(change: (ProblemForm) -> ProblemForm) {
        val current = mutableState.value as? ProblemUiState.Ready ?: return
        mutableState.value = current.copy(form = change(current.form), failed = false)
    }

    fun toggleSymptom(symptom: SafetySymptom) =
        update { form ->
            form.copy(symptoms = if (symptom in form.symptoms) form.symptoms - symptom else form.symptoms + symptom)
        }

    fun hardStop() {
        val current = mutableState.value as? ProblemUiState.Ready ?: return
        if (current.form.symptoms.isEmpty()) return
        submit(current, ACTION_STOP, current.form.hardStop())
    }

    fun limitation() {
        val current = mutableState.value as? ProblemUiState.Ready ?: return
        submit(current, ACTION_LIMIT, current.form.limitation())
    }

    private fun submit(
        current: ProblemUiState.Ready,
        action: String,
        report: ProblemReport,
    ) {
        if (current.submitting) return
        val key = keys.forAction("$action:${fingerprint(report)}")
        mutableState.value = current.copy(submitting = true, failed = false)
        viewModelScope.launch {
            val done =
                withContext(NonCancellable) {
                    guarded<ProblemUiState?>(null) {
                        val outcome = actions.report(report, key)
                        ProblemUiState.Done(outcome, actions.load())
                    }
                }
            mutableState.value = done ?: current.copy(submitting = false, failed = true)
        }
    }

    fun acknowledge(eventId: Long) = refreshAfter { actions.acknowledge(eventId) }

    fun askResolve(eventId: Long) {
        val current = mutableState.value as? ProblemUiState.Ready ?: return
        mutableState.value = current.copy(confirmResolve = eventId)
    }

    fun dismissResolve() {
        val current = mutableState.value as? ProblemUiState.Ready ?: return
        mutableState.value = current.copy(confirmResolve = null)
    }

    fun resolve() {
        val current = mutableState.value as? ProblemUiState.Ready ?: return
        val id = current.confirmResolve ?: return
        mutableState.value = current.copy(confirmResolve = null)
        refreshAfter { actions.resolve(id) }
    }

    /** Posle komande se stanje uvek ponovo čita iz baze; ishod "Done" ostaje, sa novim stanjem. */
    private fun refreshAfter(command: suspend () -> Boolean) {
        viewModelScope.launch {
            val state =
                guarded<ProblemState?>(null) {
                    command()
                    actions.load()
                } ?: return@launch
            mutableState.value =
                when (val current = mutableState.value) {
                    is ProblemUiState.Ready -> current.copy(state = state)
                    is ProblemUiState.Done -> current.copy(state = state)
                    else -> ProblemUiState.Ready(state)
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
