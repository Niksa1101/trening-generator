package dev.trening.app.domain.plan

import dev.trening.app.di.SessionContainer
import dev.trening.app.time.AppClock
import dev.trening.app.timer.logic.TimerOwner
import dev.trening.app.timer.service.TimerController
import dev.trening.data.repo.CycleActionResult
import dev.trening.data.repo.CycleLifecycleRepository

// Komande nad ciklusom sa Plan ekrana (T067). Sat daje `AppClock`; transakcija, audit i idempotencija su u
// `CycleLifecycleRepository` (D192). `version` je `cycle.version` koji je ekran prikazao.

/** Prekid aktivnog ciklusa: jedna potvrda na ekranu, jedan prelaz `* → aborted` kroz `TransitionRunner`. */
class AbortCycleUseCase(
    private val repository: CycleLifecycleRepository,
    private val clock: AppClock,
    private val timerController: TimerController,
) {
    constructor(session: SessionContainer, clock: AppClock, timerController: TimerController) :
        this(session.cycleLifecycleRepository, clock, timerController)

    suspend operator fun invoke(
        cycleId: Long,
        version: Int,
    ): CycleActionResult {
        val result = repository.abort(cycleId, version, clock.now(), clock.today())
        if (result is CycleActionResult.Applied && result.closedPlanDayIds.isNotEmpty()) {
            timerController.endSessionIf { active ->
                active?.owner == TimerOwner.PLAN_DAY && active.dayId in result.closedPlanDayIds
            }
        }
        return result
    }
}

/** Odbacivanje okvirnog ciklusa (i svih okvirnih posle njega) kroz novu potvrđenu reviziju makrociklusa. */
class DiscardProvisionalCycleUseCase(
    private val repository: CycleLifecycleRepository,
    private val clock: AppClock,
) {
    constructor(session: SessionContainer, clock: AppClock) : this(session.cycleLifecycleRepository, clock)

    suspend operator fun invoke(
        cycleId: Long,
        version: Int,
    ): CycleActionResult = repository.discardProvisional(cycleId, version, clock.now(), clock.today())
}
