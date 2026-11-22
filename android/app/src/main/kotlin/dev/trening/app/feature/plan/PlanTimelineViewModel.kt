package dev.trening.app.feature.plan

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.data.repo.CycleActionResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Poruka posle komande nad ciklusom; ekran je prikazuje dok je korisnik ne zatvori. */
internal enum class TimelineNotice { ABORTED, DISCARDED, STALE, NOT_ALLOWED, FAILED }

/**
 * Stanje taba Plan: vremenska linija se gradi iz sačuvanog stanja pri svakoj promeni baze (TECH 5.6), pa isto
 * pokazuje i novi proces. Komande (prekid, odbacivanje) ne idu paralelno: dok jedna traje, druga se ignoriše.
 */
internal class PlanTimelineViewModel(
    private val data: PlanTimelineData,
) : ViewModel() {
    val content: StateFlow<PlanContent<MacrocycleTimeline>> =
        data
            .observe()
            .map<_, PlanContent<MacrocycleTimeline>> { stored ->
                PlanContent.Loaded(stored?.let { PlanTimelineBuilder.build(it, data.today()) })
            }.catch { emit(PlanContent.Unavailable) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), PlanContent.Loading)

    private val mutableNotice = MutableStateFlow<TimelineNotice?>(null)
    val notice: StateFlow<TimelineNotice?> = mutableNotice.asStateFlow()

    private val mutableBusy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = mutableBusy.asStateFlow()

    fun abort(
        cycleId: Long,
        version: Int,
    ) = run(TimelineNotice.ABORTED) { data.abort(cycleId, version) }

    fun discard(
        cycleId: Long,
        version: Int,
    ) = run(TimelineNotice.DISCARDED) { data.discard(cycleId, version) }

    fun dismissNotice() {
        mutableNotice.value = null
    }

    private fun run(
        success: TimelineNotice,
        command: suspend () -> CycleActionResult,
    ) {
        if (!mutableBusy.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            mutableNotice.value =
                try {
                    when (command()) {
                        is CycleActionResult.Applied -> success
                        CycleActionResult.Stale, CycleActionResult.Missing -> TimelineNotice.STALE
                        is CycleActionResult.NotAllowed -> TimelineNotice.NOT_ALLOWED
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: SQLiteException) {
                    TimelineNotice.FAILED
                } catch (_: IllegalStateException) {
                    TimelineNotice.FAILED
                } finally {
                    mutableBusy.value = false
                }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
