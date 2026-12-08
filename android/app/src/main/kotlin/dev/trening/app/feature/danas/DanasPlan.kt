package dev.trening.app.feature.danas

import androidx.compose.runtime.Composable
import dev.trening.app.feature.plan.CalendarCell
import dev.trening.app.feature.plan.PlanContent
import dev.trening.app.feature.plan.PlanTimelineBuilder
import dev.trening.app.feature.plan.TimelineCycle
import dev.trening.app.feature.plan.calendarCells
import dev.trening.app.feature.plan.planContent
import dev.trening.app.feature.plan.startedCycleIds
import dev.trening.app.format.Notation
import dev.trening.data.db.mapper.toGeneratedBlock
import dev.trening.data.repo.CalendarDaySummary
import dev.trening.data.repo.StoredPlanDay
import dev.trening.data.repo.TodayView
import dev.trening.engine.model.DayType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

// Šta "Danas" čita iz sačuvanog plana pored `TodayLoader`-a (D236): tekuća nedelja za traku i vežbe današnjeg dana.
// Samo čitanje; odluka o sledećem koraku ostaje u loader-u.

private const val DAYS_IN_WEEK = 7L

/** Ciklusi makrociklusa (za okvirne dane) i sačuvani dani tekuće nedelje. */
internal data class DanasWeek(
    val cycles: List<TimelineCycle> = emptyList(),
    val days: List<CalendarDaySummary> = emptyList(),
)

/** Vežba današnjeg dana u kratkom spisku na kartici; [dose] je prazan za penalty stavku. */
internal data class TodayExercise(
    val name: String,
    val dose: String,
)

internal data class DanasPlan(
    val week: DanasWeek = DanasWeek(),
    val exercises: List<TodayExercise> = emptyList(),
)

internal fun mondayOf(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/** Sedam ćelija trake, od ponedeljka; datum bez plana je siv i ne otvara se (osim što danas ima prsten). */
internal fun weekCells(
    today: LocalDate,
    week: DanasWeek,
): Map<LocalDate, CalendarCell> {
    val monday = mondayOf(today)
    val cells = calendarCells(monday, monday.plusDays(DAYS_IN_WEEK - 1), week.days, week.cycles, today)
    return (0 until DAYS_IN_WEEK)
        .map(monday::plusDays)
        .associateWith { cells[it] ?: CalendarCell(it, null, it == today, null, null) }
}

/** Stavke važeće (prilagođene) doze, redom kojim ih crta ekran dana. */
internal fun todayExercises(day: StoredPlanDay): List<TodayExercise> =
    day.adjusted.tree.blocks
        .sortedBy { it.block.position }
        .flatMap { stored ->
            val block = stored.toGeneratedBlock()
            block.items.map { item ->
                TodayExercise(
                    name = Notation.exerciseName(item.exerciseCode),
                    dose = if (Notation.isPenaltyItem(block, item)) "" else Notation.itemDose(block, item),
                )
            }
        }

/** Nedelja ide preko svih započetih ciklusa (kao kalendar na tabu Plan), pa i kad prelazi granicu ciklusa. */
@OptIn(ExperimentalCoroutinesApi::class)
private fun DanasDependencies.observeWeek(today: LocalDate): Flow<DanasWeek> {
    val monday = mondayOf(today)
    // `flow` odlaže dodir baze: zatvorena sesija je greška toka, a ne kompozicije.
    return flow {
        val plan = planRepository
        emitAll(
            session.macrocycleTimelineRepository.observe().flatMapLatest { stored ->
                val cycles = stored?.let { PlanTimelineBuilder.build(it, today).cycles }.orEmpty()
                plan
                    .observeCalendar(startedCycleIds(cycles), monday, monday.plusDays(DAYS_IN_WEEK - 1))
                    .map { DanasWeek(cycles, it) }
            },
        )
    }
}

@Composable
internal fun danasPlan(
    dependencies: DanasDependencies,
    view: TodayView,
): DanasPlan {
    val week = planContent("danasWeek:${view.date}", source = { dependencies.observeWeek(view.date) })
    val training = view.day != null && view.day?.dayType != DayType.ODMOR
    val day =
        if (training) {
            val cycleId = view.cycle?.id
            planContent<StoredPlanDay>("danasDay:${view.date}:$cycleId", source = {
                flow<StoredPlanDay?> { emitAll(dependencies.planRepository.observeDay(view.date, cycleId)) }
            })
        } else {
            null
        }
    return DanasPlan(
        week = (week as? PlanContent.Loaded)?.value ?: DanasWeek(),
        exercises = (day as? PlanContent.Loaded)?.value?.let(::todayExercises).orEmpty(),
    )
}
