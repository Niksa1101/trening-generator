package dev.trening.app.feature.plan

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.data.repo.CalendarDaySummary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

/** Izvor dana kalendara (`PlanRepository.observeCalendar`); test ga zamenjuje lažnim. */
internal fun interface CalendarSource {
    fun observe(
        cycleIds: List<Long>,
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<CalendarDaySummary>>
}

/** Prikazan mesec sa granicama makrociklusa i sačuvanim danima tog meseca. */
internal data class CalendarMonth(
    val timeline: MacrocycleTimeline,
    val month: YearMonth,
    val canPrev: Boolean,
    val canNext: Boolean,
    val days: List<CalendarDaySummary>,
)

/**
 * Mesečni kalendar taba Plan (D235-plan). Ciklusi dolaze iz vremenske linije ([timeline]); izabrani mesec se čuva
 * u [saved] (preživi rotaciju i smrt procesa). Početni mesec je mesec od [today], ograničen na opseg makrociklusa.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class PlanCalendarViewModel(
    timeline: Flow<PlanContent<MacrocycleTimeline>>,
    private val source: CalendarSource,
    private val today: LocalDate,
    private val saved: SavedStateHandle,
) : ViewModel() {
    val content: StateFlow<PlanContent<CalendarMonth>> =
        combine(timeline, saved.getStateFlow<String?>(KEY_MONTH, null)) { state, month -> state to month }
            .flatMapLatest { (state, month) -> monthOf(state, month) }
            .catch { emit(PlanContent.Unavailable) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), PlanContent.Loading)

    /** Prethodni (-1) ili sledeći (+1) mesec; granice makrociklusa se poštuju i kad strelica zakasni. */
    fun move(months: Long) {
        val current = (content.value as? PlanContent.Loaded)?.value ?: return
        val target = current.month.plusMonths(months)
        if ((months < 0 && current.canPrev) || (months > 0 && current.canNext)) saved[KEY_MONTH] = target.toString()
    }

    private fun monthOf(
        state: PlanContent<MacrocycleTimeline>,
        selected: String?,
    ): Flow<PlanContent<CalendarMonth>> {
        val value =
            when (state) {
                PlanContent.Loading -> return flowOf(PlanContent.Loading)
                PlanContent.Unavailable -> return flowOf(PlanContent.Unavailable)
                is PlanContent.Loaded -> state.value ?: return flowOf(PlanContent.Loaded(null))
            }
        val first = YearMonth.from(value.start)
        val last = maxOf(first, YearMonth.from(value.end))
        val month = (selected?.let(YearMonth::parse) ?: YearMonth.from(today)).coerceIn(first, last)
        return source
            .observe(startedCycleIds(value.cycles), month.atDay(1), month.atEndOfMonth())
            .map { PlanContent.Loaded(CalendarMonth(value, month, month > first, month < last, it)) }
    }

    private companion object {
        const val KEY_MONTH = "plan_calendar_month"
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
