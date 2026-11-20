package dev.trening.app.format

import dev.trening.engine.elbow.PhaseProposal
import dev.trening.engine.elbow.WorstTraining
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.DescendingMeta
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.PeakMeta
import dev.trening.engine.model.PeakSource
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.PyramidKind
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.model.metaOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class TrainingMaxFormulaTest {
    private val forbidden = "% stvarnog maksimuma"

    @Test
    fun `formula sa TM bazom kaze TM`() {
        assertEquals("⌈60% × TM Z 45⌉ = 27", formulaText(0.6, TestCode.Z, 45, 27, trainingMax = true))
        assertEquals("⌈60% × Z 45⌉ = 27", formulaText(0.6, TestCode.Z, 45, 27))
        assertEquals(listOf("⌈60% × TM Z 45⌉ = 27"), Formula.lines(block(), item(), trainingMax = true))
    }

    @Test
    fun `TM formule nikad ne kazu procenat stvarnog maksimuma`() {
        val desc = DescendingMeta(pTop = 0.5, pBottom = 0.3, stepPct = 0.05, stepReps = 2, capReps = 20)
        val peak =
            PeakMeta(value = 5, source = PeakSource.SUM_PCT, target = 30.0, repeatPeak = true, shape = PyramidKind.PUNA)
        val formulas = mapOf("0" to listOf(setFormula(TestCode.Z, 45, 0.6), setFormula(TestCode.Z, 45, 0.5)))
        val lines =
            listOf(
                Formula.lines(block(), item(), trainingMax = true),
                Formula.lines(block(), item(pct = 0.75, plannedPct = 0.8), trainingMax = true),
                Formula.lines(block(sets = 2), item(pct = 1.0, plannedPct = 1.0, note = "MAX"), trainingMax = true),
                Formula.lines(
                    block(kind = BlockKind.SILAZNE, meta = metaOf(MetaKeys.DESCENDING to json(desc))),
                    item(reps = null, scheme = listOf(20, 18, 16)),
                    trainingMax = true,
                ),
                Formula.lines(
                    block(kind = BlockKind.PIRAMIDA_PUNA, meta = metaOf(MetaKeys.PEAK to json(peak))),
                    item(reps = null, scheme = listOf(1, 2, 3)),
                    trainingMax = true,
                ),
                Formula.lines(
                    block(kind = BlockKind.TOP_BACKOFF, meta = metaOf(MetaKeys.SET_FORMULAS to json(formulas))),
                    item(reps = null, scheme = listOf(27, 22)),
                    trainingMax = true,
                ),
            ).flatten()
        assertTrue(lines.isNotEmpty())
        for (line in lines) assertFalse(forbidden in line, line)
        assertTrue(lines.filter { "×" in it && "⌈" in it }.all { "TM " in it }, lines.toString())
        assertFalse(forbidden in Formula.TRAINING_MAX_NOTE)
        assertTrue("TM" in Formula.TRAINING_MAX_NOTE)
    }

    @Test
    fun `obrazlozenje predloga faze lakta iz strukturiranih polja`() {
        val proposal =
            PhaseProposal(
                kind = PhaseKind.L,
                from = "L1",
                to = "L2",
                decision = PhaseDecisionKind.NAPRED,
                evidence = listOf("a", "b"),
                worst = WorstTraining("d1", "2026-11-09", during = 2, nextDay = 1),
                windowStart = "2026-10-26",
                trainings = 3,
            )
        assertEquals(
            "L faza, napred: L1 → L2. Najgori trening 9. 11. 2026.: tokom 2/10, sutradan 1/10 " +
                "(≤ 3/10 tokom i isto ili bolje sutradan). Prozor od 26. 10. 2026. (21 dana, 3 treninga sa unosom bola).",
            PhaseProposalText.reason(proposal, LocalDate.of(2026, 11, 16)),
        )
        val back =
            proposal.copy(
                kind = PhaseKind.P,
                from = "P0",
                to = "P0",
                decision = PhaseDecisionKind.NAZAD,
                worst = WorstTraining("d2", "2026-11-10", during = 7),
                trainings = 1,
            )
        val text = PhaseProposalText.reason(back, LocalDate.of(2026, 11, 16))
        assertTrue(text.startsWith("P faza, nazad: ostaje P0 (najniža faza)."), text)
        assertTrue("tokom 7/10 (bol preko 5/10)" in text && "1 trening sa" in text, text)
        val repeat =
            proposal.copy(
                decision = PhaseDecisionKind.PONOVI,
                to = "L1",
                worst = WorstTraining("d3", "2026-11-10", during = 4),
            )
        assertTrue("ponovi L1" in PhaseProposalText.reason(repeat, LocalDate.of(2026, 11, 16)))
    }

    @Test
    fun `nazivi faza i statusa testova`() {
        assertEquals("L2 (Volumen)", PhaseProposalText.phaseName("L2"))
        assertEquals("P1 (izometrija pod uglom)", PhaseProposalText.phaseName(DipsPhase.P1.code))
        assertEquals("X9", PhaseProposalText.phaseName("X9"))
        assertEquals("odložen", TestStatusText.status(TestResultStatus.DEFERRED))
        assertEquals("nova referenca", TestStatusText.comparability(TestComparability.NEW_REFERENCE))
    }
}
