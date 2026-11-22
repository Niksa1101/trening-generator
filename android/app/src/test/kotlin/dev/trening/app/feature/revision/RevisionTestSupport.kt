package dev.trening.app.feature.revision

import dev.trening.data.revision.DayDiff
import dev.trening.data.revision.FamilyDiff
import dev.trening.data.revision.RevisionDecision
import dev.trening.data.revision.RevisionDiff
import dev.trening.data.revision.RevisionPreview
import dev.trening.data.revision.RevisionPreviewState
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.ReasonCode
import java.time.LocalDate

internal object RevisionTestSupport {
    val diff =
        RevisionDiff(
            from = "2026-12-02",
            daysChanged = 6,
            daysAdded = 0,
            daysRemoved = 1,
            setsBefore = 214,
            setsAfter = 190,
            families =
                listOf(
                    FamilyDiff(ExerciseFamily.ZGIB, 36, 30),
                    FamilyDiff(ExerciseFamily.SKLEK, 40, 34),
                ),
            days =
                listOf(
                    DayDiff("2026-12-02", "Teški dan", "Teški dan", 24, 20),
                    DayDiff("2026-12-03", "Superset", "Superset", 20, 16),
                    DayDiff("2026-12-04", "Noge + HIIT", "Noge + HIIT", 18, 15),
                    DayDiff("2026-12-05", "EMOM", "EMOM", 30, 24),
                    DayDiff("2026-12-07", "Silazne piramide", "Silazne piramide", 22, 18),
                    DayDiff("2026-12-09", "Dan za uklanjanje", null, 12, 0),
                ),
            endBefore = "2027-01-24",
            endAfter = "2027-01-31",
            reasonArgs = mapOf("sets" to "2"),
        )

    fun preview(
        state: RevisionPreviewState = RevisionPreviewState.OPEN,
        id: Long = 7,
        version: Int = 1,
        diff: RevisionDiff? = this.diff,
    ) = RevisionPreview(
        planVersionId = id,
        version = version,
        state = state,
        reason = ReasonCode.PLANNED_DELOAD,
        source = ChangeSource.ENGINE,
        explanation = "Sledeća nedelja je rasterećenje.",
        effectiveFrom = LocalDate.parse("2026-12-02"),
        diff = diff,
    )
}

/** Lažni podaci: pamti pozive; [confirmResult] i [previews] se menjaju po potrebi. */
internal class FakeRevisionActions(
    var previews: MutableMap<Long, RevisionPreview?> = mutableMapOf(7L to RevisionTestSupport.preview()),
    var confirmResult: suspend () -> RevisionDecision = {
        RevisionDecision.Applied(7, dev.trening.engine.model.DecisionStatus.CONFIRMED)
    },
    var rejectResult: suspend () -> RevisionDecision = {
        RevisionDecision.Applied(7, dev.trening.engine.model.DecisionStatus.REJECTED)
    },
) : RevisionActions {
    val confirms = mutableListOf<Pair<Long, Int>>()
    val rejects = mutableListOf<Pair<Long, Int>>()
    var previewCalls = 0

    override suspend fun preview(planVersionId: Long): RevisionPreview? {
        previewCalls++
        return previews[planVersionId]
    }

    override suspend fun confirm(
        planVersionId: Long,
        version: Int,
    ): RevisionDecision {
        confirms += planVersionId to version
        return confirmResult()
    }

    override suspend fun reject(
        planVersionId: Long,
        version: Int,
    ): RevisionDecision {
        rejects += planVersionId to version
        return rejectResult()
    }
}
