@file:UseSerializers(LocalDateIso::class)

package dev.trening.data.repo

import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.engine.model.EngineStorageJson
import dev.trening.engine.model.Goal
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.periodization.CycleRecommendation
import dev.trening.engine.periodization.NextCycleInput
import dev.trening.engine.specialization.SpecializationTarget
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

data class CycleEvaluation(
    val cycle: CycleEntity,
    val macrocycle: MacrocycleEntity,
    val plannedNext: CycleEntity?,
    val summary: CycleEvaluationSummary,
    val completedSessionDates: List<LocalDate>,
    val recommendationInput: NextCycleInput?,
    val recommendation: CycleRecommendation?,
    val macrocycleSummary: MacrocycleEvaluationSummary?,
) {
    /** Čuva se uz ciklus u šifrovanoj bazi. Audit dobija samo identifikatore i pečat. */
    fun evaluationJson(): String =
        EngineStorageJson.encodeToString(
            StoredCycleEvaluation.serializer(),
            StoredCycleEvaluation(summary, recommendation),
        )
}

@Serializable
data class CycleEvaluationSummary(
    val results: List<EvaluationTestResult>,
    val sets: HistorySets,
    val recovery: EvaluationRecovery,
    val targets: List<SpecializationTarget>,
    val accessories: List<EvaluationAccessory>,
)

@Serializable
data class EvaluationTestResult(
    val code: TestCode,
    val kind: HistoryResultKind,
    val before: Int?,
    val after: Int?,
    val pct: Double?,
    val beforeProtocol: TestProtocol?,
    val afterProtocol: TestProtocol?,
    val status: TestResultStatus,
    val reason: ReasonCode?,
)

/** Dva nepreklopljena prozora na početku i na kraju ciklusa. */
@Serializable
data class EvaluationRecovery(
    val early: Map<ReadinessStatus, Int>,
    val recent: Map<ReadinessStatus, Int>,
)

/** Početno i poslednje izvođenje u istoj varijanti, gumi i visini oslonca. */
@Serializable
data class EvaluationAccessory(
    val exerciseCode: String,
    val variantCode: String,
    val bandLabel: String?,
    val supportHeightCm: Int?,
    val performedSets: Int,
    val exposures: Int,
    val firstLoadG: Int?,
    val lastLoadG: Int?,
    val firstRepsPerSet: Double?,
    val lastRepsPerSet: Double?,
    val lastRir: Double?,
)

data class MacrocycleEvaluationSummary(
    val completedCycles: Int,
    val abortedCycles: Int,
    val trainedWeeks: Map<Goal, Int>,
    val sets: HistorySets,
)

@Serializable
private data class StoredCycleEvaluation(
    val summary: CycleEvaluationSummary,
    val recommendation: CycleRecommendation?,
    val version: Int = 1,
)

internal fun decodeCycleEvaluationSummary(json: String): CycleEvaluationSummary? =
    try {
        EngineStorageJson.decodeFromString(StoredCycleEvaluation.serializer(), json).summary
    } catch (_: SerializationException) {
        null
    }
