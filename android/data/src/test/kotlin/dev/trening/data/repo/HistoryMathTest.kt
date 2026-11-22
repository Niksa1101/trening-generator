package dev.trening.data.repo

import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Poređenje pre/posle i procenti serija (PRD F10, F19.1) na ručno izračunatim vrednostima. */
class HistoryMathTest {
    private fun obs(
        code: TestCode,
        reps: Int?,
        hash: String = "cond-1",
        status: TestResultStatus = TestResultStatus.OBSERVED,
        method: TestProtocol = TestProtocol.MAX,
        level: Int? = null,
        id: Long = 0,
    ): TestObservationEntity =
        MacrocycleFixtures
            .observation(1, code, reps)
            .copy(id = id, conditionsHash = hash, resultStatus = status, method = method, observedLevel = level)

    @Test
    fun istiProtokolDajeRazlikuIProcenatSaJednomDecimalom() {
        val result = HistoryMath.compareResults(listOf(obs(TestCode.Z, 12)), listOf(obs(TestCode.Z, 15))).single()
        assertEquals(HistoryResultKind.COMPARED, result.kind)
        assertEquals(3.0, result.diff)
        assertEquals(25.0, result.pct)
        val odd = HistoryMath.compareResults(listOf(obs(TestCode.Z, 7)), listOf(obs(TestCode.Z, 8))).single()
        assertEquals(14.3, odd.pct)
        val drop = HistoryMath.compareResults(listOf(obs(TestCode.Z, 8)), listOf(obs(TestCode.Z, 7))).single()
        assertEquals(-12.5, drop.pct)
    }

    @Test
    fun promenaProtokolaJeNovaReferencaBezRazlike() {
        val before = listOf(obs(TestCode.Z, 12), obs(TestCode.S, 20, method = TestProtocol.MAX_60S))
        val after = listOf(obs(TestCode.Z, 14, hash = "cond-2"), obs(TestCode.S, 25))
        val results = HistoryMath.compareResults(before, after)
        assertEquals(listOf(HistoryResultKind.NEW_REFERENCE, HistoryResultKind.NEW_REFERENCE), results.map { it.kind })
        results.forEach {
            assertNull(it.diff)
            assertNull(it.pct)
        }
        assertEquals(12, results.first().before)
        assertEquals(14, results.first().after)
    }

    @Test
    fun vecDokumentovanaNeuporedivostPoStoredPoljuTakoDajeNovuReferencu() {
        val before = obs(TestCode.Z, 12, id = 7)
        val after =
            obs(TestCode.Z, 14).copy(
                comparability = dev.trening.engine.model.TestComparability.NOT_COMPARABLE,
                referenceObservationId = 7,
            )
        assertEquals(
            HistoryResultKind.NEW_REFERENCE,
            HistoryMath.compareResults(listOf(before), listOf(after)).single().kind,
        )
    }

    @Test
    fun beepJeNivoIOdlozenIliNetestiranTestNemaVrednost() {
        val beepBefore = obs(TestCode.BEEP_Z, null, method = TestProtocol.BEEP, level = 8)
        val beepAfter = obs(TestCode.BEEP_Z, null, method = TestProtocol.BEEP, level = 10)
        val beep = HistoryMath.compareResults(listOf(beepBefore), listOf(beepAfter)).single()
        assertEquals(8, beep.before)
        assertEquals(10, beep.after)
        assertEquals(25.0, beep.pct)

        val deferred = obs(TestCode.Z, null, status = TestResultStatus.DEFERRED)
        val results = HistoryMath.compareResults(listOf(obs(TestCode.Z, 12), obs(TestCode.S, 20)), listOf(deferred))
        assertEquals(listOf(HistoryResultKind.NOT_RETESTED, HistoryResultKind.NOT_RETESTED), results.map { it.kind })
        assertEquals(listOf(TestCode.Z, TestCode.S), results.map { it.code })
        assertNull(results.first().after)
    }

    @Test
    fun bezPocetneVrednostiRetestJeNovaReferencaAPocetakNula() {
        val noStart = HistoryMath.compareResults(emptyList(), listOf(obs(TestCode.N, 9))).single()
        assertEquals(HistoryResultKind.NO_START, noStart.kind)
        assertEquals(9, noStart.after)
        val zero = HistoryMath.compareResults(listOf(obs(TestCode.N, 0)), listOf(obs(TestCode.N, 4))).single()
        assertEquals(HistoryResultKind.COMPARED, zero.kind)
        assertEquals(4.0, zero.diff)
        assertNull(zero.pct)
    }

    @Test
    fun procenatSerijaZaokruzujeNaviseNaJednuDecimalu() {
        assertEquals(79.2, HistoryMath.percent(412, 520))
        assertEquals(12.5, HistoryMath.percent(1, 8))
        assertEquals(66.7, HistoryMath.percent(2, 3))
        assertEquals(0.0, HistoryMath.percent(0, 5))
        assertNull(HistoryMath.percent(3, 0))
    }
}
