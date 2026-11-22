package dev.trening.app.feature.plan

import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.domain.plan.AbortCycleUseCase
import dev.trening.app.domain.plan.DiscardProvisionalCycleUseCase
import dev.trening.data.repo.CycleActionResult
import dev.trening.data.repo.StoredTimeline
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/** Šta vremenska linija Plana traži od podataka; test ga zamenjuje lažnim. */
internal interface PlanTimelineData {
    fun observe(): Flow<StoredTimeline?>

    fun today(): LocalDate

    suspend fun abort(
        cycleId: Long,
        version: Int,
    ): CycleActionResult

    suspend fun discard(
        cycleId: Long,
        version: Int,
    ): CycleActionResult
}

class PlanDependencies(
    private val app: AppContainer,
    private val session: SessionContainer,
) {
    val repository by lazy { session.planRepository }

    internal val timeline: PlanTimelineData by lazy {
        val timelineRepository = session.macrocycleTimelineRepository
        val abort = AbortCycleUseCase(session, app.clock, app.timerController)
        val discard = DiscardProvisionalCycleUseCase(session, app.clock)
        object : PlanTimelineData {
            override fun observe() = timelineRepository.observe()

            override fun today() = app.clock.today()

            override suspend fun abort(
                cycleId: Long,
                version: Int,
            ) = abort(cycleId, version)

            override suspend fun discard(
                cycleId: Long,
                version: Int,
            ) = discard(cycleId, version)
        }
    }
}
