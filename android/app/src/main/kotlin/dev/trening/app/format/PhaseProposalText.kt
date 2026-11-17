package dev.trening.app.format

import dev.trening.engine.elbow.PainRule
import dev.trening.engine.elbow.PhaseProposal
import dev.trening.engine.elbow.WorstTraining
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestResultStatus
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// Obrazlozenje predloga faze lakta (F7.8) i nazivi statusa testova. `PhaseProposal` nema tekst (D143): gradi se ovde,
// istim recima kao TS `reason`.

object PhaseProposalText {
    /** "16. 11. 2026." (kao TS `fmt`). */
    private fun day(iso: String): String {
        val d = LocalDate.parse(iso)
        return "${d.dayOfMonth}. ${d.monthValue}. ${d.year}."
    }

    private fun scores(worst: WorstTraining): String =
        listOfNotNull(
            worst.during?.let { "tokom $it/10" },
            worst.nextDay?.let { "sutradan $it/10" },
        ).joinToString(", ")

    private fun why(
        decision: PhaseDecisionKind,
        worst: WorstTraining,
    ): String {
        val during = worst.during
        val next = worst.nextDay
        return when (decision) {
            PhaseDecisionKind.NAZAD ->
                if ((during ?: 0) > PainRule.REPEAT_MAX || (next ?: 0) > PainRule.REPEAT_MAX) {
                    "bol preko 5/10"
                } else {
                    "sutradan znatno gore (ne prolazi do podne)"
                }
            PhaseDecisionKind.PONOVI ->
                if ((during ?: next ?: 0) > PainRule.OK_MAX || (next ?: 0) > PainRule.OK_MAX) {
                    "bol 4–5/10"
                } else {
                    "sutradan malo gore, prolazi do podne"
                }
            else -> "≤ 3/10 tokom i isto ili bolje sutradan"
        }
    }

    /** Obrazlozenje predloga; `today` je dan procene (ulaz, bez sata). */
    fun reason(
        proposal: PhaseProposal,
        today: LocalDate,
    ): String {
        val label = if (proposal.kind == PhaseKind.L) "L faza" else "P faza"
        val move =
            when (proposal.decision) {
                PhaseDecisionKind.NAPRED -> "napred: ${proposal.from} → ${proposal.to}"
                PhaseDecisionKind.PONOVI -> "ponovi ${proposal.from}"
                else ->
                    if (proposal.to == proposal.from) {
                        "nazad: ostaje ${proposal.from} (najniža faza)"
                    } else {
                        "nazad: ${proposal.from} → ${proposal.to}"
                    }
            }
        val days = ChronoUnit.DAYS.between(LocalDate.parse(proposal.windowStart), today)
        val trainings = "${proposal.trainings} ${if (proposal.trainings == 1) "trening" else "treninga"}"
        return "$label, $move. Najgori trening ${day(proposal.worst.date)}: ${scores(proposal.worst)} " +
            "(${why(proposal.decision, proposal.worst)}). " +
            "Prozor od ${day(proposal.windowStart)} ($days dana, $trainings sa unosom bola)."
    }

    /** Opis faze: "L2" -> "L2 (Volumen)" / "P1 (izometrija pod uglom)". */
    fun phaseName(code: String): String {
        val title =
            ElbowPhase.entries.firstOrNull { it.code == code }?.let { ElbowPhaseText.elbow(it).title }
                ?: DipsPhase.entries.firstOrNull { it.code == code }?.let { ElbowPhaseText.dips(it).title }
        return if (title == null) code else "$code ($title)"
    }
}

/** Nazivi statusa i uporedivosti testova (PRD F18.2, F19.1). */
object TestStatusText {
    fun status(status: TestResultStatus): String =
        when (status) {
            TestResultStatus.OBSERVED -> "urađen"
            TestResultStatus.DEFERRED -> "odložen"
            TestResultStatus.NOT_TESTED -> "ne testira se"
            TestResultStatus.ABORTED -> "prekinut"
        }

    fun comparability(value: TestComparability): String =
        when (value) {
            TestComparability.COMPARABLE -> "uporediv sa prošlim"
            TestComparability.NOT_COMPARABLE -> "nije uporediv sa prošlim"
            TestComparability.NEW_REFERENCE -> "nova referenca"
            TestComparability.UNKNOWN -> "uporedivost nepoznata"
        }
}
