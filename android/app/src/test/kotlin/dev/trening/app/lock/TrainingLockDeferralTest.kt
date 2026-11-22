package dev.trening.app.lock

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.trening.app.timer.logic.Moment
import dev.trening.app.timer.logic.RestTimerState
import dev.trening.app.timer.logic.TimerClock
import dev.trening.app.timer.service.TimerController
import dev.trening.data.prefs.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Odlaganje auto-locka dok radi tajmer servis treninga (TECH 6.2, T062), sa pravim `TimerController`-om i
 * lazim satom: nema zakljucavanja dok sesija traje, najvise 3 h, a posle kraja sesije zakljucavanje je normalno.
 */
@RunWith(RobolectricTestRunner::class)
class TrainingLockDeferralTest {
    @get:Rule
    val directory = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var fixture: LockFixture
    private lateinit var controller: TimerController
    private var now = Moment(500_000, 1_700_000_500_000)

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = PreferenceDataStoreFactory.create(scope = scope) { File(directory.root, "t.preferences_pb") }
        controller = TimerController(AppPreferences(store), { now }, {})
        fixture = LockFixture(scope, stored = false)
        fixture.unlockFresh()
        TrainingLockDeferral.install(fixture.manager, controller.sessionRunning, scope)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private val manager get() = fixture.manager

    private fun startTraining() =
        runBlocking {
            controller.startSession()
            controller.start(RestTimerState("rest-1", 1, "Pauza", TimerClock.countdown(now, 90_000)))
        }

    private fun isUnlocked() = manager.state.value is LockState.Unlocked

    @Test
    fun `dok tajmer servis radi nema zakljucavanja posle isteka opcije`() {
        startTraining()
        manager.onProcessStopped()
        fixture.elapsed.advanceMinutes(30)
        manager.onProcessStarted()
        assertTrue(isUnlocked())
    }

    @Test
    fun `odlaganje traje najvise tri sata`() {
        startTraining()
        manager.onProcessStopped()
        fixture.elapsed.advanceMinutes(180)
        manager.onProcessStarted()
        assertTrue("tri sata tacno jos nije prekoracenje", isUnlocked())

        manager.onProcessStopped()
        fixture.elapsed.advanceMinutes(181)
        manager.onProcessStarted()
        assertTrue(manager.state.value is LockState.Locked)
    }

    @Test
    fun `kraj sesije u pozadini zakljucava odmah, a posle toga je zakljucavanje normalno`() {
        startTraining()
        manager.onProcessStopped()
        fixture.elapsed.advanceMinutes(10)
        assertTrue(isUnlocked())

        runBlocking { controller.endSession() }
        assertTrue(manager.state.value is LockState.Locked)
    }

    @Test
    fun `kraj sesije dok je app u prvom planu ne zakljucava, ali sledece odsustvo vazi normalno`() {
        startTraining()
        runBlocking { controller.endSession() }
        assertTrue(isUnlocked())

        manager.onProcessStopped()
        fixture.elapsed.advanceMinutes(4)
        manager.onProcessStarted()
        assertTrue("manje od opcije od 5 min", isUnlocked())

        manager.onProcessStopped()
        fixture.elapsed.advanceMinutes(6)
        manager.onProcessStarted()
        assertTrue(manager.state.value is LockState.Locked)
    }
}
