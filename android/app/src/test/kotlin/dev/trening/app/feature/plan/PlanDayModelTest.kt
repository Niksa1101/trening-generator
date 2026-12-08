package dev.trening.app.feature.plan

import dev.trening.data.db.entity.SetLogEntity
import dev.trening.designsystem.component.TgStatus
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.SessionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class PlanDayModelTest {
    private val item =
        GeneratedItem(position = 0, exerciseCode = ExerciseCode.entries.first(), reps = 8, perLeg = false)

    private fun block(
        restKind: RestKind = RestKind.FIKSNA,
        restSec: Int? = 90,
    ) = GeneratedBlock(
        position = 0,
        kind = BlockKind.RAVNE,
        sets = 4,
        restKind = restKind,
        restSec = restSec,
        items = listOf(item),
    )

    private fun log(
        index: Int,
        reps: Int?,
        done: Boolean = true,
    ) = SetLogEntity(
        planItemId = 1,
        sessionId = 1,
        setIndex = index,
        targetReps = 8,
        actualReps = reps,
        done = done,
        loggedAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
    )

    @Test
    fun `sve serije su uradjene i idu redom`() {
        val actual =
            itemActual(block(), item, listOf(log(3, 6), log(0, 8), log(1, 8), log(2, 7)), SessionStatus.COMPLETED)
        assertEquals(TgStatus.Done, actual?.status)
        assertEquals(listOf("8", "8", "7", "6").map(SetResult::Value), actual?.results)
    }

    @Test
    fun `manje serija od plana je delimicno, a preskocena ostaje na svom mestu`() {
        val actual =
            itemActual(block(), item, listOf(log(0, 8), log(1, null, done = false)), SessionStatus.PARTIAL)
        assertEquals(TgStatus.Partial, actual?.status)
        assertEquals(listOf(SetResult.Value("8"), SetResult.Missed), actual?.results)
        assertEquals(1, actual?.done)
        assertEquals(4, actual?.planned)
    }

    @Test
    fun `bez uradjene serije je nije uradjeno`() {
        val skipped = itemActual(block(), item, listOf(log(0, null, done = false)), SessionStatus.IN_PROGRESS)
        assertEquals(TgStatus.Skipped, skipped?.status)
        val closed = itemActual(block(), item, emptyList(), SessionStatus.SKIPPED)
        assertEquals(TgStatus.Skipped, closed?.status)
    }

    @Test
    fun `bez upisa i bez zatvorenog treninga nema reda`() {
        for (status in listOf(SessionStatus.PLANNED, SessionStatus.ADJUSTED, SessionStatus.IN_PROGRESS)) {
            assertNull(itemActual(block(), item, emptyList(), status))
        }
    }

    @Test
    fun `pauza je kratka recenica`() {
        assertEquals("Pauza 90s", pauseLine(block()))
        assertEquals("Pauza do 90s", pauseLine(block(RestKind.DO)))
        assertEquals("Što kraća pauza", pauseLine(block(RestKind.MINIMALNA, null)))
        assertNull(pauseLine(block(RestKind.NEMA, null)))
    }
}
