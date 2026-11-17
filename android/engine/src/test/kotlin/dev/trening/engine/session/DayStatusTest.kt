package dev.trening.engine.session

import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SkipReason
import dev.trening.engine.model.metaOf
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Status dana (F5.2, D44) i bezbednosno zaustavljanje `cancelled_from_set` (DB 5.5). */
class DayStatusTest {
    private fun ravne(
        position: Int,
        sets: Int,
        cancelledFromSet: Int? = null,
    ) = SessionBlock(
        position = position,
        kind = BlockKind.RAVNE,
        sets = sets,
        items = listOf(SessionItem(0, reps = 10, cancelledFromSet = cancelledFromSet)),
    )

    private fun marks(
        block: Int,
        vararg setIndexes: Int,
    ) = setIndexes.map { SetMark(block, 0, it, done = true) }

    @Test
    fun `status dana po cekiranim serijama`() {
        assertNull(autoDayStatus(0, 0))
        assertEquals(SessionStatus.PLANNED, autoDayStatus(0, 5))
        assertEquals(SessionStatus.PARTIAL, autoDayStatus(2, 5))
        assertEquals(SessionStatus.COMPLETED, autoDayStatus(5, 5))
    }

    @Test
    fun `napredak broji samo done serije u opsegu plana`() {
        val day = SessionDay(listOf(ravne(0, 3)))
        val m =
            marks(0, 0, 1, 7) + SetMark(0, 0, 2, done = false) + SetMark(9, 9, 0, done = true) +
                SetMark(0, 0, 1, done = true)
        val p = dayProgress(day, m)
        assertEquals(DayProgress(total = 3, done = 2, cancelled = 0), p)
        assertEquals(1, p.missing)
        assertEquals(SessionStatus.PARTIAL, autoDayStatus(p))
    }

    @Test
    fun `TH BH delovi, lestvice, EMOM runde i penalty u statusu dana`() {
        val thbh = SessionBlock(0, BlockKind.TH_BH, 2, items = listOf(SessionItem(0, repsScheme = listOf(4, 3, 2))))
        val jr = SessionBlock(1, BlockKind.JR, 2, items = listOf(SessionItem(0, repsScheme = listOf(1, 2))))
        val emom =
            SessionBlock(
                2,
                BlockKind.EMOM,
                2,
                metaOf("rotate" to JsonPrimitive(true)),
                listOf(SessionItem(0, reps = 5), SessionItem(1, reps = 5)),
            )
        val penalty =
            SessionBlock(
                3,
                BlockKind.PENALTY,
                2,
                metaOf("penalty" to JsonObject(mapOf("position" to JsonPrimitive(1)))),
                listOf(SessionItem(0, reps = 20), SessionItem(1, reps = 10)),
            )
        val day = SessionDay(listOf(thbh, jr, emom, penalty))
        // 6 + 4 + 4 + 2 (penalty stavka 1 se ne broji)
        assertEquals(16, daySetCount(day))
        val all =
            (0 until 6).map { SetMark(0, 0, it, true) } +
                (0 until 4).map { SetMark(1, 0, it, true) } +
                (0 until 2).flatMap { s -> (0..1).map { SetMark(2, it, s, true) } } +
                (0 until 2).map { SetMark(3, 0, it, true) }
        assertEquals(DayStatusResult.Resolved(SessionStatus.COMPLETED), resolveDayStatus(day, all))
        // kaznene serije nisu obavezne: njihovo cekiranje se ne racuna
        val withPenalty = all + (0 until 2).map { SetMark(3, 1, it, true) }
        assertEquals(DayProgress(16, 16, 0), dayProgress(day, withPenalty))
        assertEquals(DayStatusResult.Resolved(SessionStatus.PARTIAL), resolveDayStatus(day, all.drop(1)))
    }

    @Test
    fun `bezbednosno prekinute serije nisu propustene`() {
        val day = SessionDay(listOf(ravne(0, 4, cancelledFromSet = 2), ravne(1, 3, cancelledFromSet = 0)))
        val p = dayProgress(day, marks(0, 0, 1))
        assertEquals(DayProgress(total = 7, done = 2, cancelled = 5), p)
        assertEquals(2, p.required)
        assertEquals(0, p.missing)
        assertEquals(DayStatusResult.Resolved(SessionStatus.COMPLETED), resolveDayStatus(p))
    }

    @Test
    fun `propustena serija pre granice prekida ostaje delimicna`() {
        val day = SessionDay(listOf(ravne(0, 4, cancelledFromSet = 3)))
        val p = dayProgress(day, marks(0, 0, 2))
        assertEquals(DayProgress(total = 4, done = 2, cancelled = 1), p)
        assertEquals(1, p.missing)
        assertEquals(DayStatusResult.Resolved(SessionStatus.PARTIAL), resolveDayStatus(p))
    }

    @Test
    fun `cekirana serija posle granice ostaje cekirana`() {
        val day = SessionDay(listOf(ravne(0, 4, cancelledFromSet = 1)))
        val p = dayProgress(day, marks(0, 0, 2))
        assertEquals(DayProgress(total = 4, done = 2, cancelled = 2), p)
        assertEquals(DayStatusResult.Resolved(SessionStatus.COMPLETED), resolveDayStatus(p))
    }

    @Test
    fun `sve prekinuto bez uradjenih serija je preskoceno zbog bezbednosti, ne neuspeh`() {
        val day = SessionDay(listOf(ravne(0, 3, cancelledFromSet = 0)))
        val r = resolveDayStatus(day, emptyList())
        assertEquals(DayStatusResult.Resolved(SessionStatus.SKIPPED, SkipReason.SAFETY), r)
    }

    @Test
    fun `preskakanje bez razloga se odbija`() {
        val p = DayProgress(total = 3, done = 0, cancelled = 0)
        assertEquals(
            DayStatusResult.Rejected(DayStatusRejection.SKIP_REASON_REQUIRED),
            resolveDayStatus(p, skipRequested = true, skipReason = null),
        )
        // razlog je obavezan i kad su serije vec cekirane
        assertEquals(
            DayStatusResult.Rejected(DayStatusRejection.SKIP_REASON_REQUIRED),
            resolveDayStatus(p.copy(done = 1), skipRequested = true),
        )
    }

    @Test
    fun `preskakanje sa razlogom - skipped dok nema cekiranih serija, posle auto status`() {
        val p = DayProgress(total = 3, done = 0, cancelled = 0)
        assertEquals(
            DayStatusResult.Resolved(SessionStatus.SKIPPED, SkipReason.TIME),
            resolveDayStatus(p, skipRequested = true, skipReason = SkipReason.TIME),
        )
        assertEquals(
            DayStatusResult.Resolved(SessionStatus.PARTIAL),
            resolveDayStatus(p.copy(done = 1), skipRequested = true, skipReason = SkipReason.TIME),
        )
    }

    @Test
    fun `dan bez serija ne menja status, dan sa serijama bez cekiranja je planiran`() {
        val day = SessionDay(listOf(SessionBlock(0, BlockKind.TEKST, null)))
        assertEquals(DayStatusResult.Resolved(null), resolveDayStatus(day, emptyList()))
        assertEquals(
            DayStatusResult.Resolved(SessionStatus.PLANNED),
            resolveDayStatus(SessionDay(listOf(ravne(0, 2))), emptyList()),
        )
    }

    @Test
    fun `razlog preskakanja bez zahteva se ignorise`() {
        val p = DayProgress(total = 2, done = 2, cancelled = 0)
        assertEquals(
            DayStatusResult.Resolved(SessionStatus.COMPLETED),
            resolveDayStatus(p, skipRequested = false, skipReason = SkipReason.TIME),
        )
    }
}
