package dev.trening.data.revision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RevisionDatesTest {
    private val today = LocalDate.parse("2026-12-01")
    private val days = (0L..10L).map { today.plusDays(it - 2) }

    private fun from(vararg started: String) = RevisionDates.effectiveFrom(today, days, started.map(LocalDate::parse))

    @Test
    fun `bez zapocetih dana je danas`() = assertEquals(today, from())

    @Test
    fun `prosli dani se ne uzimaju`() {
        assertEquals(today, from("2026-11-30"))
    }

    @Test
    fun `sesija u toku danas pomera na sutra`() = assertEquals(today.plusDays(1), from("2026-12-01"))

    @Test
    fun `iza poslednjeg zapocetog dana u buducnosti`() =
        assertEquals(LocalDate.parse("2026-12-06"), from("2026-12-03", "2026-12-05"))

    @Test
    fun `dan bez reda plana se preskace`() {
        val gap = days.filter { it != today.plusDays(1) }
        assertEquals(today.plusDays(2), RevisionDates.effectiveFrom(today, gap, listOf(today)))
    }

    @Test
    fun `nema dana za zamenu`() {
        assertNull(RevisionDates.effectiveFrom(today, days, listOf(days.last())))
        assertNull(RevisionDates.effectiveFrom(today, emptyList(), emptyList()))
    }

    @Test
    fun `predlog vazi dok pocetak nije u proslosti i nista nije zapoceto`() {
        val from = LocalDate.parse("2026-12-03")
        assertTrue(RevisionDates.stillValid(from, today, emptyList()))
        assertTrue(RevisionDates.stillValid(from, from, listOf(LocalDate.parse("2026-12-02"))))
        assertFalse(RevisionDates.stillValid(from, today, listOf(from)))
        assertFalse(RevisionDates.stillValid(from, today, listOf(from.plusDays(4))))
        assertFalse(RevisionDates.stillValid(from, from.plusDays(1), emptyList()))
    }
}
