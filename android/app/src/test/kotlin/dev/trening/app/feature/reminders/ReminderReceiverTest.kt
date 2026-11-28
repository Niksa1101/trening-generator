package dev.trening.app.feature.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.MainActivity
import dev.trening.app.TreningApp
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.backup.InMemoryPreferencesStore
import dev.trening.app.feature.danas.DanasFixture
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.prefs.ReminderEntry
import dev.trening.data.prefs.ReminderKind
import dev.trening.data.prefs.ReminderPlan
import dev.trening.engine.model.DayType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowBroadcastPendingResult
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter.from
import java.time.Duration
import java.time.ZoneId
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class ReminderReceiverTest {
    private val app: TreningApp = ApplicationProvider.getApplicationContext()
    private val preferences = AppPreferences(InMemoryPreferencesStore())
    private val clock = FakeAppClock()
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))

    @Before
    fun setup() {
        app.overrideContainer(
            AppContainer(
                app,
                clock,
                preferencesFactory = { preferences },
                sessionManagerFactory = { error("Baza je zaključana") },
            ),
        )
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @After
    fun tearDown() {
        app.overrideContainer(null)
    }

    @Test
    fun `boot time timezone and update reschedule only future reminders without opening the database`() {
        val date = clock.today()
        val savedTime =
            date
                .atTime(18, 0)
                .atZone(clock.zone())
                .toInstant()
                .toEpochMilli()
        val entry = ReminderEntry(ReminderKind.CHECK_IN, savedTime)
        save(entry)

        for (action in listOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )) {
            if (action == Intent.ACTION_TIMEZONE_CHANGED) clock.zoneId = ZoneId.of("America/New_York")
            if (action != Intent.ACTION_TIMEZONE_CHANGED) app.getSystemService(AlarmManager::class.java).cancelAll()
            deliver(ReminderRescheduleReceiver(), Intent(action))

            val alarm = alarms.scheduledAlarms.single()
            assertEquals(AlarmManager.RTC_WAKEUP, alarm.getType())
            assertEquals(Duration.ofMinutes(10).toMillis(), alarm.windowLengthMs)
            assertEquals(
                date
                    .atTime(18, 0)
                    .atZone(clock.zone())
                    .toInstant()
                    .toEpochMilli(),
                alarm.triggerAtMs,
            )
            val operation = shadowOf(requireNotNull(alarm.operation))
            assertTrue(operation.isImmutable)
            assertEquals(ComponentName(app, ReminderReceiver::class.java), operation.savedIntent.component)
        }
    }

    @Test
    fun `refresh keeps a waiting alarm and disabling it cancels the schedule`() =
        runBlocking {
            val db = TreningDatabase.inMemoryBuilder(app).build()
            try {
                val fixture = DanasFixture(db)
                val date = DanasFixture.today
                val scheduledAt = date.atTime(18, 0).atZone(clock.zone()).toInstant()
                clock.instant = scheduledAt.minusSeconds(60)
                fixture.world()
                val coordinator = app.container.reminderCoordinator
                val session = SessionContainer(db)
                val originalPlan = coordinator.refresh(session)
                val pending = requireNotNull(alarms.scheduledAlarms.single().operation)

                clock.advance(Duration.ofMinutes(2))
                fixture.addDay(date.plusDays(2), DayType.UPPER)
                val refreshed = coordinator.refresh(session)
                assertEquals(2, refreshed.entries.size)
                assertEquals(originalPlan.entries.single(), refreshed.entries.first())
                assertEquals(
                    pending,
                    alarms.scheduledAlarms.single { it.triggerAtMs == scheduledAt.toEpochMilli() }.operation,
                )
                deliver(ReminderReceiver(), shadowOf(pending).savedIntent)
                assertEquals(1, notifications.allNotifications.size)

                coordinator.updateSettings(session) { it.copy(checkIn = it.checkIn.copy(enabled = false)) }
                assertTrue(alarms.scheduledAlarms.isEmpty())
                val disabledPlan = preferences.reminderPlan.first()
                assertTrue(disabledPlan.entries.isEmpty())
                assertTrue(notifications.allNotifications.isEmpty())
                deliver(ReminderReceiver(), shadowOf(pending).savedIntent)
                assertTrue(notifications.allNotifications.isEmpty())
            } finally {
                db.close()
            }
        }

    @Test
    fun `receiver posts generic private notices with an immutable action only open intent`() {
        val time = clock.now().toEpochMilli()
        val checkIn = ReminderEntry(ReminderKind.CHECK_IN, time)
        val morning = ReminderEntry(ReminderKind.MORNING_PAIN, time)
        save(checkIn, morning)
        sendFire(checkIn)
        sendFire(morning)
        assertEquals(2, notifications.allNotifications.size)

        assertEquals(
            setOf("Vreme je za check-in", "Vreme je za jutarnji unos"),
            notifications.allNotifications
                .map {
                    it.extras
                        .getCharSequence(
                            Notification.EXTRA_TEXT,
                        ).toString()
                }.toSet(),
        )
        for (notification in notifications.allNotifications) {
            assertEquals("reminders", notification.channelId)
            assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
            assertEquals(
                "Podsetnik",
                notification.publicVersion.extras
                    .getCharSequence(Notification.EXTRA_TITLE)
                    .toString(),
            )
            assertNull(notification.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT))
            val pending = shadowOf(notification.contentIntent)
            assertTrue(pending.isImmutable)
            assertEquals(ComponentName(app, MainActivity::class.java), pending.savedIntent.component)
            assertEquals(ACTION_OPEN_REMINDERS, pending.savedIntent.action)
            assertNull(pending.savedIntent.extras)
            assertNull(pending.savedIntent.data)
        }
    }

    @Test
    fun `without notification permission the due reminder is available in the app`() =
        runBlocking {
            shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
            val entry = ReminderEntry(ReminderKind.CHECK_IN, clock.now().toEpochMilli())
            save(entry)
            val coordinator = app.container.reminderCoordinator

            coordinator.fire(entry)

            assertTrue(notifications.allNotifications.isEmpty())
            assertEquals(setOf(ReminderKind.CHECK_IN), coordinator.dueInApp(ReminderPlan(entries = listOf(entry))))
        }

    @Test
    fun `manifest keeps both reminder receivers unexported`() {
        for (receiver in listOf(ReminderReceiver::class.java, ReminderRescheduleReceiver::class.java)) {
            assertFalse(app.packageManager.getReceiverInfo(ComponentName(app, receiver), 0).exported)
        }
    }

    private fun save(vararg entries: ReminderEntry) =
        runBlocking { preferences.setReminderPlan(ReminderPlan(entries = entries.toList(), zoneId = clock.zone().id)) }

    private fun sendFire(entry: ReminderEntry) =
        deliver(
            ReminderReceiver(),
            Intent(app, ReminderReceiver::class.java)
                .setAction(ACTION_FIRE_REMINDER)
                .putExtra(EXTRA_REMINDER_KIND, entry.kind.name)
                .putExtra(EXTRA_REMINDER_TIME, entry.atEpochMs),
        )

    private fun deliver(
        receiver: BroadcastReceiver,
        intent: Intent,
    ) {
        // Pripremi isto stanje koje Android postavlja pre poziva onReceive za alarme i sistemske događaje.
        val result =
            ReflectionHelpers.callStaticMethod<BroadcastReceiver.PendingResult>(
                ShadowBroadcastPendingResult::class.java,
                "create",
                from(Integer.TYPE, 0),
                from(String::class.java, null),
                from(Bundle::class.java, null),
                from(java.lang.Boolean.TYPE, false),
            )
        ReflectionHelpers.callInstanceMethod<Unit>(
            receiver,
            "setPendingResult",
            from(BroadcastReceiver.PendingResult::class.java, result),
        )
        receiver.onReceive(app, intent)
        assertTrue(shadowOf(receiver).wentAsync())
        shadowOf(result).future.get(5, TimeUnit.SECONDS)
    }
}
