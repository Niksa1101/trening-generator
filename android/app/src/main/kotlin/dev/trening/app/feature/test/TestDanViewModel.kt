package dev.trening.app.feature.test

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trening.app.feature.trening.TreningTimers
import dev.trening.app.timer.logic.TimerOwner
import dev.trening.data.repo.LockInitialTestsResult
import dev.trening.data.repo.isRetest
import dev.trening.engine.model.TestCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

internal sealed interface TestDanContent {
    data object Loading : TestDanContent

    data object NoBattery : TestDanContent

    data object Problem : TestDanContent

    data object Failed : TestDanContent

    data class Ready(
        val model: TestDayModel,
        val blockedTests: Set<TestCode> = emptySet(),
    ) : TestDanContent
}

/** Kratka poruka iznad liste; stanje se uvek osvezi iz baze. */
internal enum class TestDanMessage { LOCKED, INVALID, FAILED, BEEP_FAILED, MASS_INVALID, LOCK_FAILED }

/**
 * Stanje ekrana TestDan je baza (T063): posle svake komande se dan ponovo cita, pa isto stanje vraca i novi proces.
 * Komande idu jedna po jedna. Rezultat beep testa se upisuje cim tajmer javi poslednji zavrseni nivo (F2.3).
 */
internal class TestDanViewModel(
    private val date: LocalDate,
    private val repository: TestDayRepository,
    private val timers: TreningTimers,
    private val review: Boolean = false,
) : ViewModel() {
    private val mutableContent = MutableStateFlow<TestDanContent>(TestDanContent.Loading)
    val content: StateFlow<TestDanContent> = mutableContent.asStateFlow()

    private val mutableMessage = MutableStateFlow<TestDanMessage?>(null)
    val message: StateFlow<TestDanMessage?> = mutableMessage.asStateFlow()

    private val mutableLocking = MutableStateFlow(false)
    val locking: StateFlow<Boolean> = mutableLocking.asStateFlow()

    private val mutablePlanReady = MutableStateFlow(false)
    val planReady: StateFlow<Boolean> = mutablePlanReady.asStateFlow()

    private val mutex = Mutex()

    init {
        viewModelScope.launch {
            repository.safetyChanges
                .combine(repository.readinessChanges(date)) { _, _ -> Unit }
                .collect { mutex.withLock { reload() } }
        }
    }

    fun refresh() {
        viewModelScope.launch { mutex.withLock { reload() } }
    }

    fun dismissMessage() {
        mutableMessage.value = null
    }

    fun saveResult(
        card: TestCard,
        entry: ResultEntry,
    ) = command {
        if (card.code !in repository.blockedTests()) outcome(repository.save(date, card, entry))
    }

    /** Tajmer je javio poslednji zavrseni nivo: upis je automatski, ispravka ide kroz [saveResult]. */
    fun onBeepResult(
        code: TestCode,
        completedLevel: Int,
    ) = command {
        if (code !in repository.blockedTests()) outcome(repository.recordBeep(date, code, completedLevel))
    }

    fun saveBodyMass(grams: Int) =
        command {
            if (!repository.saveBodyMass(date, grams)) mutableMessage.value = TestDanMessage.MASS_INVALID
        }

    fun lockResults(deferRemaining: Boolean = false) {
        val model = (content.value as? TestDanContent.Ready)?.model ?: return
        if (!model.canLockResults ||
            (model.missingTests.isNotEmpty() && !deferRemaining) ||
            !mutableLocking.compareAndSet(false, true)
        ) {
            return
        }
        viewModelScope.launch {
            try {
                mutex.withLock {
                    val active = timers.timer.value
                    if (active?.owner == TimerOwner.TEST_BATTERY && active.dayId == model.batteryId) {
                        return@withLock
                    }
                    val locked =
                        if (model.kind.isRetest) {
                            repository.lockRetestResults(model, deferRemaining)
                        } else {
                            repository.lockInitialResults(model) is LockInitialTestsResult.Locked
                        }
                    mutableMessage.value = TestDanMessage.LOCK_FAILED.takeUnless { locked }
                    reload()
                    mutablePlanReady.value = locked
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: RuntimeException) {
                mutableMessage.value = TestDanMessage.LOCK_FAILED
            } finally {
                mutableLocking.value = false
            }
        }
    }

    fun startBeep(card: TestCard) =
        command {
            val current = loadContent() as? TestDanContent.Ready ?: return@command
            val model = current.model
            val test = model.cards.firstOrNull { it.code == card.code } ?: return@command
            if (model.locked || model.entriesClosed || !test.isBeep ||
                test.state in setOf(TestCardState.DONE, TestCardState.REUSED) ||
                test.code in current.blockedTests
            ) {
                return@command
            }
            if (!timers.startBeepTest(test.code, model.batteryId, TimerOwner.TEST_BATTERY, test.title)) {
                mutableMessage.value = TestDanMessage.BEEP_FAILED
            }
        }

    private fun outcome(result: SaveOutcome) {
        mutableMessage.value =
            when (result) {
                SaveOutcome.SAVED -> null
                SaveOutcome.LOCKED -> TestDanMessage.LOCKED
                SaveOutcome.INVALID -> TestDanMessage.INVALID
                SaveOutcome.NO_BATTERY -> TestDanMessage.FAILED
            }
    }

    private fun command(block: suspend () -> Unit) {
        viewModelScope.launch {
            mutex.withLock {
                try {
                    block()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: SQLiteException) {
                    mutableMessage.value = TestDanMessage.FAILED
                }
                reload()
            }
        }
    }

    private suspend fun reload() {
        mutableContent.value = loadContent()
    }

    private suspend fun loadContent(): TestDanContent =
        try {
            val load = repository.load(date, review)
            val blocked = repository.blockedTests()
            timers.stopBlockedTest(blocked)
            when (load) {
                TestDayLoad.NoBattery -> TestDanContent.NoBattery
                TestDayLoad.Problem -> TestDanContent.Problem
                is TestDayLoad.Ready -> TestDanContent.Ready(load.model, blocked)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: SQLiteException) {
            TestDanContent.Failed
        } catch (failure: IllegalStateException) {
            TestDanContent.Failed
        }
}
