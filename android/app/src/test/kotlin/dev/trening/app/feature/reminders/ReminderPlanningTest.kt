package dev.trening.app.feature.reminders

import dev.trening.data.prefs.ReminderKind
import dev.trening.data.prefs.ReminderSettings
import dev.trening.data.prefs.ReminderTime
import dev.trening.data.repo.ReminderCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ReminderPlanningTest {
    private val today = LocalDate.parse("2026-11-25")
    private val zone = ZoneId.of("Europe/Belgrade")
    private val now = today.atTime(12, 0).atZone(zone).toInstant()
    private val settings = ReminderSettings()

    @Test
    fun `training dates and the morning after upper use the seven local date window`() {
        val calendar =
            ReminderCalendar(
                trainingDates =
                    listOf(
                        today.minusDays(1),
                        today,
                        today.plusDays(2),
                        today.plusDays(6),
                        today.plusDays(7),
                    ),
                elbowUpperDates = listOf(today.minusDays(1), today.plusDays(2), today.plusDays(6)),
            )
        val plan = buildReminderPlan(now, zone, calendar, settings)

        assertEquals(
            listOf(today.atTime(18, 0), today.plusDays(2).atTime(18, 0), today.plusDays(6).atTime(18, 0)),
            plan.entries.filter { it.kind == ReminderKind.CHECK_IN }.map { localTime(it.atEpochMs) },
        )
        assertEquals(
            listOf(today.atTime(8, 0), today.plusDays(3).atTime(8, 0)),
            plan.entries.filter { it.kind == ReminderKind.MORNING_PAIN }.map { localTime(it.atEpochMs) },
        )
        assertEquals(setOf(ReminderKind.MORNING_PAIN), plan.dueToday(now, zone))
    }

    @Test
    fun `disabling reminders prevents future entries and removes them on reschedule`() {
        val calendar = ReminderCalendar(listOf(today), listOf(today))
        val enabled = buildReminderPlan(now, zone, calendar, settings)
        val disabled = ReminderSettings(ReminderTime(false, 1080), ReminderTime(false, 480), false)

        assertTrue(buildReminderPlan(now, zone, calendar, disabled).entries.isEmpty())
        assertTrue(retimeReminderPlan(enabled, disabled, zone).entries.isEmpty())
        assertTrue(
            buildReminderPlan(now, zone, calendar.copy(elbowUpperDates = emptyList()), settings).entries.all {
                it.kind == ReminderKind.CHECK_IN
            },
        )
    }

    @Test
    fun `time zone change moves the alarm but preserves the local date and selected time`() {
        val calendar = ReminderCalendar(listOf(today), emptyList())
        val stored = buildReminderPlan(now, zone, calendar, settings)
        val destination = ZoneId.of("America/New_York")
        val retimed = retimeReminderPlan(stored, settings, destination)

        assertEquals(
            today
                .atTime(18, 0)
                .atZone(destination)
                .toInstant()
                .toEpochMilli(),
            retimed.entries.single().atEpochMs,
        )
        assertEquals(destination.id, retimed.zoneId)
    }

    private fun localTime(atMs: Long) = Instant.ofEpochMilli(atMs).atZone(zone).toLocalDateTime()
}
