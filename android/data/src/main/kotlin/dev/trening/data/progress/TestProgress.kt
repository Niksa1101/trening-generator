package dev.trening.data.progress

import dev.trening.data.db.dao.ObservationRow
import dev.trening.data.db.entity.TrainingMaxRevisionEntity
import dev.trening.data.db.mapper.NO_CONDITIONS_HASH
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.templates.TEST_DEFS

// T066: rezultati testova po protokolu i uslovima (F19.1) i training max odvojeno (F19.2).

private const val FULL_FACTOR_BP = 10_000

/** Interval beep testa (Sistem 2.3) kad blok nije sačuvan; drugi protokoli nemaju interval. */
private fun defaultBeepInterval(code: TestCode): Int? = TEST_DEFS[code]?.intervalSec

private data class SeriesKey(
    val testCode: TestCode,
    val method: TestProtocol,
    val exerciseCode: String,
    val protocolCode: String,
    val protocolVersion: Int,
    val conditionsHash: String,
    val beepIntervalSec: Int?,
)

/**
 * Serije testova: red ide u istu seriju samo uz isti test, protokol, verziju, vežbu, uslove (heš iz engine-a) i
 * beep interval. Procena (`estimated_max`) je dodatak tački i ne ulazi u rekord ni u promenu (F19.2).
 */
fun buildTestSeries(rows: List<ObservationRow>): List<TestSeries> {
    val groups =
        rows.groupBy { row ->
            val o = row.observation
            SeriesKey(
                o.testCode,
                o.method,
                o.exerciseCode,
                o.protocolCode,
                o.protocolVersion,
                o.conditionsHash,
                if (o.method == TestProtocol.BEEP) row.blockIntervalSec ?: defaultBeepInterval(o.testCode) else null,
            )
        }
    return groups
        .map { (key, members) -> series(key, members) }
        .sortedWith(
            compareBy(
                { it.testCode.ordinal },
                { it.method.ordinal },
                { it.beepIntervalSec ?: 0 },
                { it.exerciseCode },
                { it.protocolCode },
            ),
        )
}

private fun series(
    key: SeriesKey,
    members: List<ObservationRow>,
): TestSeries {
    val known = key.conditionsHash != NO_CONDITIONS_HASH
    val observed = members.filter { it.observation.resultStatus == TestResultStatus.OBSERVED }
    val points =
        observed.mapIndexed { index, row ->
            val o = row.observation
            TestPoint(
                date = row.date,
                value = o.observedLevel ?: o.observedReps,
                estimatedMax = o.estimatedMax,
                reportedRir = o.reportedRir,
                startsNewReference =
                    index > 0 &&
                        (
                            o.comparability == TestComparability.NEW_REFERENCE ||
                                o.comparability == TestComparability.NOT_COMPARABLE
                        ),
            )
        }
    val segment = points.lastSegment().mapNotNull { it.value }
    val last = members.last().observation
    return TestSeries(
        testCode = key.testCode,
        method = key.method,
        exerciseCode = key.exerciseCode,
        protocolCode = key.protocolCode,
        beepIntervalSec = key.beepIntervalSec,
        conditions = TestConditions(known, last.bandLabel, last.supportHeightCm, last.tempo),
        points = points,
        omitted = members.size - observed.size,
        record = if (known) segment.maxOrNull() else null,
        change = if (known && segment.size >= 2) Change(segment[segment.size - 2], segment.last()) else null,
    )
}

/** Poslednji uporediv segment: od poslednje tačke koja počinje novu referencu (uključivo) do kraja. */
private fun List<TestPoint>.lastSegment(): List<TestPoint> =
    subList(indexOfLast { it.startsNewReference }.coerceAtLeast(0), size)

/** Potvrđene revizije training maxa po bazi, hronološki. Izvedena baza i konzervativni faktor su označeni. */
fun buildTrainingMaxSeries(rows: List<TrainingMaxRevisionEntity>): List<TrainingMaxSeries> =
    rows
        .groupBy { it.baseCode }
        .map { (base, revisions) ->
            TrainingMaxSeries(
                baseCode = base,
                points =
                    revisions.map {
                        TrainingMaxPoint(
                            effectiveFrom = it.effectiveFrom,
                            value = it.value,
                            reason = it.reason,
                            derivedFrom = it.derivedFromCode,
                            conservative = (it.conservativeFactorBp ?: FULL_FACTOR_BP) < FULL_FACTOR_BP,
                        )
                    },
                bandLabel = revisions.last().bandLabel,
            )
        }.sortedBy { it.baseCode.ordinal }
