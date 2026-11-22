package dev.trening.data.revision

import dev.trening.data.db.ParityPlans
import dev.trening.engine.model.ExerciseFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RevisionDiffTest {
    private val plan = ParityPlans.load("cycle-letnji-normal-default-small")
    private val from = LocalDate.parse("2026-12-01")
    private val future = plan.days.filter { LocalDate.parse(it.date) >= from }

    private fun compute(
        after: List<dev.trening.engine.model.GeneratedDay>,
        endAfter: LocalDate? = null,
    ) = RevisionDiffs.compute(
        from,
        future,
        after,
        LocalDate.parse(plan.endDate),
        endAfter ?: LocalDate.parse(plan.endDate),
    )

    @Test
    fun `isti plan nema razlike`() {
        val diff = compute(future)
        assertTrue(diff.isEmpty)
        assertEquals(diff.setsBefore, diff.setsAfter)
        assertTrue(diff.days.isEmpty() && diff.families.isEmpty())
    }

    @Test
    fun `manje serija menja dane i porodice`() {
        val after =
            future.map { d -> d.copy(blocks = d.blocks.map { b -> b.copy(sets = b.sets?.let { maxOf(1, it - 1) }) }) }
        val diff = compute(after)
        assertTrue(diff.daysChanged > 0)
        assertEquals(0, diff.daysAdded + diff.daysRemoved)
        assertTrue(diff.setsAfter < diff.setsBefore)
        assertTrue(diff.families.all { it.after < it.before })
        assertTrue(diff.days.all { it.setsAfter <= it.setsBefore })
        assertTrue(diff.families.none { it.family == ExerciseFamily.TEKST })
    }

    @Test
    fun `dodati i uklonjeni dani`() {
        val diff = compute(future.drop(2).dropLast(0) + emptyList())
        assertEquals(2, diff.daysRemoved)
        val more = RevisionDiffs.compute(from, future.drop(3), future, null, null)
        assertEquals(3, more.daysAdded)
    }

    @Test
    fun `kraj ciklusa i json`() {
        val diff = compute(future, LocalDate.parse("2027-02-07"))
        assertEquals("2027-01-24", diff.endBefore)
        assertEquals("2027-02-07", diff.endAfter)
        assertTrue(!diff.isEmpty)
        assertEquals(diff, RevisionDiff.parse(diff.toJson()))
    }

    @Test
    fun `prazan ili los zapis se cita kao nema razlike`() {
        assertNull(RevisionDiff.parse("{}"))
        assertNull(RevisionDiff.parse("nije json"))
    }
}
