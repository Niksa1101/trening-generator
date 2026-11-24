package dev.trening.app.domain.problem

import dev.trening.app.di.SessionContainer
import dev.trening.app.time.AppClock
import dev.trening.data.repo.ProblemReport
import dev.trening.data.repo.ProblemState
import dev.trening.data.repo.ReportOutcome
import dev.trening.data.repo.ReportProblemRepository

// `ReportProblemUseCase` (TECH 3.4, 5.4; T079): lokalni bezbednosni stop odmah, pa preračun budućih dana. Sve je
// lokalno (F22.1) i idempotentno po ključu komande (D102); datum i vreme dolaze iz `AppClock`.

/** Stanje ekrana; usput dovršava preračun budućih dana koji je prekinuo ubijen proces (AT23). */
class LoadProblemUseCase(
    private val repository: ReportProblemRepository,
    private val clock: AppClock,
) {
    constructor(session: SessionContainer, clock: AppClock) : this(session.reportProblemRepository, clock)

    suspend operator fun invoke(): ProblemState {
        repository.replanPending(clock.now(), clock.today())
        return repository.state(clock.today())
    }
}

class ReportProblemUseCase(
    private val repository: ReportProblemRepository,
    private val clock: AppClock,
) {
    constructor(session: SessionContainer, clock: AppClock) : this(session.reportProblemRepository, clock)

    suspend operator fun invoke(
        report: ProblemReport,
        key: String,
    ): ReportOutcome = repository.report(report, key, clock.now(), clock.today())
}

/** "Razumem" uz uputstvo (`acknowledged_at`); stop ostaje. */
class AcknowledgeSafetyUseCase(
    private val repository: ReportProblemRepository,
    private val clock: AppClock,
) {
    constructor(session: SessionContainer, clock: AppClock) : this(session.reportProblemRepository, clock)

    suspend operator fun invoke(eventId: Long): Boolean = repository.acknowledge(eventId, clock.now())
}

/** "Simptomi su prošli", najranije narednog dana (nema override-a istog dana, AT11). */
class ResolveSafetyUseCase(
    private val repository: ReportProblemRepository,
    private val clock: AppClock,
) {
    constructor(session: SessionContainer, clock: AppClock) : this(session.reportProblemRepository, clock)

    suspend operator fun invoke(eventId: Long): Boolean = repository.resolve(eventId, clock.now(), clock.today())
}
