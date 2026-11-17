package dev.trening.engine.legacy

import dev.trening.engine.calendar.addDays
import dev.trening.engine.calendar.toDayNumber
import dev.trening.engine.model.TemplateWeek
import dev.trening.engine.model.WeekKind

// Kalendar ciklusa legacy generatora (TS `buildCalendar` iz `generate.ts`); deli ga `generateCycle` (T068).

/** PRD F7.10: lakat deload posle svake 3 trening nedelje. */
const val ELBOW_DELOAD_EVERY: Int = 3

private const val DAYS_IN_WEEK = 7

/** Jedna kalendarska nedelja ciklusa. */
data class CalendarWeek(
    val weekIndex: Int,
    val weekKind: WeekKind,
    /** Nedelja sablona (trening, lakat deload) ili deload 1/2. */
    val templateWeek: TemplateWeek?,
    /** Redni broj nedelje sablona (0...) za trening i lakat deload. */
    val trainingOrdinal: Int?,
    val startDate: String,
)

/**
 * Kalendar ciklusa (PRD 3.1, F7.10): test -> trening (u lakat rezimu posle svake 3 trening nedelje ubacuje se
 * lakat deload sa sledecom nedeljom sablona, pa ista nedelja normalno) -> deload 1, 2 -> retest.
 */
fun buildCalendar(
    startDate: String,
    weeks: List<TemplateWeek>,
    deload: List<TemplateWeek>,
    elbowMode: Boolean,
): List<CalendarWeek> {
    toDayNumber(startDate)
    val out = mutableListOf<CalendarWeek>()

    fun push(
        kind: WeekKind,
        templateWeek: TemplateWeek?,
        ordinal: Int?,
    ) {
        out += CalendarWeek(out.size, kind, templateWeek, ordinal, addDays(startDate, DAYS_IN_WEEK * out.size))
    }
    push(WeekKind.TEST, null, null)
    weeks.forEachIndexed { i, tw ->
        if (elbowMode && i > 0 && i % ELBOW_DELOAD_EVERY == 0) push(WeekKind.LAKAT_DELOAD, tw, i)
        push(WeekKind.TRENING, tw, i)
    }
    for (dw in deload) push(WeekKind.DELOAD, dw, null)
    push(WeekKind.RETEST, null, null)
    return out
}
