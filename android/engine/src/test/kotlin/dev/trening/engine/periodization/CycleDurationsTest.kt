package dev.trening.engine.periodization

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CycleDurationsTest {
    @Test
    fun `PRD F14-2 tri bloka od 6 plus po 1 prelazna plus 4 test nedelje je 25`() {
        assertEquals(25, CycleDurations.totalWeeks(listOf(6, 6, 6), transitionWeeks = 1))
    }

    @Test
    fun `PRD F14-2 sa po 2 prelazne nedelje je 28`() {
        assertEquals(28, CycleDurations.totalWeeks(listOf(6, 6, 6), transitionWeeks = 2))
    }

    @Test
    fun `lakat deload je dodatna nedelja posle svake 3 razvojne osim na kraju`() {
        assertEquals(1, CycleDurations.elbowDeloadWeeks(6, 3))
        assertEquals(2, CycleDurations.elbowDeloadWeeks(7, 3))
        assertEquals(0, CycleDurations.elbowDeloadWeeks(3, 3))
        assertEquals(1, CycleDurations.elbowDeloadWeeks(4, 3))
        assertEquals(0, CycleDurations.elbowDeloadWeeks(6, 0))
        assertEquals(0, CycleDurations.elbowDeloadWeeks(0, 3))
        assertEquals(
            CycleDurations.totalWeeks(listOf(6), 1) + 1,
            CycleDurations.totalWeeks(listOf(6), 1, elbowAfter = 3),
        )
    }

    @Test
    fun `ciklus je razvoj plus lakat deload plus prelaz plus retest`() {
        assertEquals(10, CycleDurations.cycleWeeks(6, 2, 1))
        assertEquals(1, CycleDurations.totalWeeks(emptyList()))
    }
}
