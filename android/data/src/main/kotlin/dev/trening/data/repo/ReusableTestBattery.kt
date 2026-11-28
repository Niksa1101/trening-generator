package dev.trening.data.repo

import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.engine.bases.MINIMUMS
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.templates.TEST_DEFS
import dev.trening.engine.trainingmax.RequiredTest
import dev.trening.engine.trainingmax.TEST_PROTOCOL_VERSION
import dev.trening.engine.trainingmax.testConditionsKey
import java.time.LocalDate
import java.time.ZoneId

private const val REUSE_DAYS = 14L

/** Ponovna upotreba zahteva celu potrebnu bateriju u istim standardnim uslovima (F19.1). */
internal suspend fun reusableBattery(
    db: TreningDatabase,
    previousCycle: CycleEntity,
    required: List<RequiredTest>,
    start: LocalDate,
    zone: ZoneId,
): TestBatteryEntity? {
    val candidates = required.filter { it.status == null }
    if (candidates.isEmpty()) return null
    val dao = db.testDao()
    val retest = previousCycle.retestBatteryId?.let { dao.batteryWithObservations(it) } ?: return null
    val battery = retest.battery
    val lockedOn = battery.lockedAt?.atZone(zone)?.toLocalDate() ?: return null
    val earliest = start.minusDays(REUSE_DAYS)
    if (battery.cycleId != previousCycle.id || battery.status != TestBatteryStatus.LOCKED ||
        battery.kind !in setOf(TestBatteryKind.RETEST, TestBatteryKind.PARTIAL_RETEST) ||
        battery.endDate >= start || lockedOn !in earliest..start
    ) {
        return null
    }
    val observations = retest.observations.associateBy { it.testCode }
    for (test in candidates) {
        val row = observations[test.testCode] ?: return null
        val observedOn = row.observedAt?.atZone(zone)?.toLocalDate() ?: return null
        if (observedOn !in maxOf(earliest, battery.startDate)..minOf(lockedOn, battery.endDate) || !row.matches(test)) {
            return null
        }
        val reference = row.referenceObservationId?.let { dao.observation(it) }
        if (row.referenceObservationId != null &&
            (
                reference == null || reference.batteryId != previousCycle.initialBatteryId ||
                    !reference.matches(
                        test,
                    ) ||
                    row.comparability != TestComparability.COMPARABLE
            )
        ) {
            return null
        }
    }
    return battery
}

private fun TestObservationEntity.matches(test: RequiredTest): Boolean {
    val definition = TEST_DEFS[test.testCode] ?: return false
    val conditions = testConditionsKey(test.testCode, test.protocol, definition.exercise, definition.paused)
    val enough =
        if (test.protocol == TestProtocol.BEEP) {
            observedLevel != null
        } else {
            observedReps?.let { it >= (MINIMUMS[testCode] ?: 0) } == true
        }
    return testCode == test.testCode && resultStatus == TestResultStatus.OBSERVED &&
        method == test.protocol && protocolCode == test.protocol.code && protocolVersion == TEST_PROTOCOL_VERSION &&
        exerciseCode == definition.exercise.code && conditionsHash == conditions && enough
}
