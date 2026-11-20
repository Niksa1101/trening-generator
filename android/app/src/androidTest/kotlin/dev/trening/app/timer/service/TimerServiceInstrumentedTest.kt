package dev.trening.app.timer.service

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.trening.app.MainActivity
import dev.trening.app.TreningApp
import dev.trening.app.di.AppContainer
import dev.trening.app.timer.logic.CueTone
import dev.trening.app.timer.logic.RestTimerState
import dev.trening.app.timer.logic.TimerClock
import dev.trening.app.timer.logic.clockState
import dev.trening.app.timer.logic.countdownEndElapsed
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class TimerServiceInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val app = context.applicationContext as TreningApp

    private val notifications get() = requireNotNull(context.getSystemService(NotificationManager::class.java))
    private val power get() = requireNotNull(context.getSystemService(PowerManager::class.java))

    @Test
    fun zakljucanEkranOdbrojavaIJednomObradjujeZavrsetak() {
        val ends = AtomicInteger()
        val container =
            AppContainer(
                context,
                timerSound = TimerSound { if (it == CueTone.END) ends.incrementAndGet() },
            )
        val controller = container.timerController
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        wakeScreen()
        app.overrideContainer(container)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                runBlocking {
                    controller.startSession()
                    controller.start(
                        RestTimerState(
                            id = "instrumented-rest",
                            dayId = 1,
                            title = "Bol u laktu 8/10",
                            clock = TimerClock.countdown(controller.now(), 7_000),
                        ),
                    )
                }
                val eventId = requireNotNull(controller.alarmEventId)
                val ongoing =
                    waitFor("FGS notifikacija odbrojava") {
                        notification("timer_ongoing")?.takeIf {
                            it.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)
                        }
                    }
                assertGeneric(ongoing)
                val before = remaining(controller)

                shell("input keyevent KEYCODE_SLEEP")
                waitFor("ekran je ugašen") { Unit.takeUnless { power.isInteractive } }
                waitFor("tajmer odbrojava sa ugašenim ekranom") {
                    Unit.takeIf { remaining(controller) in 1 until before }
                }

                val alert = waitFor("obaveštenje o kraju pauze") { notification("timer_alert") }
                assertGeneric(alert)
                assertFalse(power.isInteractive)
                assertEquals(0L, remaining(controller))
                assertEquals(1, ends.get())

                repeat(2) {
                    val duplicate =
                        Intent(context, TimerService::class.java)
                            .setAction(TimerService.ACTION_FIRE)
                            .putExtra(TimerService.EXTRA_EVENT_ID, eventId)
                    context.startService(duplicate)
                }
                val extend = ongoing.actions.single { it.title.toString() == "+15 s" }
                extend.actionIntent.send()
                waitFor("akcija produžava završenu pauzu") { Unit.takeIf { remaining(controller) > 0L } }
                assertEquals(1, ends.get())
            }
        } finally {
            stopTimer(controller)
            notifications.cancelAll()
            app.overrideContainer(null)
            wakeScreen()
        }
    }

    @Test
    fun spojeniManifestTraziDozvoleIZadrzavaServisInternim() {
        val manager = context.packageManager
        val packageInfo =
            manager
                .getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
                )
        val permissions = packageInfo.requestedPermissions.orEmpty().toSet()
        val required =
            setOf(
                Manifest.permission.FOREGROUND_SERVICE,
                Manifest.permission.FOREGROUND_SERVICE_SPECIAL_USE,
                Manifest.permission.POST_NOTIFICATIONS,
                Manifest.permission.WAKE_LOCK,
                Manifest.permission.USE_EXACT_ALARM,
            )
        assertTrue("Nedostaju: ${required - permissions}", required.all(permissions::contains))
        assertFalse(Manifest.permission.SCHEDULE_EXACT_ALARM in permissions)
        assertFalse(Manifest.permission.INTERNET in permissions)

        val service = manager.getServiceInfo(ComponentName(context, TimerService::class.java), 0)
        assertFalse(service.exported)
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE, service.foregroundServiceType)
        val receiver = manager.getReceiverInfo(ComponentName(context, TimerAlarmReceiver::class.java), 0)
        assertFalse(receiver.exported)
    }

    /** Pokreće se u dve ADB sesije, sa gašenjem procesa nakon poruke `timerDeathReady`. */
    @Test
    fun oporavljaOdbrojavanjeUNovomProcesu() {
        val phase = InstrumentationRegistry.getArguments().getString("timerDeathPhase")
        assumeTrue("Ova provera traži ADB između dve faze", phase == "arm" || phase == "verify")
        val controller = app.container.timerController
        try {
            wakeScreen()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                runBlocking { controller.startSession() }
                if (phase == "arm") {
                    val clock = TimerClock.countdown(controller.now(), 120_000)
                    val id = "death:${Process.myPid()}:${countdownEndElapsed(clock)}"
                    runBlocking { controller.start(RestTimerState(id, 1, "Pauza", clock)) }
                    scenario.moveToState(Lifecycle.State.CREATED)
                    instrumentation.sendStatus(0, Bundle().apply { putInt("timerDeathReady", Process.myPid()) })
                    SystemClock.sleep(90_000)
                    throw AssertionError("Proces nije ugašen između faza")
                }

                val restored = runBlocking { withTimeout(10_000) { controller.state.filterNotNull().first() } }
                val (prefix, originalPid, end) = restored.id.split(":")
                assertEquals("death", prefix)
                assertNotEquals(originalPid.toInt(), Process.myPid())
                assertEquals(end.toLong(), countdownEndElapsed(restored.clock))
                assertTrue(remaining(controller) in 1..120_000L)
            }
        } finally {
            stopTimer(controller)
        }
    }

    private fun stopTimer(controller: TimerController) {
        runBlocking { controller.endSession() }
        instrumentation.waitForIdleSync()
        context.stopService(Intent(context, TimerService::class.java))
    }

    private fun remaining(controller: TimerController): Long =
        requireNotNull(clockState(requireNotNull(controller.state.value).clock, controller.now().elapsedMs).remainingMs)

    private fun notification(channel: String): Notification? =
        notifications.activeNotifications.firstOrNull { it.notification.channelId == channel }?.notification

    private fun assertGeneric(notification: Notification) {
        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
        val publicExtras = notification.publicVersion?.extras
        val publicTitle = publicExtras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        assertEquals("Trening u toku", publicTitle)
        for (key in listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT)) {
            val content = notification.extras.getCharSequence(key).toString()
            assertFalse(content.contains("Bol u laktu"))
        }
    }

    private fun wakeScreen() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        waitFor("ekran je uključen") { Unit.takeIf { power.isInteractive } }
    }

    private fun shell(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use {
            it.readBytes()
        }
    }

    private fun <T : Any> waitFor(
        expected: String,
        result: () -> T?,
    ): T {
        val deadline = SystemClock.elapsedRealtime() + 12_000
        do {
            result()?.let { return it }
            SystemClock.sleep(50)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError(expected)
    }
}
