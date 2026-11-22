package dev.trening.app.feature.revision

import dev.trening.app.format.ReasonText
import dev.trening.data.revision.DayDiff
import dev.trening.data.revision.RevisionDiff
import dev.trening.engine.model.ReasonCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RevisionTextTest {
    private val diff = RevisionTestSupport.diff

    @Test
    fun `naslov nabraja izmenjene i uklonjene dane`() {
        assertEquals("Od sre 2. dec: 6 dana se menja, 1 dan se uklanja", RevisionText.headline(diff))
    }

    @Test
    fun `serije porodice kraj i dani`() {
        assertEquals("Serija ukupno: 214 → 190", RevisionText.sets(diff))
        assertEquals("Zgibovi: 36 → 30", RevisionText.family(diff.families[0]))
        assertEquals("Kraj ciklusa: 24. jan → 31. jan", RevisionText.end(diff))
        assertEquals("sre 2. dec · Teški dan: 24 → 20 serija", RevisionText.day(diff.days[0]))
        assertEquals("sre 9. dec · Dan za uklanjanje: dan se uklanja", RevisionText.day(diff.days[5]))
    }

    @Test
    fun `dodat dan i broj dana posle ogranicenja`() {
        val added = DayDiff("2026-12-03", null, "Novi", 0, 4)
        assertEquals("čet 3. dec · Novi: novi dan, 4 serije", RevisionText.day(added))
        assertEquals("i još 2 dana", RevisionText.moreDays(diff))
        assertNull(RevisionText.moreDays(diff.copy(days = diff.days.take(4))))
    }

    @Test
    fun `bez razlike i bez promene kraja`() {
        val same = diff.copy(daysChanged = 0, daysRemoved = 0, endAfter = diff.endBefore, days = emptyList())
        assertEquals("Od sre 2. dec: plan dana ostaje isti", RevisionText.headline(same))
        assertNull(RevisionText.end(same))
    }

    @Test
    fun `razlog koristi argumente koje je predlagac upisao`() {
        val text = RevisionText.reason(RevisionTestSupport.preview(diff = RevisionDiff.parse(diff.toJson())))
        assertEquals(ReasonText.of(ReasonCode.PLANNED_DELOAD, diff.reasonArgs), text)
    }
}
