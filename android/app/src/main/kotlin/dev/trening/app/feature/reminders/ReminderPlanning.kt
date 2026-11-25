package dev.trening.app.feature.reminders

import dev.trening.data.prefs.ReminderEntry
import dev.trening.data.prefs.ReminderKind
import dev.trening.data.prefs.ReminderPlan
import dev.trening.data.prefs.ReminderSettings
import dev.trening.data.repo.ReminderCalendar
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Danas i narednih šest lokalnih datuma. Raniji termini danas i dalje važe za prikaz u aplikaciji. */
internal const val REMINDER_WINDOW_DAYS = 7L

internal fun buildReminderPlan(
    now: Instant,
    zone: ZoneId,
    calendar: ReminderCalendar,
    settings: ReminderSettings,
): ReminderPlan {
    val today = LocalDate.ofInstant(now, zone)
    val through = today.plusDays(REMINDER_WINDOW_DAYS - 1)
    val entries =
        buildList {
            calendar.trainingDates.forEach { addReminder(ReminderKind.CHECK_IN, it, settings, zone, today, through) }
            calendar.elbowUpperDates.forEach {
                addReminder(ReminderKind.MORNING_PAIN, it.plusDays(1), settings, zone, today, through)
            }
        }.distinct().sortedBy { it.atEpochMs }
    return ReminderPlan(now.toEpochMilli(), entries, zone.id)
}

private fun MutableList<ReminderEntry>.addReminder(
    kind: ReminderKind,
    date: LocalDate,
    settings: ReminderSettings,
    zone: ZoneId,
    today: LocalDate,
    through: LocalDate,
) {
    if (date in today..through) reminderOn(kind, date, settings, zone)?.let(::add)
}

/** Promena zone čuva lokalne datume i nameravano vreme, uključujući prelaze letnjeg računanja vremena. */
internal fun retimeReminderPlan(
    stored: ReminderPlan,
    settings: ReminderSettings,
    zone: ZoneId,
): ReminderPlan {
    val previousZone = stored.zoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zone
    val entries =
        stored.entries
            .mapNotNull { entry ->
                val date = LocalDate.ofInstant(Instant.ofEpochMilli(entry.atEpochMs), previousZone)
                reminderOn(entry.kind, date, settings, zone)
            }.distinct()
            .sortedBy { it.atEpochMs }
    return stored.copy(entries = entries, zoneId = zone.id)
}

private fun reminderOn(
    kind: ReminderKind,
    date: LocalDate,
    settings: ReminderSettings,
    zone: ZoneId,
): ReminderEntry? {
    val time = settings.timeFor(kind)?.takeIf { it.enabled } ?: return null
    val localTime = LocalTime.ofSecondOfDay(time.minuteOfDay * 60L)
    return ReminderEntry(
        kind,
        date
            .atTime(localTime)
            .atZone(zone)
            .toInstant()
            .toEpochMilli(),
    )
}

internal fun ReminderPlan.dueToday(
    now: Instant,
    zone: ZoneId,
): Set<ReminderKind> {
    val today = LocalDate.ofInstant(now, zone)
    val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
    val elapsedToday = start..now.toEpochMilli()
    return entries.filter { it.atEpochMs in elapsedToday }.mapTo(mutableSetOf()) { it.kind }
}
