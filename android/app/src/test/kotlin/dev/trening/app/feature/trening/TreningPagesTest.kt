package dev.trening.app.feature.trening

import dev.trening.app.timer.logic.RestBlock
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.DayType
import dev.trening.engine.model.RehabKind
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.session.DayProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** Stranice ekrana Trening (D237): jedna vežba po stranici, kružni blokovi celi. */
class TreningPagesTest {
    private fun square(
        index: Int,
        status: SquareStatus = SquareStatus.PENDING,
    ) = SquareModel(index, index + 1, null, "5", status, 5, null, null, null, null)

    private fun item(
        block: Int,
        position: Int,
        vararg statuses: SquareStatus,
        penalty: Boolean = false,
    ) = ItemModel(
        id = (block * 10 + position).toLong(),
        blockPosition = block,
        position = position,
        name = "V$block$position",
        dose = "2 x 5",
        notes = emptyList(),
        targetRir = null,
        band = null,
        tempo = null,
        caption = SetsCaption.SETS,
        groups =
            listOf(
                statuses.ifEmpty { arrayOf(SquareStatus.PENDING, SquareStatus.PENDING) }.mapIndexed {
                    i,
                    s,
                    ->
                    square(i, s)
                },
            ),
        penalty = penalty,
        cancelledCount = 0,
    )

    private fun block(
        position: Int,
        kind: BlockKind,
        items: List<ItemModel>,
        rehab: RehabModel? = null,
        beep: TestCode? = null,
    ) = BlockModel(
        position = position,
        kind = kind,
        title = "Blok $position",
        rest = null,
        hints = emptyList(),
        text = null,
        rehab = rehab,
        items = items,
        restBlock = RestBlock(kind, RestKind.FIKSNA),
        beepTest = beep,
    )

    private fun day(
        vararg blocks: BlockModel,
        status: SessionStatus = SessionStatus.PLANNED,
    ) = DayModel(
        date = LocalDate.of(2026, 12, 8),
        title = "Dan",
        dayType = DayType.UPPER,
        cycleId = 1,
        planDayId = 1,
        notes = emptyList(),
        sessionId = null,
        sessionVersion = 0,
        status = status,
        skipReason = null,
        readiness = null,
        fromSnapshot = false,
        blocks = blocks.toList(),
        progress = DayProgress(total = 10, done = 0, cancelled = 0),
    )

    @Test
    fun `ravne serije daju stranicu po vezbi, kruzni blokovi i rehab po bloku`() {
        val day =
            day(
                block(0, BlockKind.RAVNE, listOf(item(0, 0), item(0, 1))),
                block(1, BlockKind.SUPERSET, listOf(item(1, 0), item(1, 1))),
                block(2, BlockKind.KOMPLEKS, listOf(item(2, 0), item(2, 1))),
                block(3, BlockKind.EMOM, listOf(item(3, 0), item(3, 1))),
                block(4, BlockKind.KRUZNI, listOf(item(4, 0), item(4, 1))),
                block(5, BlockKind.TALAS, listOf(item(5, 0), item(5, 1))),
                block(6, BlockKind.ABS, listOf(item(6, 0), item(6, 1))),
                block(7, BlockKind.HIIT, listOf(item(7, 0), item(7, 1))),
                block(8, BlockKind.PENALTY, listOf(item(8, 0), item(8, 1, penalty = true))),
                block(9, BlockKind.TEKST, emptyList(), rehab = RehabModel(RehabKind.REHAB, false, null, null)),
                block(10, BlockKind.TOP_BACKOFF, listOf(item(10, 0))),
                block(11, BlockKind.TEST, listOf(item(11, 0), item(11, 1)), beep = TestCode.BEEP_Z),
                block(12, BlockKind.JR, listOf(item(12, 0), item(12, 1))),
            )
        assertEquals(
            listOf(
                TreningPage(0, 0),
                TreningPage(0, 1),
                TreningPage(1),
                TreningPage(2),
                TreningPage(3),
                TreningPage(4),
                TreningPage(5),
                TreningPage(6),
                TreningPage(7),
                TreningPage(8),
                TreningPage(9),
                TreningPage(10),
                TreningPage(11),
                TreningPage(12, 0),
                TreningPage(12, 1),
            ),
            pagesOf(day),
        )
    }

    @Test
    fun `pocetna stranica je stranica sledeceg koraka, inace prva`() {
        val done = arrayOf(SquareStatus.DONE, SquareStatus.DONE)
        val started =
            day(
                block(0, BlockKind.RAVNE, listOf(item(0, 0, *done), item(0, 1, *done))),
                block(1, BlockKind.SUPERSET, listOf(item(1, 0, *done), item(1, 1))),
                block(2, BlockKind.RAVNE, listOf(item(2, 0))),
            )
        assertEquals(2, initialPageIndex(started))
        val closed = started.copy(status = SessionStatus.PARTIAL)
        assertNull(activePageIndex(closed))
        assertEquals(0, initialPageIndex(closed))
        assertEquals(0, initialPageIndex(day()))
    }

    @Test
    fun `automatski prelaz samo kad je korisnik bio na aktivnoj stranici`() {
        // Bio na aktivnoj stranici 1, sledeći korak prešao na 2: prelaz.
        assertEquals(2, autoAdvance(current = 1, previousActive = 1, newActive = 2))
        // Sledeći korak preskočio stranicu (već urađena): ide na novu aktivnu.
        assertEquals(4, autoAdvance(current = 1, previousActive = 1, newActive = 4))
        // Korisnik je ručno na drugoj stranici: ostaje.
        assertNull(autoAdvance(current = 3, previousActive = 1, newActive = 2))
        // Kraj dana ili korak unazad: bez pomeranja.
        assertNull(autoAdvance(current = 1, previousActive = 1, newActive = null))
        assertNull(autoAdvance(current = 1, previousActive = 1, newActive = 1))
        assertNull(autoAdvance(current = 1, previousActive = 1, newActive = 0))
    }

    @Test
    fun `stanje stranice ne racuna kaznenu stavku`() {
        val day =
            day(
                block(0, BlockKind.RAVNE, listOf(item(0, 0), item(0, 1, SquareStatus.DONE, SquareStatus.PENDING))),
                block(1, BlockKind.RAVNE, listOf(item(1, 0, SquareStatus.DONE, SquareStatus.DONE))),
                block(2, BlockKind.RAVNE, listOf(item(2, 0, SquareStatus.SKIPPED, SquareStatus.SKIPPED))),
                block(
                    3,
                    BlockKind.PENALTY,
                    listOf(item(3, 0, SquareStatus.DONE), item(3, 1, SquareStatus.PENDING, penalty = true)),
                ),
                block(4, BlockKind.TEKST, emptyList(), rehab = RehabModel(RehabKind.PREHAB, true, null, null)),
            )
        val summaries = pagesOf(day).map { pageSummary(day, it) }
        assertEquals(
            listOf(
                PageSummary(PageStatus.PLANNED, 0, 2),
                PageSummary(PageStatus.PARTIAL, 1, 2),
                PageSummary(PageStatus.DONE, 2, 2),
                PageSummary(PageStatus.SKIPPED, 0, 2),
                PageSummary(PageStatus.DONE, 1, 1),
                PageSummary(PageStatus.DONE, 1, 1),
            ),
            summaries,
        )
        assertEquals("V00", pageTitle(day, TreningPage(0, 0)))
        assertEquals("Blok 3", pageTitle(day, TreningPage(3)))
    }
}
