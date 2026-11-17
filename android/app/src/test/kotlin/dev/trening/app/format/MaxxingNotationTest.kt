package dev.trening.app.format

import dev.trening.engine.bases.maxTable
import dev.trening.engine.blocks.expandBlock
import dev.trening.engine.blocks.expandBlocks
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.ExpandContext
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.descending
import dev.trening.engine.model.metaOf
import dev.trening.engine.model.with
import dev.trening.engine.templates.Templates
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Port `web/tests/format/maxxing-notation.test.ts` (D69-engine, D70-ui): TH/BH, penalty, EMOM po krugovima, piramida
 * 1-N-N-1, plafon silaznih. Blokovi su pravi izlaz engine-a za Zimski nedelje 6 i 7 (`expandBlocks` nad sablonom).
 */
class MaxxingNotationTest {
    private val maxes: MaxTable =
        maxTable(
            mapOf(
                TestCode.Z to 16,
                TestCode.Zs to 21,
                TestCode.N to 15,
                TestCode.P to 40,
                TestCode.Ps to 47,
                TestCode.S to 58,
                TestCode.B to 30,
                TestCode.A to 38,
                TestCode.AZ to 3,
            ),
        )

    private fun blocksOf(
        week: Int,
        day: Int,
    ): List<GeneratedBlock> {
        val templateDay =
            Templates
                .getTemplate(TemplateId.ZIMSKI)
                .first { it.index == week }
                .days
                .first { it.day == day }
        return expandBlocks(templateDay.blocks, maxes, ExpandContext(template = TemplateId.ZIMSKI))
    }

    private fun penaltyBlock(): GeneratedBlock {
        val spec =
            Templates
                .getTemplate(TemplateId.ZIMSKI)
                .first { it.index == 6 }
                .days
                .first { it.day == 4 }
                .blocks
                .first { it is BlockSpec.Penalty }
        return expandBlock(spec, maxes, ExpandContext(template = TemplateId.ZIMSKI))
    }

    // --- TH/BH

    private val thBh = blocksOf(6, 1).filter { it.kind == BlockKind.TH_BH }

    @Test
    fun `TH i BH doziranje i naslov`() {
        assertEquals(2, thBh.size)
        val (th, bh) = thBh
        assertEquals("3 × (4 + 5s TH + 3 + 5s TH + 2)", Notation.itemDose(th, th.items[0]))
        assertEquals("3 × (4 + 5s BH + 3 + 5s BH + 2)", Notation.itemDose(bh, bh.items[0]))
        assertEquals("Serije sa izdržajem (TH 5s)", Notation.blockTitle(th))
    }

    @Test
    fun `formula odozdo po delu i izdrzaj, napomena se ne ponavlja`() {
        val th = thBh[0]
        assertEquals(
            listOf(
                "Odozdo: ⌈10% × Z 16⌉ = 2, svaki deo +1",
                "Gore do 20% (korak 5%)",
                "Između delova 5s TH (gore); svi delovi su jedna serija",
            ),
            Formula.lines(th, th.items[0]),
        )
        assertEquals(null, Notation.itemNote(th.items[0], th))
        assertEquals("4 + 5s TH + 3 + 5s TH + 2", Notation.itemNote(th.items[0]))
    }

    @Test
    fun `lakat BH u TH bedz`() {
        val bh = thBh[1]
        val elbow = bh.copy(meta = bh.meta.with("elbowHoldFrom", JsonPrimitive("BH")))
        assertTrue("BH → TH, lakat" in Notation.blockHints(elbow))
    }

    // --- penalty

    @Test
    fun `penalty - glavna vezba silazno, kaznena serija kao poseban red`() {
        val pen = penaltyBlock()
        val (main, extra) = pen.items
        assertEquals(BlockKind.PENALTY, pen.kind)
        assertEquals("27 / 23 / 19 / 15", Notation.itemDose(pen, main))
        assertFalse(Notation.isPenaltyItem(pen, main))
        assertTrue(Notation.isPenaltyItem(pen, extra))
        assertEquals("${extra.reps}", Notation.itemDose(pen, extra))
        assertEquals("Penalty set: Sklek ${extra.reps} (posle svakog sečenja)", Notation.penaltyLine(pen, extra))
        assertNotNull(pen.text)
        assertEquals("120s", Notation.rest(pen))
    }

    @Test
    fun `penalty - formula glavne i kaznene serije`() {
        val pen = penaltyBlock()
        val (main, extra) = pen.items
        assertEquals("Odozdo: ⌈70% × Zs 21⌉ = 15, svaka serija +4", Formula.lines(pen, main)[0])
        val lines = Formula.lines(pen, extra)
        assertEquals("⌈40% × S 58⌉ = ${extra.reps}", lines[0])
        assertTrue("Jedna kaznena serija posle svakog sečenja; cilj: što manje" in lines)
    }

    @Test
    fun `van slota 1 - ravne serije i bedz rasporeda`() {
        val ravne = blocksOf(6, 4).first()
        val penalty = ravne.copy(meta = ravne.meta.with("deHeavy", JsonPrimitive("penalty")))
        assertTrue("Penalty → ravne serije (raspored)" in Notation.blockHints(penalty))
        assertFalse("Najteži hvat spušten (raspored)" in Notation.blockHints(penalty))
        val myo = ravne.copy(meta = metaOf("deHeavy" to JsonPrimitive("myo")))
        assertTrue("Najteži hvat spušten (raspored)" in Notation.blockHints(myo))
    }

    // --- EMOM po krugovima

    private val circularEmom = blocksOf(6, 6).first { it.kind == BlockKind.EMOM }

    @Test
    fun `EMOM po krugu - doziranje i pauza u krugovima`() {
        assertEquals("Krug 1–5: 9 / 8 / 8 / 7 / 6", Notation.itemDose(circularEmom, circularEmom.items[0]))
        assertEquals("Krug 1–5: 9 / 8 / 7 / 6 / 6", Notation.itemDose(circularEmom, circularEmom.items[2]))
        assertEquals("EMOM 60s, 5 krugova", Notation.rest(circularEmom))
        assertEquals(
            listOf("Svaka vežba na svoj minut", "Ponavljanja opadaju po krugu"),
            Notation.blockHints(circularEmom),
        )
    }

    @Test
    fun `EMOM po krugu - formula po krugu`() {
        assertEquals(
            listOf(
                "Krug 1: ⌈55% × Z 16⌉ = 9",
                "Krug 2: ⌈50% × Z 16⌉ = 8",
                "Krug 3: ⌈45% × Z 16⌉ = 8",
                "Krug 4: ⌈40% × Z 16⌉ = 7",
                "Krug 5: ⌈35% × Z 16⌉ = 6",
            ),
            Formula.lines(circularEmom, circularEmom.items[0]),
        )
    }

    @Test
    fun `isti krugovi se spajaju`() {
        val formulas = mapOf("0" to listOf(0.5, 0.5, 0.4).map { setFormula(TestCode.Z, 16, it) })
        val block = circularEmom.copy(sets = 3, meta = circularEmom.meta.with(MetaKeys.SET_FORMULAS, json(formulas)))
        val first = circularEmom.items[0].copy(repsScheme = listOf(8, 8, 7))
        assertEquals(
            listOf("Krugovi 1–2: ⌈50% × Z 16⌉ = 8", "Krug 3: ⌈40% × Z 16⌉ = 7"),
            Formula.lines(block, first),
        )
    }

    // --- piramida 1-N-N-1 i JR

    private val week7 = blocksOf(7, 3)
    private val pyramid = week7.first { it.label == "Piramida 3×(1–5–5–1)" }
    private val jr = week7.first { it.kind == BlockKind.JR }

    @Test
    fun `piramida - doziranje sa ponovljenim vrhom`() {
        assertEquals("3 × (1…5…1, vrh 2×)", Notation.itemDose(pyramid, pyramid.items[0]))
        assertEquals("4 × (1…6)", Notation.itemDose(jr, jr.items[0]))
    }

    @Test
    fun `piramida - formula zbira i izdrzaj`() {
        assertEquals(
            listOf("Zbir ≤ ⌈75% × P 40⌉ = 30", "Vrh 5 (2×)"),
            Formula.lines(pyramid, pyramid.items[0]),
        )
        assertEquals(listOf("Zbir 1…6 ≤ ⌈60% × P 40⌉ = 24"), Formula.lines(jr, jr.items[0]))
        assertTrue("Zadržaj: 4s gore" in Notation.blockHints(pyramid))
    }

    @Test
    fun `JR sa brojem serija jednakim duzini seme se i dalje pise kao ponavljanje`() {
        val block = jr.copy(sets = 4)
        val four = jr.items[0].copy(repsScheme = listOf(1, 2, 3, 4))
        assertEquals("4 × (1 / 2 / 3 / 4)", Notation.itemDose(block, four))
    }

    // --- plafon silaznih

    @Test
    fun `plafon silaznih - formula i bedz`() {
        val pen = penaltyBlock()
        val descending = checkNotNull(pen.meta.descending)
        val capped = pen.copy(meta = pen.meta.with(MetaKeys.DESCENDING, json(descending.copy(capReps = 20))))
        assertTrue("Plafon: najviše 20 po seriji" in Formula.lines(capped, capped.items[0]))
        assertTrue("Plafon: ≤ 20 po seriji" in Notation.blockHints(capped))
    }
}
