package dev.trening.engine.readiness

import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.PainLocation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PostWorkoutToleranceTest {
    @Test
    fun `an easy session with data is confirmed as tolerated`() {
        val facts = PostWorkoutFacts(sessionRpe = 7, painAfter = 1, painRise = 0, rirDeficit = 0)

        assertTrue(facts.toleratedWell)
        assertTrue(facts.confirmedTolerated)
        assertFalse(facts.worseRir)
    }

    @Test
    fun `each strong signal alone makes the session poorly tolerated`() {
        val poor =
            listOf(
                PostWorkoutFacts(sessionRpe = PostWorkoutThresholds.POOR_RPE),
                PostWorkoutFacts(sessionRpe = 6, painAfter = PostWorkoutThresholds.POOR_PAIN),
                PostWorkoutFacts(sessionRpe = 6, painAfter = 3, painRise = 2),
                PostWorkoutFacts(sessionRpe = 6, techniqueLost = true),
                PostWorkoutFacts(sessionRpe = 6, rirDeficit = PostWorkoutThresholds.POOR_RIR_DEFICIT),
                PostWorkoutFacts(sessionRpe = 6, skippedForBody = true),
            )

        assertTrue(poor.none { it.toleratedWell })
        assertTrue(poor.none { it.confirmedTolerated })
    }

    @Test
    fun `one point below the target RIR is a worse RIR but not yet a poor session`() {
        val facts = PostWorkoutFacts(sessionRpe = 8, rirDeficit = 1)

        assertTrue(facts.worseRir)
        assertTrue(facts.toleratedWell)
    }

    @Test
    fun `pain rise compares only the same region and location`() {
        val shoulder = PainKey(BodyRegion.SHOULDER, PainLocation.OPSTE)
        val outerElbow = PainKey(BodyRegion.ELBOW, PainLocation.SPOLJA)
        val innerElbow = PainKey(BodyRegion.ELBOW, PainLocation.UNUTRA)
        val before = mapOf(shoulder to 4, outerElbow to 0)
        val after = mapOf(shoulder to 3, outerElbow to 3, innerElbow to 9)

        assertEquals(3, largestPainRise(before, after))
        assertNull(largestPainRise(mapOf(outerElbow to 0), mapOf(innerElbow to 9)))
        assertNull(largestPainRise(emptyMap(), after))
        assertTrue(PostWorkoutFacts(painRise = 3).hasEvidence)
    }

    @Test
    fun `missing data is neither poor nor confirmed`() {
        val none = PostWorkoutFacts()

        assertFalse(none.hasEvidence)
        assertTrue(none.toleratedWell)
        assertFalse(none.confirmedTolerated)
        assertTrue(PostWorkoutFacts(painAfter = 0).hasEvidence)
        assertFalse(PostWorkoutFacts(painAfter = 0).confirmedTolerated)
    }
}
