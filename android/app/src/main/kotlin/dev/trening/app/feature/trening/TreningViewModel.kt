package dev.trening.app.feature.trening

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.app.domain.IdempotencyKeys
import dev.trening.data.db.SetPerformance
import dev.trening.engine.model.RehabKind
import dev.trening.engine.model.SkipReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

internal sealed interface TreningContent {
    data object Loading : TreningContent

    /** Za datum nema plana. */
    data object NoPlan : TreningContent

    data object Failed : TreningContent

    data class Ready(
        val day: DayModel,
    ) : TreningContent
}

/** Kratka poruka iznad liste (ne gubi stanje; ekran se uvek osvezi iz baze). */
internal enum class TreningMessage { STALE, FAILED, NOT_ALLOWED }

private const val ACTION_FINISH = "trening:finish"
private const val ACTION_SKIP_DAY = "trening:skip_day"

/**
 * Stanje ekrana Trening je baza: posle svake komande se dan ponovo cita, pa isto stanje vraca i novi
 * proces (T054, F22.1). Komande se izvrsavaju jedna po jedna, a ponovljen tap na istu seriju dok je prvi
 * u toku se odbacuje (upis je ionako idempotentan, DB 5.3). Stavke se adresiraju kljucem `(blok, stavka)`,
 * jer ID reda prelazi sa plan stavke na snapshot stavku posle prvog tapa.
 */
internal class TreningViewModel(
    private val date: LocalDate,
    private val repository: TreningRepository,
    private val keys: IdempotencyKeys,
    private val setChecked: SetCheckedListener,
) : ViewModel() {
    private val mutableContent = MutableStateFlow<TreningContent>(TreningContent.Loading)
    val content: StateFlow<TreningContent> = mutableContent.asStateFlow()

    private val mutableMessage = MutableStateFlow<TreningMessage?>(null)
    val message: StateFlow<TreningMessage?> = mutableMessage.asStateFlow()

    private val mutex = Mutex()

    /** Samo glavna nit: kljucevi komandi koje su u toku. */
    private val inFlight = mutableSetOf<String>()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { mutex.withLock { reload() } }
    }

    fun dismissMessage() {
        mutableMessage.value = null
    }

    /** Jedan tap: cekira seriju na cilj iz plana (`actual = null`). Vec cekirana serija se ne menja. */
    fun onSquare(
        key: ItemKey,
        index: Int,
    ) = command("set:${key.block}:${key.item}:$index") { day ->
        val item = day.item(key)
        val square = item?.squares?.getOrNull(index)
        if (item == null || square == null || square.isLocked) {
            null
        } else {
            recordSet(day, item, index, SetPerformance(), edit = false)
        }
    }

    /** Izmena stvarnog broja (dugi pritisak): ponavljanja ili sekunde, zavisno od cilja serije. */
    fun onEdit(
        key: ItemKey,
        index: Int,
        value: Int,
    ) = command("edit:${key.block}:${key.item}:$index") { day ->
        val item = day.item(key)
        val square = item?.squares?.getOrNull(index)
        if (item == null || square == null || square.status == SquareStatus.CANCELLED) {
            null
        } else {
            val performance =
                if (square.isDurationBased) {
                    SetPerformance(actualDurationSec = value)
                } else {
                    SetPerformance(actualReps = value)
                }
            recordSet(day, item, index, performance, edit = square.status == SquareStatus.DONE)
        }
    }

    /** Brojac kaznenih serija: +1 cekira prvu neuradjenu, -1 vraca poslednju uradjenu (red ostaje, `done = 0`). */
    fun onPenaltyStep(
        key: ItemKey,
        delta: Int,
    ) = command("penalty:${key.block}:${key.item}") { day ->
        val item = day.item(key)?.takeIf { it.penalty }
        val squares = item?.squares?.filter { it.status != SquareStatus.CANCELLED }.orEmpty()
        if (item == null) {
            null
        } else if (delta > 0) {
            squares.firstOrNull { it.status != SquareStatus.DONE }?.let {
                recordSet(day, item, it.index, SetPerformance(), edit = false)
            }
        } else {
            squares.lastOrNull { it.status == SquareStatus.DONE }?.let {
                repository.record(day, item.id, it.index, SetPerformance(done = false, skipReason = SkipReason.OTHER))
                CommandResult.APPLIED
            }
        }
    }

    /** "Ne mogu ovu seriju": preskoci sledecu neuradjenu seriju stavke uz razlog. */
    fun onSkipNextSet(
        key: ItemKey,
        reason: SkipReason,
    ) = command("skip_set:${key.block}:${key.item}") { day ->
        val item = day.item(key)
        val next = item?.nextPending
        if (item == null || next == null) {
            null
        } else {
            repository.skipSets(day, item.id, listOf(next.index), reason)
            CommandResult.APPLIED
        }
    }

    /** "Preskoci vezbu": sve preostale neuradjene serije stavke uz razlog. */
    fun onSkipItem(
        key: ItemKey,
        reason: SkipReason,
    ) = command("skip_item:${key.block}:${key.item}") { day ->
        val item = day.item(key)
        val pending =
            item
                ?.squares
                ?.filter { it.status == SquareStatus.PENDING }
                ?.map { it.index }
                .orEmpty()
        if (item == null || pending.isEmpty()) {
            null
        } else {
            repository.skipSets(day, item.id, pending, reason)
            CommandResult.APPLIED
        }
    }

    fun onSkipDay(reason: SkipReason?) =
        command("skip_day") { day ->
            repository.skipDay(day, reason, keys.forAction(ACTION_SKIP_DAY)).also { keys.clear(ACTION_SKIP_DAY) }
        }

    fun onFinish() =
        command("finish") { day ->
            repository.finish(day, keys.forAction(ACTION_FINISH)).also { keys.clear(ACTION_FINISH) }
        }

    /** Rehab/prehab: oznaka "uradjeno" i neobavezna doza (F9), upsert po `(datum, vrsta)`. */
    fun onRehab(
        kind: RehabKind,
        done: Boolean,
        minutes: Int?,
        doseNote: String?,
    ) = command("rehab:${kind.code}") {
        repository.logRehab(date, kind, done, minutes, doseNote)
        CommandResult.APPLIED
    }

    private suspend fun recordSet(
        day: DayModel,
        item: ItemModel,
        index: Int,
        performance: SetPerformance,
        edit: Boolean,
    ): CommandResult {
        val outcome = repository.record(day, item.id, index, performance)
        setChecked.onSetChecked(
            SetChecked(
                sessionId = outcome.log.sessionId,
                snapshotItemId = outcome.log.planItemId,
                setIndex = index,
                actualReps = performance.actualReps,
                edit = edit,
            ),
        )
        return CommandResult.APPLIED
    }

    /**
     * Izvrsava komandu nad poslednjim ucitanim danom; `null` iz [block] znaci "nista za uraditi". Dupli tap
     * (isti [id] dok je prvi u toku) se odbacuje; greske se pretvaraju u poruku, a dan se uvek ponovo cita.
     */
    private fun command(
        id: String,
        block: suspend (DayModel) -> CommandResult?,
    ) {
        if (!inFlight.add(id)) return
        viewModelScope.launch {
            try {
                mutex.withLock {
                    mutableMessage.value = null
                    val day = (mutableContent.value as? TreningContent.Ready)?.day
                    val result = if (day == null) null else execute { block(day) }
                    reload()
                    result?.let(::announce)
                }
            } finally {
                inFlight.remove(id)
            }
        }
    }

    private suspend fun execute(block: suspend () -> CommandResult?): CommandResult? =
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rejected: IllegalArgumentException) {
            CommandResult.NOT_ALLOWED
        } catch (failed: SQLiteException) {
            mutableMessage.value = TreningMessage.FAILED
            null
        } catch (unavailable: IllegalStateException) {
            // Npr. baza se zatvara zbog zakljucavanja usred upisa: transakcija je ponistena, nista nije polovicno.
            mutableMessage.value = TreningMessage.FAILED
            null
        }

    private fun announce(result: CommandResult) {
        mutableMessage.value =
            when (result) {
                CommandResult.APPLIED -> mutableMessage.value
                CommandResult.NOT_ALLOWED, CommandResult.REASON_REQUIRED -> TreningMessage.NOT_ALLOWED
                CommandResult.STALE -> TreningMessage.STALE
            }
    }

    private suspend fun reload() {
        mutableContent.value =
            try {
                repository.load(date)?.let(TreningContent::Ready) ?: TreningContent.NoPlan
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failed: SQLiteException) {
                TreningContent.Failed
            } catch (rejected: IllegalStateException) {
                TreningContent.Failed
            }
    }
}
