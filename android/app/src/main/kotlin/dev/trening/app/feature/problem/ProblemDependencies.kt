package dev.trening.app.feature.problem

import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.domain.problem.AcknowledgeSafetyUseCase
import dev.trening.app.domain.problem.LoadProblemUseCase
import dev.trening.app.domain.problem.ReportProblemUseCase
import dev.trening.app.domain.problem.ResolveSafetyUseCase
import dev.trening.data.repo.ProblemReport
import dev.trening.data.repo.ProblemState
import dev.trening.data.repo.ReportOutcome

/** Šta ekran "Prijavi problem" traži od podataka; test ga zamenjuje lažnim. */
internal interface ProblemActions {
    suspend fun load(): ProblemState

    suspend fun report(
        report: ProblemReport,
        key: String,
    ): ReportOutcome

    suspend fun acknowledge(eventId: Long): Boolean

    suspend fun resolve(eventId: Long): Boolean
}

/**
 * Fabrika zavisnosti feature-a (D105) za `PrijaviProblem` (T079). Ruta je u `feature/lakat` (T016), a ekran i
 * logika su ovde, da T080 (`Lakat`) i T079 ne menjaju iste fajlove.
 */
class ProblemDependencies internal constructor(
    val app: AppContainer,
    val session: SessionContainer,
    private val actionsOverride: ProblemActions?,
) {
    constructor(app: AppContainer, session: SessionContainer) : this(app, session, null)

    internal val actions: ProblemActions by lazy {
        actionsOverride ?: run {
            val loadUseCase = LoadProblemUseCase(session, app.clock)
            val reportUseCase = ReportProblemUseCase(session, app.clock)
            val acknowledgeUseCase = AcknowledgeSafetyUseCase(session, app.clock)
            val resolveUseCase = ResolveSafetyUseCase(session, app.clock)
            object : ProblemActions {
                override suspend fun load() = loadUseCase()

                override suspend fun report(
                    report: ProblemReport,
                    key: String,
                ) = reportUseCase(report, key)

                override suspend fun acknowledge(eventId: Long) = acknowledgeUseCase(eventId)

                override suspend fun resolve(eventId: Long) = resolveUseCase(eventId)
            }
        }
    }
}
