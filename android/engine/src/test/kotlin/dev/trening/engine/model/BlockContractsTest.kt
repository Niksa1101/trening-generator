package dev.trening.engine.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class BlockContractsTest {
    private val query = PctQuery(BlockKind.RAVNE, ExerciseCode.ZGIB, Pattern.VUCA, TestCode.Z, 0.7)
    private val volume = VolumeQuery(BlockKind.RAVNE, listOf(Pattern.VUCA), listOf(ExerciseCode.ZGIB))
    private val draft =
        DraftItem(
            exercise = ExerciseCode.ZGIB,
            base = TestCode.Z,
            plannedPct = 0.7,
            pct = 0.7,
            max = false,
            fixedReps = null,
            durationSec = null,
            perLeg = false,
            schemeFactor = 1.0,
            substitutedFrom = null,
            note = null,
        )

    @Test
    fun `IDENTITY_MODIFIERS ne menja nista`() {
        val m = IDENTITY_MODIFIERS
        assertEquals(0.7, m.capPct(query))
        assertEquals(5, m.sets(5, volume))
        assertEquals(12.5, m.peak(12.5, volume))
        assertEquals(1.0, m.restFactor(volume))
        assertSame(draft, m.substitute(draft, SubstituteQuery(BlockKind.RAVNE)))
    }

    @Test
    fun `PartialModifiers resolve - zadati hook-ovi preko identiteta`() {
        assertEquals(0.7, PartialModifiers.NONE.resolve().capPct(query))
        val partial =
            PartialModifiers(
                capPct = { minOf(it.pct, 0.5) },
                sets = { n, _ -> n - 1 },
                peak = { p, _ -> p * 2 },
                restFactor = { 1.5 },
                substitute = { item, _ -> item.copy(exercise = ExerciseCode.AUSTRALIJSKI_ZGIB) },
            )
        val m = partial.resolve()
        assertEquals(0.5, m.capPct(query))
        assertEquals(4, m.sets(5, volume))
        assertEquals(25.0, m.peak(12.5, volume))
        assertEquals(1.5, m.restFactor(volume))
        assertEquals(ExerciseCode.AUSTRALIJSKI_ZGIB, m.substitute(draft, SubstituteQuery(BlockKind.RAVNE)).exercise)
        // Samo plafon zadat: ostali su identitet.
        val onlyCap = PartialModifiers(capPct = { 0.1 }).resolve()
        assertEquals(0.1, onlyCap.capPct(query))
        assertEquals(5, onlyCap.sets(5, volume))
    }

    @Test
    fun `ExpandContext podrazumevane vrednosti`() {
        val ctx = ExpandContext()
        assertNull(ctx.template)
        assertNull(ctx.position)
        assertSame(PartialModifiers.NONE, ctx.modifiers)
        assertEquals(TemplateId.BEAST, ExpandContext(template = TemplateId.BEAST, position = 2).template)
    }

    @Test
    fun `EngineException nosi kod i poruku`() {
        val e = EngineException("invalid_date", "Nepostojeci datum")
        assertEquals("invalid_date", e.code)
        assertEquals("Nepostojeci datum", e.message)
    }

    @Test
    fun `podrazumevane faze i fiksne stavke kao u TS`() {
        assertEquals(ElbowPhases(ElbowPhase.L0, DipsPhase.P0), DEFAULT_START_PHASES)
        assertEquals("Rehab podlaktice", DEFAULT_FIXED_ITEMS.rehabText)
        assertEquals("Prehab ramena", DEFAULT_FIXED_ITEMS.prehabText)
    }
}
