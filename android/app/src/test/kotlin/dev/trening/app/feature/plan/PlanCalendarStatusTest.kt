package dev.trening.app.feature.plan

import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.repo.CalendarDaySummary
import dev.trening.designsystem.component.TgStatus
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TrainingDayRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class PlanCalendarStatusTest {
    private val today = LocalDate.of(2026, 12, 8)

    private fun summary(
        date: LocalDate,
        status: SessionStatus = SessionStatus.PLANNED,
        type: DayType = DayType.UPPER,
        cycleId: Long = 1,
    ) = CalendarDaySummary(
        date = date,
        cycleId = cycleId,
        day =
            PlanDayEntity(
                cycleId = cycleId,
                planVersionId = 1,
                planWeekId = 1,
                date = date,
                weekIndex = 1,
                dayType = type,
                dayRole = if (type == DayType.ODMOR) TrainingDayRole.REST else TrainingDayRole.PERFORMANCE,
                title = if (type == DayType.ODMOR) "Odmor" else "Gornji deo",
            ),
        status = status,
    )

    private fun cycle(
        id: Long,
        status: CycleStatus,
        start: LocalDate,
        end: LocalDate,
    ) = TimelineCycle(
        id = id,
        version = 1,
        ordinal = id.toInt(),
        status = status,
        template = TemplateId.ZIMSKI,
        lockedGoal = null,
        plannedGoal = null,
        provisional = status == CycleStatus.PROPOSED,
        start = start,
        end = end,
        actualStart = null,
        actualEnd = null,
        phases = emptyList(),
        running = status == CycleStatus.TRAINING,
        hasSessionInProgress = false,
        discardCount = 0,
    )

    @Test
    fun `status sesije ima prednost nad datumom`() {
        val past = today.minusDays(3)
        assertEquals(TgStatus.Done, calendarStatus(summary(past, SessionStatus.COMPLETED), today))
        assertEquals(TgStatus.Partial, calendarStatus(summary(past, SessionStatus.PARTIAL), today))
        assertEquals(TgStatus.Skipped, calendarStatus(summary(past, SessionStatus.SKIPPED), today))
        assertEquals(TgStatus.Today, calendarStatus(summary(today, SessionStatus.IN_PROGRESS), today))
        assertEquals(TgStatus.Done, calendarStatus(summary(today, SessionStatus.COMPLETED, DayType.ODMOR), today))
    }

    @Test
    fun `odmor, danas, propusteno i planirano`() {
        assertEquals(TgStatus.Rest, calendarStatus(summary(today, type = DayType.ODMOR), today))
        assertEquals(TgStatus.Rest, calendarStatus(summary(today.minusDays(1), type = DayType.ODMOR), today))
        assertEquals(TgStatus.Today, calendarStatus(summary(today), today))
        assertEquals(TgStatus.Today, calendarStatus(summary(today, SessionStatus.ADJUSTED), today))
        assertEquals(TgStatus.Missed, calendarStatus(summary(today.minusDays(1)), today))
        assertEquals(TgStatus.Missed, calendarStatus(summary(today.minusDays(1), SessionStatus.ADJUSTED), today))
        assertEquals(TgStatus.Planned, calendarStatus(summary(today.plusDays(1)), today))
        assertEquals(TgStatus.Planned, calendarStatus(summary(today.plusDays(1), SessionStatus.ADJUSTED), today))
    }

    @Test
    fun `celije meseca - plan, okvirni ciklus, danas bez plana i van meseca`() {
        val month = YearMonth.of(2026, 12)
        val cycles =
            listOf(
                cycle(1, CycleStatus.TRAINING, LocalDate.of(2026, 11, 2), LocalDate.of(2026, 12, 13)),
                cycle(2, CycleStatus.PROPOSED, LocalDate.of(2026, 12, 7), LocalDate.of(2027, 1, 17)),
            )
        val summaries =
            listOf(
                summary(LocalDate.of(2026, 11, 30), SessionStatus.COMPLETED),
                summary(LocalDate.of(2026, 12, 1), SessionStatus.COMPLETED),
                summary(LocalDate.of(2026, 12, 7)),
            )
        val cells = calendarCells(month, summaries, cycles, today)
        assertNull("dan van meseca", cells[LocalDate.of(2026, 11, 30)])
        assertEquals(TgStatus.Done, cells.getValue(LocalDate.of(2026, 12, 1)).status)
        assertEquals(1L, cells.getValue(LocalDate.of(2026, 12, 1)).cycleId)
        // plan ima prednost nad okvirnim ciklusom
        assertEquals(TgStatus.Missed, cells.getValue(LocalDate.of(2026, 12, 7)).status)
        val todayCell = cells.getValue(today)
        assertEquals(TgStatus.Provisional, todayCell.status)
        assertTrue(todayCell.isToday)
        assertNull("okvirni dan se ne otvara", todayCell.cycleId)
        assertEquals(TgStatus.Provisional, cells.getValue(LocalDate.of(2026, 12, 31)).status)
        assertNull("bez plana i van okvirnog ciklusa", cells[LocalDate.of(2026, 12, 2)])
    }

    @Test
    fun `danas bez plana dobija prsten bez statusa`() {
        val cells = calendarCells(YearMonth.of(2026, 12), emptyList(), emptyList(), today)
        val cell = cells.getValue(today)
        assertTrue(cell.isToday)
        assertNull(cell.status)
        assertNull(cell.cycleId)
        assertEquals(1, cells.size)
        assertFalse(calendarCells(YearMonth.of(2027, 1), emptyList(), emptyList(), today).containsKey(today))
    }

    @Test
    fun `kalendar cita samo zapocete cikluse`() {
        val start = LocalDate.of(2026, 11, 2)
        val ids =
            startedCycleIds(
                listOf(
                    cycle(1, CycleStatus.COMPLETED, start, start),
                    cycle(2, CycleStatus.ABORTED, start, start),
                    cycle(3, CycleStatus.TRAINING, start, start),
                    cycle(4, CycleStatus.PROPOSED, start, start),
                ),
            )
        assertEquals(listOf(1L, 2L, 3L), ids)
    }
}
