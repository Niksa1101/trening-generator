package dev.trening.app.feature.reminders

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.trening.app.R
import dev.trening.app.TreningApp
import dev.trening.app.di.AppContainer
import dev.trening.app.time.AppClock
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.prefs.ReminderEntry
import dev.trening.data.prefs.ReminderKind
import dev.trening.data.prefs.ReminderPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ReminderDeliveryInstrumentedTest {
    @Test
    fun androidIsporucujePodsetnikPoslePromeneZone(): Unit =
        runBlocking {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val app = instrumentation.targetContext.applicationContext as TreningApp
            instrumentation.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS)
            val manager = app.getSystemService(NotificationManager::class.java)
            val notifier = ReminderNotifier(app)
            val scheduler = AlarmScheduler(app)
            val scope = CoroutineScope(Dispatchers.IO)
            val file = File(app.cacheDir, "reminder-${UUID.randomUUID()}.preferences_pb")
            val prefs = AppPreferences(PreferenceDataStoreFactory.create(scope = scope) { file })
            val clock =
                object : AppClock {
                    @Volatile
                    var currentZone: ZoneId = ZoneOffset.ofHours(-1)

                    override fun now(): Instant = Instant.now()

                    override fun zone(): ZoneId = currentZone
                }
            val container = AppContainer(app, clock, preferencesFactory = { prefs })
            app.overrideContainer(container)
            notifier.clear(ReminderKind.CHECK_IN)
            try {
                assertTrue(notifier.canNotify())
                val expected =
                    clock
                        .now()
                        .plusSeconds(15)
                        .truncatedTo(ChronoUnit.MINUTES)
                        .plus(1, ChronoUnit.MINUTES)
                val localTime = expected.atOffset(ZoneOffset.UTC)
                val minutes = localTime.hour * 60 + localTime.minute
                prefs.updateReminderSettings {
                    it.copy(checkIn = it.checkIn.copy(enabled = true, minuteOfDay = minutes))
                }
                val originalTime = localTime.toLocalDateTime().atZone(clock.zone()).toInstant()
                val original = ReminderEntry(ReminderKind.CHECK_IN, originalTime.toEpochMilli())
                prefs.setReminderPlan(ReminderPlan(entries = listOf(original), zoneId = clock.zone().id))

                container.reminderCoordinator.reschedule()
                clock.currentZone = ZoneOffset.UTC
                container.reminderCoordinator.reschedule()
                val rescheduled = prefs.reminderPlan.first()
                val entry = rescheduled.entries.single()
                assertEquals(expected.toEpochMilli(), entry.atEpochMs)

                val notification =
                    withTimeout(Duration.ofMinutes(12).toMillis()) {
                        var found = manager.activeNotifications.firstOrNull { it.notification.channelId == "reminders" }
                        while (found == null) {
                            delay(500)
                            found = manager.activeNotifications.firstOrNull { it.notification.channelId == "reminders" }
                        }
                        found
                    }
                assertTrue(notification.postTime >= expected.toEpochMilli())
                val extras = notification.notification.extras
                assertEquals(
                    app.getString(R.string.reminder_notification_check_in),
                    extras.getCharSequence(Notification.EXTRA_TEXT).toString(),
                )
            } finally {
                val scheduled = prefs.reminderPlan.first()
                scheduler.update(scheduled, ReminderPlan(), clock.now(), clock.zone())
                notifier.clear(ReminderKind.CHECK_IN)
                app.overrideContainer(null)
                scope.cancel()
                file.delete()
            }
        }
}
