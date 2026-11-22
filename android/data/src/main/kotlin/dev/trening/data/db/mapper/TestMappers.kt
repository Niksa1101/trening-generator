package dev.trening.data.db.mapper

import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.data.db.entity.TrainingMaxRevisionEntity
import dev.trening.engine.model.TestCode
import dev.trening.engine.trainingmax.TestRecord
import java.time.Instant
import java.time.LocalDate

// T031 (DB 3.4): mapperi engine <-> entiteti testova i training max-a.

/** `conditions_hash` je NOT NULL; zapis bez ključa uslova (`TestRecord.conditionsKey == null`) nosi ovu vrednost. */
const val NO_CONDITIONS_HASH = "-"

/**
 * Zaključani engine zapis kao `test_observation`. Dan testa (`TestRecord.date`) baza ne čuva kao kolonu
 * (dan je u sesiji / bateriji), pa se prosleđuje [observedAt]. `estimated_max` je `reps + RIR` (nije PR, F19.2).
 */
fun TestRecord.toObservationEntity(
    batteryId: Long,
    protocolCode: String,
    protocolVersion: Int,
    exerciseCode: String,
    createdAt: Instant,
    observedAt: Instant? = null,
    sessionId: Long? = null,
    planBlockId: Long? = null,
    referenceObservationId: Long? = null,
): TestObservationEntity =
    TestObservationEntity(
        batteryId = batteryId,
        sessionId = sessionId,
        planBlockId = planBlockId,
        referenceObservationId = referenceObservationId,
        testCode = testCode,
        protocolCode = protocolCode,
        protocolVersion = protocolVersion,
        exerciseCode = exerciseCode,
        method = protocol,
        resultStatus = status,
        observedReps = observedReps,
        observedLevel = observedLevel,
        reportedRir = reportedRir,
        estimatedMax = observedReps?.let { reps -> reportedRir?.let { reps + it } },
        bandLabel = bandLabel,
        conditionsHash = conditionsKey ?: NO_CONDITIONS_HASH,
        observedAt = observedAt,
        createdAt = createdAt,
        updatedAt = createdAt,
    )

/** Red `test_observation` kao engine zapis; [date] je dan testa (iz sesije ili baterije). */
fun TestObservationEntity.toTestRecord(date: LocalDate): TestRecord =
    TestRecord(
        testCode = testCode,
        protocol = method,
        status = resultStatus,
        date = date,
        observedReps = observedReps,
        reportedRir = reportedRir,
        observedLevel = observedLevel,
        conditionsKey = conditionsHash.takeIf { it != NO_CONDITIONS_HASH },
        bandLabel = bandLabel,
    )

/** Važeći training max po bazi (ulaz za plan): `base_code` -> `value`; kasniji red iste baze pobeđuje. */
fun List<TrainingMaxRevisionEntity>.toTrainingMaxMap(): Map<TestCode, Int> = associate { it.baseCode to it.value }
