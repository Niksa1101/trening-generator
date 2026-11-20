package dev.trening.data.db

import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.entity.RuleConfigEntity
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.data.db.entity.TrainingMaxRevisionEntity
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.model.TmReason
import java.time.Instant
import java.time.LocalDate

/**
 * Fabrike entiteta DB 3.2-3.4 za testove (Robolectric): razumne vrednosti za obavezne kolone, markeri izvedeni
 * iz statusa. Koriste ih i testovi drugih oblasti koji trebaju ciklus ili bateriju.
 */
object MacrocycleFixtures {
    val NOW: Instant = TestDatabases.FIXED_INSTANT
    val START: LocalDate = LocalDate.of(2026, 11, 16)

    fun ruleConfig(hash: String = "hash-fixture") = RuleConfigEntity(configHash = hash, createdAt = NOW)

    fun macrocycle(
        status: MacrocycleStatus = MacrocycleStatus.DRAFT,
        horizonWeeks: Int = 26,
    ) = MacrocycleEntity(
        status = status,
        horizonWeeks = horizonWeeks,
        startDate = START,
        targetEndDate = START.plusWeeks(horizonWeeks.toLong()),
        activeMarker = EntityMarkers.activeMacrocycle(status),
        createdAt = NOW,
    )

    fun revision(
        macrocycleId: Long,
        ruleConfigId: Long,
        revisionNo: Int = 1,
        status: DecisionStatus = DecisionStatus.PROPOSED,
    ) = MacrocycleRevisionEntity(
        macrocycleId = macrocycleId,
        revisionNo = revisionNo,
        status = status,
        reasonCode = ReasonCode.INITIAL_PLAN,
        source = ChangeSource.ENGINE,
        priorityMaxPct = 50,
        priorityIzdrzljivostPct = 30,
        priorityIzgledPct = 20,
        horizonWeeks = 26,
        plannedEndDate = START.plusWeeks(26),
        plannedCyclesJson = "[]",
        explanation = "Predlog makrociklusa.",
        engineVersion = "test-engine",
        ruleConfigId = ruleConfigId,
        inputsJson = "{}",
        inputsHash = "hash",
        basedOnVersion = 1,
        openMarker = EntityMarkers.openProposal(status),
        proposedAt = NOW,
    )

    fun cycle(
        macrocycleId: Long,
        revisionId: Long,
        sequenceNo: Int = 1,
        status: CycleStatus = CycleStatus.PROPOSED,
    ) = CycleEntity(
        macrocycleId = macrocycleId,
        macrocycleRevisionId = revisionId,
        sequenceNo = sequenceNo,
        goal = Goal.MAX,
        templateId = TemplateId.LETNJI,
        templateVersion = "letnji_v1",
        status = status,
        developmentWeeks = 6,
        plannedStartDate = START,
        plannedEndDate = START.plusWeeks(8),
        planMarker = EntityMarkers.planCycle(status),
        activeMarker = EntityMarkers.activeCycle(status),
        createdAt = NOW,
    )

    fun battery(
        cycleId: Long,
        kind: TestBatteryKind = TestBatteryKind.INITIAL,
        status: TestBatteryStatus = TestBatteryStatus.PLANNED,
    ) = TestBatteryEntity(
        cycleId = cycleId,
        kind = kind,
        status = status,
        startDate = START,
        endDate = START.plusDays(6),
        lockedAt = if (status == TestBatteryStatus.LOCKED) NOW else null,
        createdAt = NOW,
    )

    fun observation(
        batteryId: Long,
        testCode: TestCode = TestCode.Z,
        reps: Int? = 20,
        rir: Int? = 2,
    ) = TestObservationEntity(
        batteryId = batteryId,
        testCode = testCode,
        protocolCode = "max",
        protocolVersion = 1,
        exerciseCode = "sklek",
        method = TestProtocol.MAX,
        resultStatus = TestResultStatus.OBSERVED,
        observedReps = reps,
        reportedRir = rir,
        estimatedMax = if (reps != null && rir != null) reps + rir else null,
        conditionsHash = "cond-1",
        observedAt = NOW,
        createdAt = NOW,
        updatedAt = NOW,
    )

    fun trainingMax(
        ruleConfigId: Long,
        baseCode: TestCode = TestCode.Z,
        value: Int = 20,
        status: DecisionStatus = DecisionStatus.PROPOSED,
        effectiveFrom: LocalDate = START,
    ) = TrainingMaxRevisionEntity(
        baseCode = baseCode,
        value = value,
        status = status,
        reason = TmReason.INITIAL_TEST,
        source = ChangeSource.ENGINE,
        effectiveFrom = effectiveFrom,
        engineVersion = "test-engine",
        ruleConfigId = ruleConfigId,
        openMarker = EntityMarkers.openProposal(status),
        proposedAt = NOW,
    )
}
