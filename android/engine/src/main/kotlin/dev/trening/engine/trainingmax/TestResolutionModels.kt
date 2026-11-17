@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.trainingmax

import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.Goal
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.Modification
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.model.TmReason
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

// Ugovor `resolveTests` (PRD F19). Stub (T009); T028 ga implementira i sme da doda polja.

/** Zakljucan test zapis (`test_observation`). Beep je nivo (`observedLevel`, ceo broj), ne ponavljanja. */
@Serializable
data class TestRecord(
    val testCode: TestCode,
    val protocol: TestProtocol,
    val status: TestResultStatus,
    val date: LocalDate,
    val observedReps: Int? = null,
    val reportedRir: Int? = null,
    val observedLevel: Int? = null,
    /** Kljuc uporedivosti: pokret, hvat, tehnika, tempo, guma, visina oslonca, protokol (F19.1). */
    val conditionsKey: String? = null,
)

@Serializable
data class TestResolutionInput(
    val goal: Goal,
    val nextGoal: Goal? = null,
    val elbowMode: Boolean,
    val elbowPhase: ElbowPhase? = null,
    val dipsPhase: DipsPhase? = null,
    /** Prethodni zakljucani rezultati (npr. retest prethodnog ciklusa). */
    val previous: List<TestRecord> = emptyList(),
    /** Rezultati tekuce baterije. */
    val current: List<TestRecord> = emptyList(),
)

/** Test koji baterija trazi (ili ne trazi, uz razlog). */
@Serializable
data class RequiredTest(
    val testCode: TestCode,
    val protocol: TestProtocol,
    /** `deferred` / `not_tested` kad test nije potreban ili nije bezbedan. */
    val status: TestResultStatus? = null,
    val reason: ReasonCode? = null,
)

/** Predlog `training_max_revision` (F19.2): observed, estimated i konzervativni TM su odvojeni. */
@Serializable
data class TrainingMaxProposal(
    val baseCode: TestCode,
    val observed: Int? = null,
    val estimated: Int? = null,
    val trainingMax: Int,
    val reason: TmReason,
    val reasonCode: ReasonCode,
    val comparability: TestComparability,
)

@Serializable
data class TestResolution(
    val tests: List<RequiredTest>,
    val trainingMaxes: List<TrainingMaxProposal> = emptyList(),
    val modifications: List<Modification> = emptyList(),
    val stamp: EngineStamp,
)
