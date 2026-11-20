package dev.trening.app.format

import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.Side
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Port `web/tests/format/elbow-ui.test.ts`: forma bola, opis faza, istorija, tolerisani volumen. */
class ElbowAndHistoryFormatTest {
    private val day = "11111111-1111-4111-8111-111111111111"

    private fun cell(
        arm: Side,
        side: PainLocation,
    ) = PainCell(arm, side)

    @Test
    fun `forma bola pravi 4 unosa sa vezbom i beleskom`() {
        val scores =
            mapOf(
                cell(Side.LEVI, PainLocation.SPOLJA) to 2,
                cell(Side.LEVI, PainLocation.UNUTRA) to 0,
                cell(Side.DESNI, PainLocation.SPOLJA) to 5,
                cell(Side.DESNI, PainLocation.UNUTRA) to 1,
            )
        val payloads =
            PainForm.toPayloads(
                PainFormState(day, PainMoment.SUTRADAN, scores, "zgib", "  bolelo pri spuštanju "),
            )
        assertEquals(4, payloads.size)
        assertEquals(
            listOf(
                Triple(Side.LEVI, PainLocation.SPOLJA, 2),
                Triple(Side.LEVI, PainLocation.UNUTRA, 0),
                Triple(Side.DESNI, PainLocation.SPOLJA, 5),
                Triple(Side.DESNI, PainLocation.UNUTRA, 1),
            ),
            payloads.map { Triple(it.arm, it.side, it.score) },
        )
        assertTrue(
            payloads.all { it.exerciseCode == "zgib" && it.note == "bolelo pri spuštanju" && it.planDayId == day },
        )
    }

    @Test
    fun `prazna beleska i vezba su null, skor se ogranicava na 0-10`() {
        val scores =
            PainForm.emptyScores() +
                mapOf(
                    cell(Side.LEVI, PainLocation.SPOLJA) to 14,
                    cell(Side.DESNI, PainLocation.SPOLJA) to -3,
                )
        val payloads = PainForm.toPayloads(PainFormState(day, PainMoment.TOKOM, scores, "", "   "))
        assertEquals(10, payloads[0].score)
        assertEquals(null, payloads[0].exerciseCode)
        assertEquals(null, payloads[0].note)
        assertEquals(0, payloads[2].score)
    }

    @Test
    fun `clamp zaokruzuje i odbacuje NaN`() {
        assertEquals(4, PainForm.clamp(3.6))
        assertEquals(0, PainForm.clamp(Double.NaN))
        assertEquals(10, PainForm.clamp(99))
    }

    @Test
    fun `gori lakat je najveci skor, kod jednakih prvi po redu forme`() {
        val a =
            mapOf(
                cell(Side.LEVI, PainLocation.SPOLJA) to 3,
                cell(Side.LEVI, PainLocation.UNUTRA) to 3,
                cell(Side.DESNI, PainLocation.SPOLJA) to 1,
                cell(Side.DESNI, PainLocation.UNUTRA) to 6,
            )
        assertEquals(WorstPain(Side.DESNI, PainLocation.UNUTRA, 6), PainForm.worst(a))
        val b =
            mapOf(
                cell(Side.LEVI, PainLocation.SPOLJA) to 0,
                cell(Side.LEVI, PainLocation.UNUTRA) to 4,
                cell(Side.DESNI, PainLocation.SPOLJA) to 4,
                cell(Side.DESNI, PainLocation.UNUTRA) to 0,
            )
        assertEquals(WorstPain(Side.LEVI, PainLocation.UNUTRA, 4), PainForm.worst(b))
        assertEquals(WorstPain(Side.LEVI, PainLocation.SPOLJA, 0), PainForm.worst(PainForm.emptyScores()))
    }

    @Test
    fun `pocetno stanje iz postojecih unosa tog treninga i momenta`() {
        val logs =
            listOf(
                PainLogLike(day, PainMoment.TOKOM, Side.DESNI, PainLocation.UNUTRA, 4, "sklek", "x"),
                PainLogLike(day, PainMoment.SUTRADAN, Side.LEVI, PainLocation.SPOLJA, 7, null, null),
                PainLogLike("drugi", PainMoment.TOKOM, Side.LEVI, PainLocation.SPOLJA, 9, null, null),
            )
        val init = PainForm.initial(logs, day, PainMoment.TOKOM)
        assertTrue(init.existing)
        assertEquals(PainForm.emptyScores() + (cell(Side.DESNI, PainLocation.UNUTRA) to 4), init.scores)
        assertEquals("sklek", init.exerciseCode)
        assertEquals("x", init.note)
        val empty = PainForm.initial(emptyList(), day, PainMoment.TOKOM)
        assertEquals(PainFormInitial(PainForm.emptyScores(), null, "", false), empty)
    }

    @Test
    fun `ozbiljnost po Sistemu 13_4 i tekst promene faze`() {
        assertEquals(
            listOf(PainSeverity.NIZAK, PainSeverity.SREDNJI, PainSeverity.SREDNJI, PainSeverity.VISOK),
            listOf(3, 4, 5, 6).map(PainForm::severity),
        )
        assertEquals("L1 → L2", ElbowLabels.phaseChange("L1", "L2"))
        assertEquals("P0 (ponovo)", ElbowLabels.phaseChange("P0", "P0"))
    }

    @Test
    fun `L0 plafon vuce 60 posto, zabrane i EMOM najmanje 60s`() {
        val info = ElbowPhaseText.elbow(ElbowPhase.L0)
        val text = info.lines.joinToString(" ")
        assertEquals("Uvod", info.title)
        assertTrue("vuča 60%" in text)
        assertTrue("apsolutni zgib" in text)
        assertTrue("EMOM interval najmanje 60s" in text)
    }

    @Test
    fun `L4 plafon raste po nedelji u fazi`() {
        assertTrue("vuča 85%" in ElbowPhaseText.elbow(ElbowPhase.L4, 0).lines[1])
        assertTrue("vuča 100%" in ElbowPhaseText.elbow(ElbowPhase.L4, 3).lines[1])
    }

    @Test
    fun `P0 i P4`() {
        assertTrue("20–30s" in ElbowPhaseText.dips(DipsPhase.P0).lines[0])
        assertTrue("Plafon propadanja 70%" in ElbowPhaseText.dips(DipsPhase.P4, 1).lines.joinToString(" "))
        assertTrue("Propadanje se vraća u plan." in ElbowPhaseText.dips(DipsPhase.P4).lines)
    }

    @Test
    fun `istorija - predznak i procenat sa decimalnim zarezom`() {
        assertEquals("+3", History.signed(3))
        assertEquals("−2", History.signed(-2))
        assertEquals("0", History.signed(0))
        assertEquals("+12,5 %", History.pctChange(12.5))
        assertEquals("−4 %", History.pctChange(-4.0))
    }

    @Test
    fun `istorija - pre posle sa razlikom, bez retesta samo strelica`() {
        assertEquals("12 → 15 (+3, +25 %)", History.maxChange(MaxChange(12, 15, 3.0, 25.0)))
        assertEquals("12 → —", History.maxChange(MaxChange(12, null, null, null)))
        assertEquals("0 → 4 (+4)", History.maxChange(MaxChange(0, 4, 4.0, null)))
        assertEquals(MaxTrend.DOLE, History.trend(MaxChange(10, 9, -1.0, -10.0)))
        assertEquals(MaxTrend.NEPOZNATO, History.trend(MaxChange(10, null, null, null)))
        assertEquals(MaxTrend.ISTO, History.trend(MaxChange(10, 10, 0.0, 0.0)))
    }

    @Test
    fun `istorija - odradjene serije`() {
        assertEquals("412 / 520 serija (79,2 %)", History.setCompletion(412, 520, 79.2))
        assertEquals("Nema serija u planu", History.setCompletion(0, 0, null))
    }

    @Test
    fun `parseOptionalInt`() {
        assertEquals(ParsedInt.Empty, SettingsFormat.parseOptionalInt(""))
        assertEquals(ParsedInt.Value(12), SettingsFormat.parseOptionalInt(" 12 "))
        assertEquals(ParsedInt.Invalid, SettingsFormat.parseOptionalInt("1.5"))
        assertEquals(ParsedInt.Invalid, SettingsFormat.parseOptionalInt("-3"))
    }

    @Test
    fun `toleratedSummary`() {
        assertEquals("5 po seriji", SettingsFormat.toleratedSummary(5, null))
        assertEquals("5 po seriji · 170 ukupno po treningu", SettingsFormat.toleratedSummary(5, 170))
        assertEquals("—", SettingsFormat.toleratedSummary(null, null))
    }

    @Test
    fun `oznake za enum-e lakta pokrivaju sve vrednosti`() {
        assertFalse(PainMoment.entries.any { ElbowLabels.painMoment(it).isBlank() })
        assertFalse(Side.entries.any { ElbowLabels.side(it).isBlank() })
        assertFalse(PainLocation.entries.any { ElbowLabels.location(it).isBlank() })
    }
}
