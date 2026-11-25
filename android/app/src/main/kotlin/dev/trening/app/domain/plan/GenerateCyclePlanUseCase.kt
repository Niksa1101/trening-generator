package dev.trening.app.domain.plan

import dev.trening.app.di.SessionContainer
import dev.trening.app.time.AppClock
import dev.trening.data.repo.BaselinePreparation
import dev.trening.data.repo.BaselineResult
import dev.trening.data.repo.CyclePlanRepository
import dev.trening.data.repo.prepareBaseline
import dev.trening.engine.model.ReasonCode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Baseline plan ciklusa iz zaključane test baterije (T078, PRD F3, F21.2; TECH 5.1). Čitanje i upis su u
// `CyclePlanRepository`, engine računa van glavne niti (`Dispatchers.Default`). Prikaz nikad ne regeneriše plan:
// ovo je jedino mesto koje pravi baseline, kasnije promene su revizije (T059). Zaključavanje baterije i prelaz
// `testing → training` su T082, koji poziva ovaj use case.

/**
 * Generiše i upisuje baseline ciklusa [cycleId]. Ponovljen poziv sa istim ulazom ne upisuje ništa i vraća isti
 * `plan_version`; ciklus koji već ima drugačiji baseline daje [BaselineResult.Exists].
 */
class GenerateCyclePlanUseCase(
    private val repository: CyclePlanRepository,
    private val clock: AppClock,
    private val compute: CoroutineDispatcher = Dispatchers.Default,
) {
    constructor(session: SessionContainer, clock: AppClock) : this(session.cyclePlanRepository, clock)

    /** Bez zaključane baterije nema baseline-a. T082 može da je zaključa u spoljnoj transakciji. */
    suspend operator fun invoke(cycleId: Long): BaselineResult {
        val source =
            repository.load(cycleId, clock.zone(), clock.today())
                ?: return BaselineResult.NotReady(ReasonCode.GUARD_BATTERY_MISSING)
        if (!source.batteryLocked) return BaselineResult.NotReady(ReasonCode.GUARD_BASELINE_MISSING)
        val prepared = withContext(compute) { prepareBaseline(source) }
        return when (prepared) {
            is BaselinePreparation.MissingTests ->
                BaselineResult.NotReady(ReasonCode.GUARD_BASELINE_MISSING, prepared.codes)
            is BaselinePreparation.Ready -> repository.write(prepared.draft, clock.now(), clock.today())
        }
    }
}
