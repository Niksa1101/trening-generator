package dev.trening.app.feature.podesavanja

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.app.feature.podesavanja.export.ExportJsonUseCase
import dev.trening.app.feature.podesavanja.export.JsonExportFailure
import dev.trening.app.feature.podesavanja.export.JsonExportResult
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.prefs.LockTimeout
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Zaključavanje (PRD F11, D104): vreme do ponovne potvrde i ručno "Zaključaj". */
internal class BezbednostViewModel(
    private val preferences: AppPreferences,
    private val lockNow: () -> Unit,
) : ViewModel() {
    /** `null` dok se podešavanje ne učita, da ekran ne prikaže pogrešan izbor. */
    val timeout: StateFlow<LockTimeout?> =
        preferences.lockTimeout.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun select(value: LockTimeout) {
        viewModelScope.launch { preferences.setLockTimeout(value) }
    }

    fun lock() = lockNow()
}

/** Prekidači zvuka, vibracije i ekrana koji ostaje upaljen (PRD F6.4, F11). */
internal class ZvukViewModel(
    private val preferences: AppPreferences,
) : ViewModel() {
    val sound: StateFlow<Boolean?> = preferences.soundEnabled.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val vibration: StateFlow<Boolean?> =
        preferences.vibrationEnabled.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val keepScreenOn: StateFlow<Boolean?> =
        preferences.keepScreenOn.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** `true`: zvuk tajmera ide kao alarm; `false`: kao obaveštenje (T055, TECH 8.4). */
    val usageAlarm: StateFlow<Boolean?> =
        preferences.soundUsageAlarm.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setSound(value: Boolean) {
        viewModelScope.launch { preferences.setSoundEnabled(value) }
    }

    fun setVibration(value: Boolean) {
        viewModelScope.launch { preferences.setVibrationEnabled(value) }
    }

    fun setKeepScreenOn(value: Boolean) {
        viewModelScope.launch { preferences.setKeepScreenOn(value) }
    }

    fun setUsageAlarm(value: Boolean) {
        viewModelScope.launch { preferences.setSoundUsageAlarm(value) }
    }
}

/** Tok JSON izvoza: upozorenje, jedna potvrda, izbor fajla, upis (PRD F10). */
internal sealed interface JsonExportState {
    data object Idle : JsonExportState

    /** Dijalog sa upozorenjem da fajl nije šifrovan; ništa se ne čita dok korisnik ne potvrdi. */
    data object Confirming : JsonExportState

    /** Potvrđeno: ekran treba da otvori sistemski picker (jednom). */
    data object ChoosingFile : JsonExportState

    /** Picker je otvoren. */
    data object WaitingForFile : JsonExportState

    data object Writing : JsonExportState

    data object Done : JsonExportState

    data class Failed(
        val reason: JsonExportFailure,
    ) : JsonExportState
}

internal class JsonExportViewModel(
    private val export: ExportJsonUseCase,
    private val suggestedName: () -> String,
) : ViewModel() {
    private val mutableState = MutableStateFlow<JsonExportState>(JsonExportState.Idle)
    val state: StateFlow<JsonExportState> = mutableState.asStateFlow()

    /** Dugme "Izvezi": otvara upozorenje (ne piše ništa). */
    fun request() {
        mutableState.update { if (it.isBusy()) it else JsonExportState.Confirming }
    }

    fun dismiss() {
        mutableState.update { if (it == JsonExportState.Confirming) JsonExportState.Idle else it }
    }

    /** Jedina potvrda: posle nje ekran otvara picker. */
    fun confirm() {
        mutableState.update { if (it == JsonExportState.Confirming) JsonExportState.ChoosingFile else it }
    }

    fun pickerOpened() {
        mutableState.update { if (it == JsonExportState.ChoosingFile) JsonExportState.WaitingForFile else it }
    }

    fun suggestedFileName(): String = suggestedName()

    /** Rezultat pickera; `null` je odustajanje. Bez prethodne potvrde ne radi ništa. */
    fun filePicked(target: Uri?) {
        if (mutableState.value != JsonExportState.WaitingForFile) return
        if (target == null) {
            mutableState.value = JsonExportState.Idle
            return
        }
        mutableState.value = JsonExportState.Writing
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                mutableState.value =
                    when (val result = export.export(target)) {
                        JsonExportResult.Success -> JsonExportState.Done
                        is JsonExportResult.Failure -> JsonExportState.Failed(result.reason)
                    }
            } finally {
                mutableState.compareAndSet(JsonExportState.Writing, JsonExportState.Failed(JsonExportFailure.LOCKED))
            }
        }
    }

    private fun JsonExportState.isBusy(): Boolean =
        this == JsonExportState.ChoosingFile || this == JsonExportState.WaitingForFile ||
            this == JsonExportState.Writing
}
