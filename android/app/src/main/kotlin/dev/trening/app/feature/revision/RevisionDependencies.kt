package dev.trening.app.feature.revision

import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.domain.revision.ConfirmRevisionUseCase
import dev.trening.app.domain.revision.RejectRevisionUseCase
import dev.trening.app.domain.revision.RevisionPreviewUseCase
import dev.trening.data.revision.RevisionDecision
import dev.trening.data.revision.RevisionPreview

/** Šta list "Potvrdi promenu" traži od podataka; test ga zamenjuje lažnim. */
internal interface RevisionActions {
    suspend fun preview(planVersionId: Long): RevisionPreview?

    suspend fun confirm(
        planVersionId: Long,
        version: Int,
    ): RevisionDecision

    suspend fun reject(
        planVersionId: Long,
        version: Int,
    ): RevisionDecision
}

/**
 * Fabrika zavisnosti za list "Potvrdi promenu" (T059). List nije samostalan ekran: ugrađuju ga ekrani koji prikazuju
 * otvoren predlog (Danas T060, Lakat T080, Podešavanja T081...) preko [RevisionSheetHost].
 */
class RevisionDependencies(
    val app: AppContainer,
    val session: SessionContainer,
) {
    internal val actions: RevisionActions by lazy {
        val preview = RevisionPreviewUseCase(session, app.clock)
        val confirm = ConfirmRevisionUseCase(session, app.clock)
        val reject = RejectRevisionUseCase(session, app.clock)
        object : RevisionActions {
            override suspend fun preview(planVersionId: Long) = preview(planVersionId)

            override suspend fun confirm(
                planVersionId: Long,
                version: Int,
            ) = confirm(planVersionId, version)

            override suspend fun reject(
                planVersionId: Long,
                version: Int,
            ) = reject(planVersionId, version)
        }
    }
}
