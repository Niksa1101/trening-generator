package dev.trening.app.feature.plan

import dev.trening.data.repo.CalendarDaySummary
import dev.trening.designsystem.component.TgStatus
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.SessionStatus
import java.time.LocalDate
import java.time.YearMonth

// Mapiranje sačuvanog stanja na statuse mesečnog kalendara (D235-plan). Čiste funkcije: nema baze ni sata,
// današnji datum je ulaz. "Propušteno" postoji samo u prikazu: baza nema taj status.

/** Status dana u kalendaru; redosled pravila je iz plana redizajna (faza 2). */
internal fun calendarStatus(
    summary: CalendarDaySummary,
    today: LocalDate,
): TgStatus =
    when {
        summary.status == SessionStatus.COMPLETED -> TgStatus.Done
        summary.status == SessionStatus.PARTIAL -> TgStatus.Partial
        summary.status == SessionStatus.SKIPPED -> TgStatus.Skipped
        summary.status == SessionStatus.IN_PROGRESS -> TgStatus.Today
        summary.day.dayType == DayType.ODMOR -> TgStatus.Rest
        summary.date == today -> TgStatus.Today
        summary.date < today -> TgStatus.Missed
        else -> TgStatus.Planned
    }

/** Jedan datum kalendara. [cycleId] `null` znači da se dan ne otvara (okvirni ciklus ili danas bez plana). */
internal data class CalendarCell(
    val date: LocalDate,
    val status: TgStatus?,
    val isToday: Boolean,
    val cycleId: Long?,
    /** Naslov dana plana (za TalkBack); `null` van plana. */
    val title: String?,
)

/**
 * Datumi meseca koje kalendar prikazuje: važeći dani plana, dani okvirnih (još nezapočetih) ciklusa kao
 * [TgStatus.Provisional] i današnji dan (prsten) i kad nema plana. Ostali datumi su sivi i nedodirljivi.
 */
internal fun calendarCells(
    month: YearMonth,
    summaries: List<CalendarDaySummary>,
    cycles: List<TimelineCycle>,
    today: LocalDate,
): Map<LocalDate, CalendarCell> = calendarCells(month.atDay(1), month.atEndOfMonth(), summaries, cycles, today)

/** Isto za opseg datuma (nedeljna traka na Danas, D236). */
internal fun calendarCells(
    first: LocalDate,
    last: LocalDate,
    summaries: List<CalendarDaySummary>,
    cycles: List<TimelineCycle>,
    today: LocalDate,
): Map<LocalDate, CalendarCell> {
    val cells = linkedMapOf<LocalDate, CalendarCell>()
    for (summary in summaries) {
        if (summary.date < first || summary.date > last) continue
        cells[summary.date] =
            CalendarCell(
                date = summary.date,
                status = calendarStatus(summary, today),
                isToday = summary.date == today,
                cycleId = summary.cycleId,
                title = summary.day.title,
            )
    }
    for (cycle in cycles.filter { it.status == CycleStatus.PROPOSED }) {
        var date = maxOf(cycle.start, first)
        val end = minOf(cycle.end, last)
        while (date <= end) {
            if (date !in cells) cells[date] = CalendarCell(date, TgStatus.Provisional, date == today, null, null)
            date = date.plusDays(1)
        }
    }
    if (today in first..last && today !in cells) cells[today] = CalendarCell(today, null, true, null, null)
    return cells
}

/** Ciklusi čiji dani plana postoje u bazi (započeti, uključujući završene i prekinute). */
internal fun startedCycleIds(cycles: List<TimelineCycle>): List<Long> =
    cycles.filter { it.status != CycleStatus.PROPOSED && it.status != CycleStatus.DISCARDED }.map { it.id }
