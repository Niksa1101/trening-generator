package dev.trening.app.feature.plan

import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.repo.StoredTimeline
import dev.trening.data.repo.StoredTimelineCycle
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.WeekKind
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// Vremenska linija makrociklusa (T067, PRD F4.3, D192). Čista funkcija nad sačuvanim stanjem i današnjim datumom:
// nema baze, sata ni zone. Datumi okvirnih ciklusa se računaju nadovezivanjem na stvaran kraj prethodnog ciklusa,
// pa se pomeraju kad se pomeri retest ili deload.

internal enum class PhaseStatus { DONE, CURRENT, UPCOMING }

/** Jedna faza ciklusa. [elbowWeeks] > 0 samo kod okvirnog razvoja koji u sebi nosi lakat deload nedelje. */
internal data class TimelinePhase(
    val kind: WeekKind,
    val start: LocalDate,
    val end: LocalDate,
    val weeks: Int,
    val status: PhaseStatus,
    val elbowWeeks: Int = 0,
)

internal data class TimelineCycle(
    val id: Long,
    val version: Int,
    val ordinal: Int,
    val status: CycleStatus,
    val template: TemplateId,
    /** Cilj zaključan početkom ciklusa; `null` dok ciklus nije počeo. */
    val lockedGoal: Goal?,
    /** Cilj iz okvirnog plana: uvek za okvirni ciklus, a za počet samo kad se razlikuje od zaključanog. */
    val plannedGoal: Goal?,
    /** Okvirni ciklus iza prvog: cilj i datumi se još mogu promeniti (F14.2). */
    val provisional: Boolean,
    val start: LocalDate,
    val end: LocalDate,
    val actualStart: LocalDate?,
    val actualEnd: LocalDate?,
    val phases: List<TimelinePhase>,
    /** Ciklus je u toku (od testa do procene); samo takav se prekida. */
    val running: Boolean,
    val hasSessionInProgress: Boolean,
    /** Koliko okvirnih ciklusa uklanja odbacivanje ovog (on i svi posle njega); 0 = ne može. */
    val discardCount: Int,
)

internal sealed interface TimelinePosition {
    /** Prvi ciklus još nije počeo. */
    data class Before(
        val start: LocalDate,
        val days: Int,
    ) : TimelinePosition

    /** Ciklus je u toku; [phase] je `null` kad danas ne pada ni u jednu fazu (npr. plan još nije upisan). */
    data class Running(
        val cycle: TimelineCycle,
        val cycleCount: Int,
        val phase: TimelinePhase?,
        val weekInPhase: Int,
        /** "Razvoj, nedelja X od Y" kroz sve razvojne faze ciklusa. */
        val developmentWeek: Int?,
        val developmentWeeks: Int?,
        val macroWeek: Int,
        val macroWeeks: Int,
    ) : TimelinePosition

    /** Nijedan ciklus nije u toku (prekinut ili završen, sledeći još nije počeo). */
    data class Between(
        val next: TimelineCycle?,
    ) : TimelinePosition

    data object Finished : TimelinePosition
}

internal data class MacrocycleTimeline(
    val status: MacrocycleStatus,
    val start: LocalDate,
    val end: LocalDate,
    val priorities: Map<Goal, Int>,
    val cycles: List<TimelineCycle>,
    val position: TimelinePosition,
)

internal object PlanTimelineBuilder {
    private const val DAYS_PER_WEEK = 7
    private const val LAST_WEEK_OFFSET = 6L

    fun build(
        stored: StoredTimeline,
        today: LocalDate,
    ): MacrocycleTimeline {
        val ordered = stored.cycles.sortedBy { it.cycle.sequenceNo }
        val ranges = ranges(ordered)
        val cycles =
            ordered.mapIndexed { index, item ->
                val (start, end) = ranges[index]
                cycle(item, start, end, today, discardCount(ordered, index))
            }
        val macro = stored.macrocycle
        val start = cycles.firstOrNull()?.start ?: macro.startDate
        val end = cycles.lastOrNull()?.end ?: macro.plannedEndDate ?: macro.targetEndDate
        return MacrocycleTimeline(
            status = macro.status,
            start = start,
            end = end,
            priorities = stored.revision?.let(::prioritiesOf).orEmpty(),
            cycles = cycles,
            position = position(macro.status, cycles, today, start, end),
        )
    }

    /**
     * Odbacivanje ide od izabranog okvirnog ciklusa do kraja: ne sme ostati rupa, a kasniji ciklusi zavise od
     * prethodnih (D192). Zato je ponuđeno samo kad je i svaki kasniji ciklus okvirni, i uvek ostaje bar jedan raniji.
     */
    private fun discardCount(
        ordered: List<StoredTimelineCycle>,
        index: Int,
    ): Int {
        val tail = ordered.drop(index)
        val allProposed = tail.all { it.cycle.status == CycleStatus.PROPOSED }
        return if (index > 0 && isProvisional(ordered[index]) && allProposed) tail.size else 0
    }

    private fun prioritiesOf(revision: MacrocycleRevisionEntity): Map<Goal, Int> =
        linkedMapOf(
            Goal.MAX to revision.priorityMaxPct,
            Goal.IZDRZLJIVOST to revision.priorityIzdrzljivostPct,
            Goal.IZGLED to revision.priorityIzgledPct,
        ).filterValues { it > 0 }

    /** Okvirni ciklus iza prvog koji još nije počeo (F14.2). */
    private fun isProvisional(item: StoredTimelineCycle): Boolean =
        item.cycle.status == CycleStatus.PROPOSED && (item.planned?.provisional ?: (item.cycle.sequenceNo > 1))

    /**
     * Početak i kraj svakog ciklusa. Počeo ili prekinut ciklus nosi stvarne datume; okvirni se nadovezuje na kraj
     * prethodnog (retest nedelja prethodnog je test nedelja sledećeg), uz trajanje iz okvirnog plana. Posle prekinutog
     * ciklusa počinje nov test sledećeg dana.
     */
    private fun ranges(ordered: List<StoredTimelineCycle>): List<Pair<LocalDate, LocalDate>> {
        val result = mutableListOf<Pair<LocalDate, LocalDate>>()
        var previous: StoredTimelineCycle? = null
        for (item in ordered) {
            val cycle = item.cycle
            val range =
                when (cycle.status) {
                    CycleStatus.PROPOSED -> {
                        val length = ChronoUnit.DAYS.between(cycle.plannedStartDate, cycle.plannedEndDate)
                        val before = result.lastOrNull()
                        val start =
                            when {
                                before == null || previous == null -> cycle.plannedStartDate
                                previous.cycle.status == CycleStatus.ABORTED -> before.second.plusDays(1)
                                else -> before.second.minusDays(LAST_WEEK_OFFSET)
                            }
                        start to start.plusDays(length)
                    }
                    CycleStatus.ABORTED ->
                        (cycle.startDate ?: cycle.plannedStartDate) to (cycle.endDate ?: cycle.plannedEndDate)
                    else ->
                        (cycle.startDate ?: cycle.plannedStartDate) to
                            (item.weeks.lastOrNull()?.endDate ?: cycle.endDate ?: cycle.plannedEndDate)
                }
            result += range
            previous = item
        }
        return result
    }

    private fun cycle(
        item: StoredTimelineCycle,
        start: LocalDate,
        end: LocalDate,
        today: LocalDate,
        discardCount: Int,
    ): TimelineCycle {
        val entity = item.cycle
        val started = entity.status != CycleStatus.PROPOSED
        val provisional = isProvisional(item)
        val plannedGoal = item.planned?.goal
        return TimelineCycle(
            id = entity.id,
            version = entity.version,
            ordinal = entity.sequenceNo,
            status = entity.status,
            template = entity.templateId,
            lockedGoal = entity.goal.takeIf { started },
            plannedGoal = if (started) plannedGoal?.takeIf { it != entity.goal } else plannedGoal ?: entity.goal,
            provisional = provisional,
            start = start,
            end = end,
            actualStart = entity.startDate,
            actualEnd = entity.endDate,
            phases = phases(item, start, today, provisional),
            running = entity.activeMarker != null,
            hasSessionInProgress = item.hasSessionInProgress,
            discardCount = discardCount,
        )
    }

    private fun phases(
        item: StoredTimelineCycle,
        start: LocalDate,
        today: LocalDate,
        provisional: Boolean,
    ): List<TimelinePhase> {
        val status = item.cycle.status
        if (status == CycleStatus.ABORTED || status == CycleStatus.DISCARDED) return emptyList()
        if (status != CycleStatus.PROPOSED && item.weeks.isNotEmpty()) return fromWeeks(item, today)
        val shape = item.planned ?: return emptyList()
        val phases = mutableListOf<Triple<WeekKind, Int, Int>>()
        phases += Triple(WeekKind.TEST, 1, 0)
        phases += Triple(WeekKind.TRENING, shape.developmentWeeks + shape.elbowDeloadWeeks, shape.elbowDeloadWeeks)
        phases += Triple(WeekKind.DELOAD, 1, 0)
        if (shape.transitionWeeks > 1) phases += Triple(WeekKind.TAPER, shape.transitionWeeks - 1, 0)
        phases += Triple(WeekKind.RETEST, 1, 0)
        var cursor = start
        return phases.map { (kind, weeks, elbow) ->
            val phaseStart = cursor
            val phaseEnd = phaseStart.plusDays(weeks * DAYS_PER_WEEK - 1L)
            cursor = phaseEnd.plusDays(1)
            TimelinePhase(kind, phaseStart, phaseEnd, weeks, statusOf(phaseStart, phaseEnd, today, provisional), elbow)
        }
    }

    /** Uzastopne nedelje iste vrste čine jednu fazu; datumi su iz važećeg (reviziranog) plana. */
    private fun fromWeeks(
        item: StoredTimelineCycle,
        today: LocalDate,
    ): List<TimelinePhase> {
        val runs = mutableListOf<MutableList<PlanWeekEntity>>()
        for (week in item.weeks.sortedBy { it.weekIndex }) {
            val last = runs.lastOrNull()
            if (last != null && last.last().weekKind == week.weekKind) last += week else runs += mutableListOf(week)
        }
        return runs.map { run ->
            val first = run.first().startDate
            val last = run.last().endDate
            TimelinePhase(run.first().weekKind, first, last, run.size, statusOf(first, last, today, false))
        }
    }

    private fun statusOf(
        start: LocalDate,
        end: LocalDate,
        today: LocalDate,
        provisional: Boolean,
    ): PhaseStatus =
        when {
            provisional || today < start -> PhaseStatus.UPCOMING
            today > end -> PhaseStatus.DONE
            else -> PhaseStatus.CURRENT
        }

    private fun position(
        status: MacrocycleStatus,
        cycles: List<TimelineCycle>,
        today: LocalDate,
        start: LocalDate,
        end: LocalDate,
    ): TimelinePosition {
        if (status == MacrocycleStatus.COMPLETED ||
            status == MacrocycleStatus.ARCHIVED
        ) {
            return TimelinePosition.Finished
        }
        val running = cycles.firstOrNull { it.running }
        if (running != null) return runningPosition(running, cycles.size, today, start, end)
        val first = cycles.firstOrNull()
        return when {
            first == null -> TimelinePosition.Finished
            today < first.start && first.status == CycleStatus.PROPOSED ->
                TimelinePosition.Before(first.start, ChronoUnit.DAYS.between(today, first.start).toInt())
            today > end -> TimelinePosition.Finished
            else -> TimelinePosition.Between(cycles.firstOrNull { it.status == CycleStatus.PROPOSED })
        }
    }

    private fun runningPosition(
        cycle: TimelineCycle,
        cycleCount: Int,
        today: LocalDate,
        start: LocalDate,
        end: LocalDate,
    ): TimelinePosition.Running {
        val phase = cycle.phases.firstOrNull { today in it.start..it.end }
        val development = cycle.phases.filter { it.kind == WeekKind.TRENING }
        val developmentWeeks = development.sumOf { it.weeks }.takeIf { it > 0 }
        val developmentWeek =
            if (phase?.kind == WeekKind.TRENING && developmentWeeks != null) {
                development.takeWhile { it !== phase }.sumOf { it.weeks } + weekIn(phase, today)
            } else {
                null
            }
        return TimelinePosition.Running(
            cycle = cycle,
            cycleCount = cycleCount,
            phase = phase,
            weekInPhase = phase?.let { weekIn(it, today) } ?: 0,
            developmentWeek = developmentWeek,
            developmentWeeks = developmentWeeks,
            macroWeek =
                (
                    ChronoUnit.DAYS
                        .between(start, today)
                        .toInt()
                        .coerceAtLeast(0) / DAYS_PER_WEEK
                ) + 1,
            macroWeeks = (ChronoUnit.DAYS.between(start, end).toInt() + 1 + DAYS_PER_WEEK - 1) / DAYS_PER_WEEK,
        )
    }

    private fun weekIn(
        phase: TimelinePhase,
        today: LocalDate,
    ): Int = (ChronoUnit.DAYS.between(phase.start, today).toInt() / DAYS_PER_WEEK) + 1
}
