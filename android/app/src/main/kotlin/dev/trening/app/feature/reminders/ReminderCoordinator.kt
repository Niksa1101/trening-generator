package dev.trening.app.feature.reminders

import android.database.sqlite.SQLiteException
import dev.trening.app.di.SessionContainer
import dev.trening.app.log.Logx
import dev.trening.app.time.AppClock
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.prefs.ReminderEntry
import dev.trening.data.prefs.ReminderKind
import dev.trening.data.prefs.ReminderPlan
import dev.trening.data.prefs.ReminderSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.time.LocalDate

internal class ReminderCoordinator(
    private val preferences: AppPreferences,
    private val clock: AppClock,
    private val alarms: AlarmScheduler,
    private val notifier: ReminderNotifier,
    private val clearBackupReminders: () -> Unit,
) {
    private val mutex = Mutex()
    private val mutableOpenRequested = MutableStateFlow(false)
    private var scheduledPlan: ReminderPlan? = null
    val openRequested = mutableOpenRequested.asStateFlow()

    fun requestOpen() {
        mutableOpenRequested.value = true
    }

    fun clearOpenRequest() {
        mutableOpenRequested.value = false
    }

    fun canNotify(): Boolean = notifier.canNotify()

    suspend fun updateSettings(
        session: SessionContainer,
        transform: (ReminderSettings) -> ReminderSettings,
    ) {
        preferences.updateReminderSettings(transform)
        refresh(session)
    }

    suspend fun refresh(session: SessionContainer): ReminderPlan =
        mutex.withLock {
            try {
                val now = clock.now()
                val zone = clock.zone()
                val today = LocalDate.ofInstant(now, zone)
                val settings = preferences.reminderSettings.first()
                if (!settings.checkIn.enabled) notifier.clear(ReminderKind.CHECK_IN)
                if (!settings.morningPain.enabled) notifier.clear(ReminderKind.MORNING_PAIN)
                if (!settings.backupEnabled) clearBackupReminders()
                val calendar = session.reminderCalendarReader.read(today, today.plusDays(REMINDER_WINDOW_DAYS - 1))
                val next = buildReminderPlan(now, zone, calendar, settings)
                val saved = preferences.reminderPlan.first()
                if (!saved.sameScheduleAs(next)) {
                    preferences.setReminderPlan(next)
                }
                if (scheduledPlan?.sameScheduleAs(next) != true) {
                    alarms.schedule(next, now, zone)
                    scheduledPlan = next
                }
                next
            } catch (_: SQLiteException) {
                Logx.w(TAG, "reminder_calendar_unavailable")
                ReminderPlan()
            } catch (_: IllegalStateException) {
                Logx.w(TAG, "reminder_session_closed")
                ReminderPlan()
            } catch (_: IOException) {
                Logx.w(TAG, "reminder_plan_write_failed")
                ReminderPlan()
            }
        }

    /** Pozadina koristi samo DataStore, bez SessionManager-a ili otvaranja baze. */
    suspend fun reschedule() {
        mutex.withLock {
            val zone = clock.zone()
            val stored = preferences.reminderPlan.first()
            val retimed = retimeReminderPlan(stored, preferences.reminderSettings.first(), zone)
            if (retimed != stored) preferences.setReminderPlan(retimed)
            alarms.schedule(retimed, clock.now(), zone)
            scheduledPlan = retimed
        }
    }

    suspend fun fire(entry: ReminderEntry) {
        mutex.withLock {
            val now = clock.now()
            val zone = clock.zone()
            val plan = preferences.reminderPlan.first()
            val enabled =
                preferences.reminderSettings
                    .first()
                    .timeFor(entry.kind)
                    ?.enabled == true
            if (enabled && entry in plan.entries && entry.kind in plan.dueToday(now, zone)) notifier.post(entry.kind)
        }
    }

    fun dueInApp(plan: ReminderPlan): Set<ReminderKind> =
        if (canNotify()) emptySet() else plan.dueToday(clock.now(), clock.zone())

    suspend fun cancelAll() {
        mutex.withLock {
            clearOpenRequest()
            alarms.cancelAll()
            scheduledPlan = null
            preferences.setReminderPlan(ReminderPlan())
        }
    }

    private companion object {
        const val TAG = "Reminders"
    }
}

private fun ReminderPlan.sameScheduleAs(other: ReminderPlan): Boolean =
    entries == other.entries && zoneId == other.zoneId
