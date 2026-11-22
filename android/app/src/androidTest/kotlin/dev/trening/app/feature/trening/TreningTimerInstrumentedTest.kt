package dev.trening.app.feature.trening

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import dev.trening.app.TreningApp
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.timer.logic.CueTone
import dev.trening.app.timer.logic.RestTimerState
import dev.trening.app.timer.logic.clockState
import dev.trening.app.timer.service.TimerController
import dev.trening.app.timer.service.TimerService
import dev.trening.app.timer.service.TimerSound
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.entity.PlanBlockEntity
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.PlanVersionEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.entity.RuleConfigEntity
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.Goal
import dev.trening.engine.model.PlanVersionKind
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger

/**
 * T062 na emulatoru: cekiranje serije na pravom ekranu Trening pokrece pauzu iz plana, a notifikacija servisa
 * odbrojava i signalizira kraj sa ugasenim ekranom.
 */
class TreningTimerInstrumentedTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val app = context.applicationContext as TreningApp
    private val notifications get() = requireNotNull(context.getSystemService(NotificationManager::class.java))
    private val power get() = requireNotNull(context.getSystemService(PowerManager::class.java))
    private val date = LocalDate.of(2026, 11, 16)
    private lateinit var database: TreningDatabase
    private lateinit var controller: TimerController
    private val ends = AtomicInteger()

    @Before
    fun setUp() {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        database = TreningDatabase.inMemoryBuilder(context).build()
        runBlocking { seed(database) }
        val container = AppContainer(context, timerSound = TimerSound { if (it == CueTone.END) ends.incrementAndGet() })
        controller = container.timerController
        app.overrideContainer(container)
        wakeScreen()
        val dependencies = TreningDependencies(container, SessionContainer(database))
        compose.setContent {
            TgTheme { TreningScreen(route = Trening(date), dependencies = dependencies, title = "Trening") }
        }
    }

    @After
    fun tearDown() {
        runBlocking { controller.endSession() }
        instrumentation.waitForIdleSync()
        context.stopService(Intent(context, TimerService::class.java))
        notifications.cancelAll()
        compose.activityRule.scenario.close()
        database.close()
        app.overrideContainer(null)
        wakeScreen()
    }

    @Test
    fun cekiranjeSerijePokrecePauzuCijaNotifikacijaOdbrojavaSaUgasenimEkranom() {
        val tag = treningSquareTag(0, 0, 0)
        waitFor(
            "ekran Trening",
        ) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().takeIf { it.isNotEmpty() } }
        assertTrue(controller.state.value == null)

        compose.onNodeWithTag(tag).performScrollTo().performClick()

        val timer = waitFor("pauza iz plana") { controller.state.value as? RestTimerState }
        assertTrue("pauza iz plana traje 6 s", remaining() in 5_000L..6_000L)
        assertTrue(controller.sessionRunning.value)
        val ongoing =
            waitFor("FGS notifikacija odbrojava") {
                notification("timer_ongoing")?.takeIf { it.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) }
            }
        assertEquals(Notification.VISIBILITY_PRIVATE, ongoing.visibility)
        // Notifikacija ne nosi naziv bloka ni vezbe (D168).
        assertFalse(
            ongoing.extras
                .getCharSequence(Notification.EXTRA_TITLE)
                .toString()
                .contains(timer.title),
        )
        val before = remaining()

        shell("input keyevent KEYCODE_SLEEP")
        waitFor("ekran je ugasen") { Unit.takeUnless { power.isInteractive } }
        waitFor("pauza odbrojava sa ugasenim ekranom") { Unit.takeIf { remaining() in 0 until before } }
        waitFor("obavestenje o kraju pauze") { notification("timer_alert") }
        assertEquals(0L, remaining())
        assertEquals(1, ends.get())
        assertFalse(power.isInteractive)
    }

    private fun remaining(): Long =
        requireNotNull(clockState(requireNotNull(controller.state.value).clock, controller.now().elapsedMs).remainingMs)

    private fun notification(channel: String): Notification? =
        notifications.activeNotifications.firstOrNull { it.notification.channelId == channel }?.notification

    private fun wakeScreen() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        waitFor("ekran je ukljucen") { Unit.takeIf { power.isInteractive } }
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
        val deadline = SystemClock.elapsedRealtime() + 15_000
        do {
            result()?.let { return it }
            SystemClock.sleep(50)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError(expected)
    }

    /** Najmanji plan koji ekran Trening trazi: jedan dan, jedan blok (zgib 3 x 5) sa pauzom od 6 s. */
    private suspend fun seed(database: TreningDatabase) {
        val now = Instant.parse("2026-11-16T07:00:00Z")
        val rule = database.profileDao().insertRuleConfig(RuleConfigEntity(configHash = "instr", createdAt = now))
        val macro =
            database.macrocycleDao().insertMacrocycle(
                MacrocycleEntity(
                    horizonWeeks = 12,
                    startDate = date,
                    targetEndDate = date.plusWeeks(12),
                    createdAt = now,
                ),
            )
        val revision =
            database.macrocycleDao().insertMacrocycleRevision(
                MacrocycleRevisionEntity(
                    macrocycleId = macro,
                    revisionNo = 1,
                    reasonCode = ReasonCode.INITIAL_PLAN,
                    source = ChangeSource.ENGINE,
                    priorityMaxPct = 100,
                    priorityIzdrzljivostPct = 0,
                    priorityIzgledPct = 0,
                    horizonWeeks = 12,
                    plannedEndDate = date.plusWeeks(12),
                    plannedCyclesJson = "[]",
                    explanation = "Instrumented",
                    engineVersion = "instr",
                    ruleConfigId = rule,
                    inputsJson = "{}",
                    inputsHash = "a".repeat(64),
                    basedOnVersion = 1,
                    proposedAt = now,
                ),
            )
        val cycle =
            database.cycleDao().insertCycle(
                CycleEntity(
                    macrocycleId = macro,
                    macrocycleRevisionId = revision,
                    sequenceNo = 1,
                    goal = Goal.MAX,
                    templateId = TemplateId.ZIMSKI,
                    templateVersion = "instr_v1",
                    status = CycleStatus.TRAINING,
                    activeMarker = 1,
                    developmentWeeks = 7,
                    plannedStartDate = date,
                    plannedEndDate = date.plusDays(6),
                    startDate = date,
                    createdAt = now,
                ),
            )
        val plan = database.planDao()
        val version =
            plan.insertPlanVersion(
                PlanVersionEntity(
                    cycleId = cycle,
                    revisionNo = 1,
                    kind = PlanVersionKind.BASELINE,
                    effectiveFrom = date,
                    reasonCode = ReasonCode.INITIAL_PLAN,
                    source = ChangeSource.ENGINE,
                    engineVersion = "instr",
                    templateVersion = "instr_v1",
                    ruleConfigId = rule,
                    inputsJson = "{}",
                    inputsHash = "a".repeat(64),
                    outputHash = "b".repeat(64),
                    basedOnVersion = 1,
                    proposedAt = now,
                ),
            )
        val week =
            plan.insertPlanWeek(
                PlanWeekEntity(
                    planVersionId = version,
                    cycleId = cycle,
                    weekIndex = 1,
                    weekKind = WeekKind.TRENING,
                    startDate = date,
                    endDate = date.plusDays(6),
                ),
            )
        val day =
            plan.insertPlanDay(
                PlanDayEntity(
                    cycleId = cycle,
                    planVersionId = version,
                    planWeekId = week,
                    date = date,
                    weekIndex = 1,
                    dayType = DayType.UPPER,
                    dayRole = TrainingDayRole.PERFORMANCE,
                    title = "Gornji deo tela",
                ),
            )
        val block =
            plan.insertPlanBlock(
                PlanBlockEntity(
                    planDayId = day,
                    position = 0,
                    kind = BlockKind.RAVNE,
                    sets = 3,
                    restKind = RestKind.FIKSNA,
                    restSec = 6,
                    metaJson = "{}",
                ),
            )
        plan.insertPlanItem(PlanItemEntity(planBlockId = block, position = 0, exerciseCode = "zgib", reps = 5))
        plan.activateDaysOfVersion(version)
        plan.confirmPlanVersion(version, 1, now, ChangeSource.ENGINE)
    }
}
