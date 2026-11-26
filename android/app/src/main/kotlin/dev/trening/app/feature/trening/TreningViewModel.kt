package dev.trening.app.feature.trening

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.app.domain.IdempotencyKeys
import dev.trening.app.timer.logic.EmomTimerState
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
    private val timers: TreningTimers,
) : ViewModel() {
    private val mutableContent = MutableStateFlow<TreningContent>(TreningContent.Loading)
    val content: StateFlow<TreningContent> = mutableContent.asStateFlow()

    private val mutableMessage = MutableStateFlow<TreningMessage?>(null)
    val message: StateFlow<TreningMessage?> = mutableMessage.asStateFlow()

    private val mutex = Mutex()

    /** Samo glavna nit: kljucevi komandi koje su u toku. */
    private val inFlight = mutableSetOf<String>()

    /** Serije upisane u komandi koja je u toku; tajmer se pokrece tek posle ponovnog citanja dana (T062). */
    private val checkedInCommand = mutableListOf<CheckedSet>()

    private class CheckedSet(
        val key: ItemKey,
        val index: Int,
        val edit: Boolean,
        val dayCompleted: Boolean,
    )

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            mutex.withLock {
                reload()
                (mutableContent.value as? TreningContent.Ready)?.day?.takeIf { it.closed }?.let {
                    timers.onDayClosed(it, closedHere = false)
                }
            }
        }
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
        if (item == null || square == null || square.isLocked || item.accessory != null) {
            null
        } else {
            recordSet(day, item, index, SetPerformance(), edit = false)
        }
    }

    fun onAccessoryEdit(
        key: ItemKey,
        index: Int,
        set: AccessorySet,
    ) = command("accessory:${key.block}:${key.item}:$index") { day ->
        val item = day.item(key) ?: return@command null
        val square = item.squares.getOrNull(index) ?: return@command null
        val accessory = item.accessory ?: return@command null
        if (square.status == SquareStatus.CANCELLED) return@command null
        recordSet(
            day,
            item,
            index,
            SetPerformance(
                actualReps = set.reps,
                rir = set.rir,
                loadG = set.parameter.takeIf { accessory.usesWeight },
                supportHeightCm = set.parameter.takeUnless { accessory.usesWeight },
                techniqueOk = set.techniqueOk,
            ),
            edit = square.status == SquareStatus.DONE,
        )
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

    /** EMOM ekran: cekira serije intervala [intervalIndex]; vec cekirane i prekinute serije se ne diraju. */
    fun onEmomCheck(
        timer: EmomTimerState,
        intervalIndex: Int,
    ) = command("emom:${timer.id}:$intervalIndex") { day ->
        val interval = timer.intervals.getOrNull(intervalIndex)
        if (interval == null) {
            null
        } else {
            for (set in interval.sets) {
                val item = day.item(ItemKey(timer.blockId.toInt(), set.planItemId.toInt())) ?: continue
                val square = item.squares.getOrNull(set.setIndex) ?: continue
                if (!square.isLocked) recordSet(day, item, set.setIndex, SetPerformance(), edit = false)
            }
            timers.markEmomChecked(intervalIndex)
            CommandResult.APPLIED
        }
    }

    /** Dugme bloka: pokrece EMOM od prvog neuradjenog intervala. */
    fun onStartEmom(blockPosition: Int) =
        command("start_emom:$blockPosition") { day ->
            val block = day.blocks.firstOrNull { it.position == blockPosition }
            if (block == null || day.closed || !timers.startEmom(day, block)) null else CommandResult.APPLIED
        }

    /** Dugme beep test bloka (F6.3): priprema od 10 s pa nivoi. */
    fun onStartBeep(blockPosition: Int) =
        command("start_beep:$blockPosition") { day ->
            val block = day.blocks.firstOrNull { it.position == blockPosition }
            if (block == null || day.closed || !timers.startBeep(day, block)) null else CommandResult.APPLIED
        }

    private suspend fun recordSet(
        day: DayModel,
        item: ItemModel,
        index: Int,
        performance: SetPerformance,
        edit: Boolean,
    ): CommandResult {
        val outcome = repository.record(day, item.id, index, performance)
        checkedInCommand += CheckedSet(item.key, index, edit, outcome.dayCompleted)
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
                    checkedInCommand.clear()
                    val result = if (day == null) null else execute { block(day) }
                    reload()
                    afterCommand(wasClosed = day?.closed == true)
                    result?.let(::announce)
                }
            } finally {
                inFlight.remove(id)
            }
        }
    }

    /** Tajmer posle upisa: pauza za cekirane serije, a zatvoren dan zavrsava sesiju tajmera (T062). */
    private suspend fun afterCommand(wasClosed: Boolean) {
        val day = (mutableContent.value as? TreningContent.Ready)?.day
        if (day != null) {
            for (checked in checkedInCommand) {
                timers.onSetChecked(day, checked.key, checked.index, checked.edit, checked.dayCompleted)
            }
            if (day.closed && !wasClosed) timers.onDayClosed(day)
        }
        checkedInCommand.clear()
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
