package dev.trening.engine.legacy

import dev.trening.engine.model.EngineException
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.WeekKind
import dev.trening.engine.templates.Templates
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class LegacyCalendarTest {
    private fun cal(
        template: TemplateId,
        elbow: Boolean,
    ) = buildCalendar("2026-11-16", Templates.getTemplate(template), Templates.getDeload(template), elbow)

    @Test
    fun `normalan ciklus - test, trening, dva deload-a, retest, nedelju za nedeljom`() {
        val c = cal(TemplateId.LETNJI, elbow = false)
        assertEquals(1 + 6 + 2 + 1, c.size)
        assertEquals(WeekKind.TEST, c.first().weekKind)
        assertEquals(WeekKind.RETEST, c.last().weekKind)
        assertEquals(2, c.count { it.weekKind == WeekKind.DELOAD })
        assertEquals(c.indices.toList(), c.map { it.weekIndex })
        assertEquals("2026-11-16", c.first().startDate)
        assertEquals("2026-11-23", c[1].startDate)
        assertNull(c.first().templateWeek)
        assertNull(c.last().trainingOrdinal)
        assertEquals((0 until 6).toList(), c.filter { it.weekKind == WeekKind.TRENING }.map { it.trainingOrdinal })
    }

    @Test
    fun `lakat rezim ubacuje lakat deload posle svake 3 trening nedelje sa istom nedeljom sablona`() {
        val c = cal(TemplateId.BEAST, elbow = true)
        val kinds = c.map { it.weekKind }
        // Beast ima 7 trening nedelja: lakat deload pre 4. i 7. (indeksi 3 i 6).
        assertEquals(2, kinds.count { it == WeekKind.LAKAT_DELOAD })
        val idx = kinds.indexOf(WeekKind.LAKAT_DELOAD)
        assertEquals(WeekKind.TRENING, kinds[idx + 1])
        assertEquals(c[idx].templateWeek, c[idx + 1].templateWeek)
        assertEquals(ELBOW_DELOAD_EVERY, c[idx].trainingOrdinal)
        assertEquals(1 + 7 + 2 + 2 + 1, c.size)
        assertTrue(c.zipWithNext().all { (a, b) -> a.startDate < b.startDate })
    }

    @Test
    fun `neispravan datum je invalid_date`() {
        assertEquals(
            "invalid_date",
            assertThrows<EngineException> { buildCalendar("x", emptyList(), emptyList(), false) }.code,
        )
    }
}
