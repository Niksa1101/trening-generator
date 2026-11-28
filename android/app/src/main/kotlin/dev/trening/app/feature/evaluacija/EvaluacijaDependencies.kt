package dev.trening.app.feature.evaluacija

import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.domain.plan.GenerateCyclePlanUseCase
import dev.trening.data.repo.CycleEvaluation
import dev.trening.engine.model.Goal

/**
 * Sat, čitanje sačuvane evaluacije i potvrda prelaza dok je sesija otključana.
 */
class EvaluacijaDependencies(
    val app: AppContainer,
    val session: SessionContainer,
) {
    private val reader by lazy { session.cycleEvaluationReader }
    private val continuation by lazy { session.cycleContinuationRepository }
    private val generate by lazy { GenerateCyclePlanUseCase(session, app.clock) }

    internal suspend fun read(cycleId: Long): CycleEvaluation? = reader.read(cycleId, app.clock.today())

    internal suspend fun continueAfterRetest(
        evaluation: CycleEvaluation,
        goal: Goal?,
    ): Boolean = continuation.continueAfterRetest(evaluation, goal, app.clock.now(), app.clock.today()) { generate(it) }

    internal suspend fun complete(evaluation: CycleEvaluation): Boolean =
        continuation.completeMacrocycle(
            evaluation.macrocycle.id,
            evaluation.macrocycle.version,
            app.clock.now(),
            app.clock.today(),
        )
}
