package dev.trening.app.feature.revision

import dev.trening.app.format.DateFormat
import dev.trening.app.format.DateStyle
import dev.trening.app.format.ReasonText
import dev.trening.app.format.plural
import dev.trening.data.revision.DayDiff
import dev.trening.data.revision.FamilyDiff
import dev.trening.data.revision.RevisionDiff
import dev.trening.data.revision.RevisionPreview
import dev.trening.engine.model.ExerciseFamily
import java.time.LocalDate

/**
 * Srpski tekst "pre → posle" za list "Potvrdi promenu" (T059). Sve se čita iz upisanog sažetka razlike
 * ([RevisionDiff]); ništa se ne računa iz plana, a bez zdravstvenih vrednosti.
 */
internal object RevisionText {
    /** Najviše koliko izmenjenih dana se nabraja; ostali se sabiraju ("i još 5 dana"). */
    const val MAX_DAY_LINES = 4

    /** Razlog iz koda i argumenata koje je predlagač upisao (T036 `ReasonText`). */
    fun reason(preview: RevisionPreview): String = ReasonText.of(preview.reason, preview.diff?.reasonArgs.orEmpty())

    /** "Od sre 2. dec: 12 dana se menja, 2 dana se uklanja". */
    fun headline(diff: RevisionDiff): String {
        val parts =
            listOfNotNull(
                days(diff.daysChanged, "se menja")?.takeIf { diff.daysChanged > 0 },
                days(diff.daysAdded, "se dodaje")?.takeIf { diff.daysAdded > 0 },
                days(diff.daysRemoved, "se uklanja")?.takeIf { diff.daysRemoved > 0 },
            )
        val from = DateFormat.format(LocalDate.parse(diff.from), DateStyle.SHORT)
        return if (parts.isEmpty()) "Od $from: plan dana ostaje isti" else "Od $from: ${parts.joinToString(", ")}"
    }

    private fun days(
        count: Int,
        verb: String,
    ): String? = "$count ${plural(count, "dan", "dana", "dana")} $verb"

    /** "Serija ukupno: 214 → 190". */
    fun sets(diff: RevisionDiff): String = "Serija ukupno: ${diff.setsBefore} → ${diff.setsAfter}"

    fun family(line: FamilyDiff): String = "${family(line.family)}: ${line.before} → ${line.after}"

    /** "sre 2. dec · Teški dan: 24 → 20 serija". */
    fun day(line: DayDiff): String {
        val date = DateFormat.format(LocalDate.parse(line.date), DateStyle.SHORT)
        val title = line.titleAfter ?: line.titleBefore.orEmpty()
        return when {
            line.titleBefore == null -> "$date · $title: novi dan, ${line.setsAfter} ${series(line.setsAfter)}"
            line.titleAfter == null -> "$date · $title: dan se uklanja"
            else -> "$date · $title: ${line.setsBefore} → ${line.setsAfter} ${series(line.setsAfter)}"
        }
    }

    /** Dani posle [MAX_DAY_LINES], npr. "i još 5 dana"; `null` kad ih nema. */
    fun moreDays(diff: RevisionDiff): String? {
        val rest = diff.days.size - MAX_DAY_LINES
        return if (rest > 0) "i još $rest ${plural(rest, "dan", "dana", "dana")}" else null
    }

    /** "Kraj ciklusa: 24. jan → 31. jan"; `null` kad se kraj ne menja. */
    fun end(diff: RevisionDiff): String? {
        val before = diff.endBefore
        val after = diff.endAfter
        if (before == null || after == null || before == after) return null
        val style = DateStyle.DAY_MONTH
        return "Kraj ciklusa: ${DateFormat.format(before, style)} → ${DateFormat.format(after, style)}"
    }

    private fun series(count: Int): String = plural(count, "serija", "serije", "serija")

    fun family(family: ExerciseFamily): String =
        when (family) {
            ExerciseFamily.ZGIB -> "Zgibovi"
            ExerciseFamily.AUSTRALIJSKI -> "Australijski zgibovi"
            ExerciseFamily.PROPADANJE -> "Propadanja"
            ExerciseFamily.SKLEK -> "Sklekovi"
            ExerciseFamily.P_PREVEZBA -> "Prevežbe"
            ExerciseFamily.BURPI -> "Burpi"
            ExerciseFamily.NOGE -> "Noge"
            ExerciseFamily.ABS -> "ABS"
            ExerciseFamily.HIIT -> "HIIT"
            ExerciseFamily.TEKST -> "Napomene"
            ExerciseFamily.AKCESORIJA -> "Dodatne vežbe"
        }
}
