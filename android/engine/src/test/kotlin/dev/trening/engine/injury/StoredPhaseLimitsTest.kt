package dev.trening.engine.injury

import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.rules.RuleConfigs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate

class StoredPhaseLimitsTest {
    private val date = LocalDate.of(2026, 11, 17)

    /** Faktor pauze koji ostaje kad dan sacuvan u jednoj fazi proverava druga. */
    private fun restFactor(
        storedL: ElbowPhase,
        storedP: DipsPhase,
        currentL: ElbowPhase,
        currentP: DipsPhase,
    ): Double? =
        evaluateInjury(
            InjuryInput(
                region = BodyRegion.ELBOW,
                status = InjuryStatus.ACTIVE,
                elbowPhase = currentL,
                dipsPhase = currentP,
                cycleStart = date.minusDays(16),
            ),
            RuleConfigs.current,
            date,
        ).constraints
            .relativeToStoredPhases(storedL, storedP)
            .phaseCaps
            .restFactor

    @Test
    fun `L regression extends rest even when P3 factor hides it in the shared maximum`() {
        assertEquals(1.25, restFactor(ElbowPhase.L3, DipsPhase.P3, ElbowPhase.L2, DipsPhase.P3))
    }

    @Test
    fun `same phases leave no rest factor`() {
        for (l in ElbowPhase.entries) {
            for (p in DipsPhase.entries) {
                assertNull(restFactor(l, p, l, p), "$l/$p")
            }
        }
    }

    @Test
    fun `better elbow phase never extends rest`() {
        for (stored in ElbowPhase.entries) {
            for (current in ElbowPhase.entries.filter { it > stored }) {
                for (p in DipsPhase.entries) {
                    assertNull(restFactor(stored, p, current, p), "$stored->$current/$p")
                }
            }
        }
    }

    @Test
    fun `leaving P3 never extends rest`() {
        for (l in ElbowPhase.entries) {
            assertNull(restFactor(l, DipsPhase.P3, l, DipsPhase.P4), "$l")
        }
    }
}
