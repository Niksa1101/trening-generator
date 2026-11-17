package dev.trening.engine.periodization

import dev.trening.engine.model.EngineException
import dev.trening.engine.model.Goal
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** Prioriteti ciljeva (PRD F13.2): 0-4 odgovori -> procenti sa zbirom 100 (D151-engine). */
object Priorities {
    const val ANSWER_MIN = 0
    const val ANSWER_MAX = 4
    const val TOTAL = 100

    /** Raspodela bez preferencije: 34 / 33 / 33, 34 ide najvaznijem cilju. */
    private const val NEUTRAL_TOP = 34
    private const val NEUTRAL_REST = 33

    /**
     * Normalizuje odgovore 0-4 (nedostajuci cilj = 0) u celobrojne procente, largest-remainder.
     * Jednaki ostaci: veci odgovor, zatim `mostImportant`, zatim redosled `Goal`. Svi odgovori 0: 34 / 33 / 33
     * i 34 dobija `mostImportant` (bez njega prvi cilj po redosledu `Goal`).
     */
    fun fromAnswers(
        answers: Map<Goal, Int>,
        mostImportant: Goal? = null,
    ): Map<Goal, Int> {
        val values = Goal.entries.associateWith { answers[it] ?: 0 }
        values.forEach { (goal, answer) ->
            if (answer !in ANSWER_MIN..ANSWER_MAX) {
                throw EngineException("invalid_priority_answer", "Odgovor za ${goal.code} mora biti 0-4: $answer")
            }
        }
        val sum = values.values.sum()
        if (sum == 0) {
            val top = mostImportant ?: Goal.entries.first()
            return Goal.entries.associateWith { if (it == top) NEUTRAL_TOP else NEUTRAL_REST }
        }
        val shares = values.mapValues { (_, answer) -> answer * TOTAL / sum }
        val remainders = values.mapValues { (_, answer) -> answer * TOTAL % sum }
        val leftover = TOTAL - shares.values.sum()
        val winners =
            Goal.entries
                .sortedWith(
                    compareByDescending<Goal> { remainders.getValue(it) }
                        .thenByDescending { values.getValue(it) }
                        .thenBy { if (it == mostImportant) 0 else 1 }
                        .thenBy { it.ordinal },
                ).take(leftover)
                .toSet()
        return Goal.entries.associateWith { shares.getValue(it) + if (it in winners) 1 else 0 }
    }

    /** Proverava proporcije koje je korisnik izmenio (celi procenti 0-100, zbir 100); vraca sve ciljeve u redosledu `Goal`. */
    fun validate(priorities: Map<Goal, Int>): Map<Goal, Int> {
        val full = Goal.entries.associateWith { priorities[it] ?: 0 }
        if (full.values.any { it !in 0..TOTAL }) {
            throw EngineException("invalid_priorities", "Prioritet mora biti 0-100: $priorities")
        }
        if (full.values.sum() != TOTAL) {
            throw EngineException("invalid_priorities", "Zbir prioriteta mora biti $TOTAL: $priorities")
        }
        return full
    }

    /** Podrazumevani pocetak (PRD 3.1): prvi ponedeljak posle `on` (ako je `on` ponedeljak, sledeci). */
    fun defaultStartDate(on: LocalDate): LocalDate = on.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
}
