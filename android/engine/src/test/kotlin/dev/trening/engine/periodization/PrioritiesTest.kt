package dev.trening.engine.periodization

import dev.trening.engine.model.EngineException
import dev.trening.engine.model.Goal
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDate

class PrioritiesTest {
    private fun answers(
        max: Int,
        izdr: Int,
        izgled: Int,
    ) = mapOf(Goal.MAX to max, Goal.IZDRZLJIVOST to izdr, Goal.IZGLED to izgled)

    private fun result(
        max: Int,
        izdr: Int,
        izgled: Int,
    ) = mapOf(Goal.MAX to max, Goal.IZDRZLJIVOST to izdr, Goal.IZGLED to izgled)

    @Test
    fun `tacni odnosi daju celobrojne procente`() {
        assertEquals(result(50, 50, 0), Priorities.fromAnswers(answers(2, 2, 0)))
        assertEquals(result(100, 0, 0), Priorities.fromAnswers(answers(4, 0, 0)))
        assertEquals(result(50, 25, 25), Priorities.fromAnswers(answers(4, 2, 2)))
    }

    @Test
    fun `largest remainder deli ostatak`() {
        assertEquals(result(50, 33, 17), Priorities.fromAnswers(answers(3, 2, 1)))
        assertEquals(result(45, 33, 22), Priorities.fromAnswers(answers(4, 3, 2)))
        listOf(answers(3, 2, 1), answers(4, 3, 2), answers(1, 1, 1)).forEach {
            assertEquals(100, Priorities.fromAnswers(it).values.sum())
        }
    }

    @Test
    fun `jednak ostatak odlucuje veci odgovor pa najvazniji pa redosled`() {
        // 1, 3, 4 od 8: ostaci 4, 4, 0; deljenje 100 daje 12 + 37 + 50 = 99, jedan poen ide odgovoru 3
        assertEquals(result(12, 38, 50), Priorities.fromAnswers(answers(1, 3, 4)))
        // sve jednako: poen ide najvaznijem, bez njega prvom cilju po redosledu
        assertEquals(result(34, 33, 33), Priorities.fromAnswers(answers(1, 1, 1)))
        assertEquals(result(33, 33, 34), Priorities.fromAnswers(answers(1, 1, 1), Goal.IZGLED))
        assertEquals(result(33, 34, 33), Priorities.fromAnswers(answers(2, 2, 2), Goal.IZDRZLJIVOST))
    }

    @Test
    fun `svi odgovori nula daju 34-33-33 i najvazniji dobija 34`() {
        assertEquals(result(34, 33, 33), Priorities.fromAnswers(answers(0, 0, 0)))
        assertEquals(result(33, 34, 33), Priorities.fromAnswers(answers(0, 0, 0), Goal.IZDRZLJIVOST))
        assertEquals(result(33, 33, 34), Priorities.fromAnswers(emptyMap(), Goal.IZGLED))
    }

    @Test
    fun `odgovor van 0-4 je greska`() {
        assertThrows<EngineException> { Priorities.fromAnswers(answers(5, 0, 0)) }.also {
            assertEquals("invalid_priority_answer", it.code)
        }
        assertThrows<EngineException> { Priorities.fromAnswers(answers(0, -1, 0)) }
    }

    @Test
    fun `korisnicka izmena proporcija se proverava`() {
        assertEquals(result(70, 30, 0), Priorities.validate(mapOf(Goal.MAX to 70, Goal.IZDRZLJIVOST to 30)))
        assertEquals(
            "invalid_priorities",
            assertThrows<EngineException> { Priorities.validate(result(50, 30, 19)) }.code,
        )
        assertThrows<EngineException> { Priorities.validate(result(101, 0, -1)) }
        assertThrows<EngineException> { Priorities.validate(result(40, 40, 40)) }
    }

    @Test
    fun `podrazumevani pocetak je sledeci ponedeljak`() {
        assertEquals(LocalDate.of(2026, 11, 23), Priorities.defaultStartDate(LocalDate.of(2026, 11, 17)))
        assertEquals(LocalDate.of(2026, 11, 23), Priorities.defaultStartDate(LocalDate.of(2026, 11, 16)))
        assertEquals(LocalDate.of(2026, 11, 23), Priorities.defaultStartDate(LocalDate.of(2026, 11, 22)))
    }
}
