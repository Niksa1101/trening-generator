package dev.trening.data.repo

import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestResultStatus
import kotlinx.serialization.Serializable
import kotlin.math.floor

// Istorija (PRD F10, F19.1): čisto računanje rezultata pre/posle i procenata serija. Bez baze i sata.

/** Ishod poređenja jednog testa između početne baterije i retesta. */
@Serializable
enum class HistoryResultKind {
    /** Isti protokol i uslovi: razlika i % imaju smisla. */
    COMPARED,

    /** Protokol ili uslovi su se promenili: retest je nova referenca, bez razlike. */
    NEW_REFERENCE,

    /** Nema početne vrednosti (preneta ili izostavljena): retest je nova referenca. */
    NO_START,

    /** Test nije ponovljen (odložen, izostavljen ili prekinut). */
    NOT_RETESTED,
}

data class HistoryResult(
    val code: TestCode,
    val kind: HistoryResultKind,
    val before: Int?,
    val after: Int?,
    /** Samo za [HistoryResultKind.COMPARED]. */
    val diff: Double?,
    /** Promena u % od `before`, jedna decimala; `null` kad je `before` 0. */
    val pct: Double?,
)

/** Serije jednog ciklusa ili makrociklusa prema tri nivoa plana (DB 3.5, F10). */
@Serializable
data class HistorySets(
    /** Serije početnog plana (do kraja ciklusa). */
    val baselineTotal: Int,
    /** Serije odobrenog plana, sa snapshot-om sesije gde postoji, bez bezbednosno prekinutih. */
    val adjustedTotal: Int,
    /** Serije započetih sesija (njihov snapshot), bez bezbednosno prekinutih. */
    val performedTotal: Int,
    /** Čekirane serije. */
    val done: Int,
) {
    val baselinePct: Double? get() = HistoryMath.percent(done, baselineTotal)
    val adjustedPct: Double? get() = HistoryMath.percent(done, adjustedTotal)
    val actualPct: Double? get() = HistoryMath.percent(done, performedTotal)

    operator fun plus(other: HistorySets): HistorySets =
        HistorySets(
            baselineTotal + other.baselineTotal,
            adjustedTotal + other.adjustedTotal,
            performedTotal + other.performedTotal,
            done + other.done,
        )

    companion object {
        val EMPTY = HistorySets(0, 0, 0, 0)
    }
}

object HistoryMath {
    /** Kao `Math.round(x * 10) / 10` u web referenci (pola naviše). */
    fun round1(value: Double): Double = floor(value * 10 + 0.5) / 10

    /** Procenat sa jednom decimalom; `null` kad nema serija u planu. */
    fun percent(
        done: Int,
        total: Int,
    ): Double? = if (total > 0) round1(done.toDouble() / total * 100) else null

    /**
     * Poređenje retesta sa početnim rezultatima (F19.1). Poredi se samo isti test sa istim protokolom i uslovima;
     * inače je retest nova referenca. Odloženi, izostavljeni i prekinuti testovi nemaju vrednost.
     */
    fun compareResults(
        before: List<TestObservationEntity>,
        after: List<TestObservationEntity>,
    ): List<HistoryResult> {
        val start = before.associateBy { it.testCode }
        val end = after.associateBy { it.testCode }
        return (start.keys + end.keys)
            .sortedBy { it.ordinal }
            .mapNotNull { code -> compareOne(code, start[code], end[code]) }
    }

    private fun compareOne(
        code: TestCode,
        before: TestObservationEntity?,
        after: TestObservationEntity?,
    ): HistoryResult? {
        val first = before?.value()
        val second = after?.value()
        return when {
            first == null && second == null -> null
            second == null -> HistoryResult(code, HistoryResultKind.NOT_RETESTED, first, null, null, null)
            first == null -> HistoryResult(code, HistoryResultKind.NO_START, null, second, null, null)
            before != null && after != null && !sameProtocol(before, after) ->
                HistoryResult(code, HistoryResultKind.NEW_REFERENCE, first, second, null, null)
            else -> {
                val diff = (second - first).toDouble()
                HistoryResult(
                    code,
                    HistoryResultKind.COMPARED,
                    first,
                    second,
                    diff,
                    if (first > 0) round1(diff / first * 100) else null,
                )
            }
        }
    }

    /** Beep ostaje nivo, ostalo su ponavljanja; samo posmatran rezultat ima vrednost (F19.2). */
    private fun TestObservationEntity.value(): Int? =
        if (resultStatus == TestResultStatus.OBSERVED) observedLevel ?: observedReps else null

    private fun sameProtocol(
        before: TestObservationEntity,
        after: TestObservationEntity,
    ): Boolean =
        before.conditionsHash == after.conditionsHash &&
            before.method == after.method &&
            before.protocolCode == after.protocolCode &&
            before.protocolVersion == after.protocolVersion &&
            before.exerciseCode == after.exerciseCode &&
            !(after.comparability == TestComparability.NOT_COMPARABLE && after.referenceObservationId == before.id)
}
