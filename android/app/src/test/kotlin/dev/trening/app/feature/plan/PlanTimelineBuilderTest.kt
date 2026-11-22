package dev.trening.app.feature.plan

import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.repo.StoredTimeline
import dev.trening.data.repo.StoredTimelineCycle
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.WeekKind
import dev.trening.engine.periodization.PlannedCycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class PlanTimelineBuilderTest {
    private val start = LocalDate.of(2026, 11, 16)

    private val baseKinds =
        listOf(WeekKind.TEST) + List(6) { WeekKind.TRENING } + listOf(WeekKind.DELOAD, WeekKind.RETEST)

    private fun shape(
        ordinal: Int,
        goal: Goal = Goal.MAX,
        elbow: Int = 0,
    ): PlannedCycle {
        val weeks = 1 + 6 + elbow + 1 + 1
        return PlannedCycle(
            ordinal = ordinal,
            goal = goal,
            templateVersion = "letnji_v1",
            // ciklusi se nadovezuju: retest nedelja prethodnog je test nedelja sledeceg
            startDate = start.plusWeeks(8L * (ordinal - 1)),
            endDate = start.plusWeeks(8L * (ordinal - 1) + weeks).minusDays(1),
            developmentWeeks = 6,
            transitionWeeks = 1,
            elbowDeloadWeeks = elbow,
            provisional = ordinal > 1,
        )
    }

    private fun entity(
        shape: PlannedCycle,
        status: CycleStatus,
        goal: Goal = shape.goal,
        end: LocalDate? = null,
        plannedEnd: LocalDate = shape.endDate,
    ) = CycleEntity(
        id = shape.ordinal.toLong(),
        macrocycleId = 1,
        macrocycleRevisionId = 1,
        sequenceNo = shape.ordinal,
        goal = goal,
        templateId = TemplateId.LETNJI,
        templateVersion = "letnji_v1",
        status = status,
        developmentWeeks = 6,
        plannedStartDate = shape.startDate,
        plannedEndDate = plannedEnd,
        startDate = shape.startDate.takeIf { status != CycleStatus.PROPOSED },
        endDate = end,
        planMarker = EntityMarkers.planCycle(status),
        activeMarker = EntityMarkers.activeCycle(status),
        createdAt = Instant.EPOCH,
    )

    private fun weeks(
        cycleStart: LocalDate,
        kinds: List<WeekKind>,
    ) = kinds.mapIndexed { index, kind ->
        PlanWeekEntity(
            id = index.toLong() + 1,
            planVersionId = 1,
            cycleId = 1,
            weekIndex = index,
            weekKind = kind,
            startDate = cycleStart.plusWeeks(index.toLong()),
            endDate = cycleStart.plusWeeks(index.toLong()).plusDays(6),
        )
    }

    private fun stored(
        kinds: List<WeekKind> = baseKinds,
        macroStatus: MacrocycleStatus = MacrocycleStatus.ACTIVE,
        first: CycleStatus = CycleStatus.TRAINING,
        extra: List<StoredTimelineCycle> = emptyList(),
        firstEnd: LocalDate? = null,
        firstGoal: Goal = Goal.MAX,
        count: Int = 3,
    ): StoredTimeline {
        val one = shape(1)
        val firstCycle =
            StoredTimelineCycle(
                entity(one, first, goal = firstGoal, end = firstEnd),
                one,
                weeks(one.startDate, kinds).takeIf { first != CycleStatus.ABORTED }.orEmpty(),
            )
        val later =
            (2..count).map {
                StoredTimelineCycle(
                    entity(shape(it), CycleStatus.PROPOSED),
                    shape(it),
                    emptyList(),
                )
            }
        return StoredTimeline(
            MacrocycleEntity(
                id = 1,
                status = macroStatus,
                horizonWeeks = 26,
                startDate = start,
                targetEndDate = start.plusWeeks(26),
                plannedEndDate = start.plusWeeks(26),
                createdAt = Instant.EPOCH,
            ),
            null,
            listOf(firstCycle) + later + extra,
        )
    }

    private fun build(
        stored: StoredTimeline,
        today: LocalDate,
    ) = PlanTimelineBuilder.build(stored, today)

    @Test
    fun `okvirni ciklusi su oznaceni i nadovezuju se na kraj prethodnog`() {
        val timeline = build(stored(), start.plusWeeks(2))

        val (first, second, third) = timeline.cycles
        assertFalse(first.provisional)
        assertTrue(second.provisional && third.provisional)
        assertEquals(start.plusWeeks(9).minusDays(1), first.end)
        // retest nedelja prvog ciklusa je test nedelja drugog
        assertEquals(start.plusWeeks(8), second.start)
        assertEquals(second.start, second.phases.first().start)
        assertEquals(WeekKind.TEST, second.phases.first().kind)
        assertTrue(second.phases.all { it.status == PhaseStatus.UPCOMING })
        assertEquals(third.start, second.end.minusDays(6))
    }

    @Test
    fun `odlozen retest pomera okvirne cikluse za nedelju dana`() {
        val before = build(stored(), start.plusWeeks(2))
        val deferred =
            build(
                stored(kinds = baseKinds + WeekKind.RETEST),
                start.plusWeeks(2),
            )

        assertEquals(before.cycles[0].end.plusWeeks(1), deferred.cycles[0].end)
        for (index in 1..2) {
            assertEquals(before.cycles[index].start.plusWeeks(1), deferred.cycles[index].start)
            assertEquals(before.cycles[index].end.plusWeeks(1), deferred.cycles[index].end)
            assertEquals(
                before.cycles[index].phases.map { it.start.plusWeeks(1) },
                deferred.cycles[index].phases.map { it.start },
            )
        }
        assertEquals(deferred.cycles.last().end, deferred.end)
    }

    @Test
    fun `faze aktivnog ciklusa dolaze iz nedelja plana, uzastopne iste vrste su jedna faza`() {
        val kinds =
            listOf(WeekKind.TEST, WeekKind.TRENING, WeekKind.TRENING, WeekKind.LAKAT_DELOAD) +
                List(3) { WeekKind.TRENING } + listOf(WeekKind.DELOAD, WeekKind.TAPER, WeekKind.RETEST)
        val phases = build(stored(kinds), start.plusWeeks(2)).cycles.first().phases

        assertEquals(
            listOf(
                WeekKind.TEST,
                WeekKind.TRENING,
                WeekKind.LAKAT_DELOAD,
                WeekKind.TRENING,
                WeekKind.DELOAD,
                WeekKind.TAPER,
                WeekKind.RETEST,
            ),
            phases.map { it.kind },
        )
        assertEquals(listOf(1, 2, 1, 3, 1, 1, 1), phases.map { it.weeks })
        assertEquals(
            listOf(PhaseStatus.DONE, PhaseStatus.CURRENT, PhaseStatus.UPCOMING),
            phases.take(3).map { it.status },
        )
    }

    @Test
    fun `okvirni razvoj nosi lakat deload nedelje u sebi`() {
        val elbow = shape(2, elbow = 1)
        val base = stored(count = 1)
        val timeline =
            build(
                base.copy(
                    cycles =
                        base.cycles + StoredTimelineCycle(entity(elbow, CycleStatus.PROPOSED), elbow, emptyList()),
                ),
                start,
            )

        val development = timeline.cycles[1].phases.first { it.kind == WeekKind.TRENING }
        assertEquals(7, development.weeks)
        assertEquals(1, development.elbowWeeks)
        assertEquals(
            timeline.cycles[1].end,
            timeline.cycles[1]
                .phases
                .last()
                .end,
        )
    }

    @Test
    fun `zakljucan i planirani cilj su odvojeni`() {
        val timeline = build(stored(firstGoal = Goal.IZGLED), start.plusWeeks(1))

        val (first, second) = timeline.cycles
        assertEquals(Goal.IZGLED, first.lockedGoal)
        assertEquals(Goal.MAX, first.plannedGoal)
        assertNull(second.lockedGoal)
        assertEquals(Goal.MAX, second.plannedGoal)

        val same = build(stored(), start.plusWeeks(1)).cycles.first()
        assertEquals(Goal.MAX, same.lockedGoal)
        assertNull(same.plannedGoal)
    }

    @Test
    fun `odbacivanje je ponudjeno od okvirnog ciklusa do kraja`() {
        val cycles = build(stored(), start).cycles

        assertEquals(listOf(0, 2, 1), cycles.map { it.discardCount })
        assertTrue(cycles[0].running)
        assertFalse(cycles[1].running)
    }

    @Test
    fun `pozicija je ciklus faza i nedelja razvoja`() {
        val timeline = build(stored(), start.plusWeeks(3).plusDays(2))

        val position = timeline.position as TimelinePosition.Running
        assertEquals(1, position.cycle.ordinal)
        assertEquals(3, position.cycleCount)
        assertEquals(WeekKind.TRENING, position.phase?.kind)
        assertEquals(3, position.developmentWeek)
        assertEquals(6, position.developmentWeeks)
        assertEquals(4, position.macroWeek)
    }

    @Test
    fun `pre pocetka pozicija je broj dana do prvog ciklusa`() {
        val timeline = build(stored(first = CycleStatus.PROPOSED, kinds = emptyList()), start.minusDays(3))

        val position = timeline.position as TimelinePosition.Before
        assertEquals(3, position.days)
        assertEquals(start, position.start)
    }

    @Test
    fun `posle prekida nema ciklusa u toku, a sledeci okvirni pocinje dan posle prekida`() {
        val abortedOn = start.plusWeeks(2)
        val timeline = build(stored(first = CycleStatus.ABORTED, firstEnd = abortedOn), abortedOn.plusDays(1))

        assertTrue(timeline.position is TimelinePosition.Between)
        assertEquals(abortedOn.plusDays(1), timeline.cycles[1].start)
        assertTrue(timeline.cycles[0].phases.isEmpty())
        assertEquals(0, timeline.cycles[0].discardCount)
    }

    @Test
    fun `zavrsen makrociklus je zavrsen`() {
        val timeline = build(stored(macroStatus = MacrocycleStatus.COMPLETED, first = CycleStatus.COMPLETED), start)

        assertEquals(TimelinePosition.Finished, timeline.position)
    }
}
