package dev.trening.engine.readiness

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PostWorkoutToleranceTest {
    @Test
    fun `an easy session with data is confirmed as tolerated`() {
        val facts = PostWorkoutFacts(sessionRpe = 7, painAfter = 1, painBefore = 1, rirDeficit = 0)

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
                PostWorkoutFacts(sessionRpe = 6, painAfter = 3, painBefore = 1),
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
    fun `missing data is neither poor nor confirmed`() {
        val none = PostWorkoutFacts()

        assertFalse(none.hasEvidence)
        assertTrue(none.toleratedWell)
        assertFalse(none.confirmedTolerated)
        assertTrue(PostWorkoutFacts(painAfter = 0).hasEvidence)
        assertFalse(PostWorkoutFacts(painAfter = 0).confirmedTolerated)
    }
}
