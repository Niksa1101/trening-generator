package dev.trening.app.feature.wizard

import dev.trening.engine.model.Goal
import dev.trening.engine.periodization.Priorities

/** Prioriteti u wizardu: predlog iz engine-a (T027) i izmena proporcija koja uvek daje zbir 100 (PRD F13.2). */
object WizardPriorities {
    private const val MAX_PERCENT = Priorities.TOTAL

    /** Predlog iz odgovora; bez odgovora = svi 0 (34 / 33 / 33). */
    fun suggested(goals: GoalsAnswers): Map<Goal, Int> = Priorities.fromAnswers(goals.answers, goals.mostImportant)

    /**
     * `true` kad izbor najvaznijeg cilja menja predlog: sve ocene su 0 ili izjednacene ocene daju razlicit
     * zaokruzen predlog zavisno od izbora. Tada wizard postavlja to pitanje, inace ne.
     */
    fun needsMostImportant(goals: GoalsAnswers): Boolean {
        if (!goals.allAnswered) return false
        if (goals.allZero) return true
        val byChoice = Goal.entries.map { Priorities.fromAnswers(goals.answers, it) }.toSet()
        return byChoice.size > 1
    }

    /**
     * Postavlja [goal] na [value] (0-100), a ostala dva cilja dele ostatak do 100 srazmerno trenutnim
     * vrednostima, largest-remainder (isti ostaci: veca trenutna vrednost, pa redosled `Goal`). Zbir je uvek 100,
     * a izmenjena vrednost ostaje tacno ono sto je korisnik izabrao.
     */
    fun edit(
        current: Map<Goal, Int>,
        goal: Goal,
        value: Int,
    ): Map<Goal, Int> {
        val chosen = value.coerceIn(0, MAX_PERCENT)
        val others = Goal.entries.filter { it != goal }
        val remaining = MAX_PERCENT - chosen
        val weights = others.associateWith { current[it] ?: 0 }
        val weightSum = weights.values.sum()
        val shares: Map<Goal, Int>
        val remainders: Map<Goal, Int>
        if (weightSum == 0) {
            val each = remaining / others.size
            shares = others.associateWith { each }
            remainders = others.associateWith { 0 }
        } else {
            shares = weights.mapValues { (_, weight) -> remaining * weight / weightSum }
            remainders = weights.mapValues { (_, weight) -> remaining * weight % weightSum }
        }
        val leftover = remaining - shares.values.sum()
        val winners =
            others
                .sortedWith(
                    compareByDescending<Goal> { remainders.getValue(it) }
                        .thenByDescending { weights.getValue(it) }
                        .thenBy { it.ordinal },
                ).take(leftover)
                .toSet()
        return Goal.entries.associateWith { entry ->
            if (entry == goal) chosen else shares.getValue(entry) + if (entry in winners) 1 else 0
        }
    }

    /** Ciljevi od najveceg procenta ka manjem; isti procenat ide redom ocena, pa redosledom `Goal`. */
    fun ranked(
        priorities: Map<Goal, Int>,
        goals: GoalsAnswers,
    ): List<Pair<Goal, Int>> =
        Goal.entries
            .sortedWith(
                compareByDescending<Goal> { priorities[it] ?: 0 }
                    .thenByDescending { goals.answers[it] ?: 0 }
                    .thenBy { it.ordinal },
            ).map { it to (priorities[it] ?: 0) }
}
