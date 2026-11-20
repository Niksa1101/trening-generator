package dev.trening.app.format

import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.DescendingMeta
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.MaxSource
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.PeakMeta
import dev.trening.engine.model.PeakSource
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.metaOf
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Port `web/tests/format/notation.test.ts`. */
class NotationTest {
    private fun up(n: Int) = (1..n).toList()

    @Test
    fun `pctLabel bez suvisnih decimala`() {
        assertEquals("60%", pctLabel(0.6))
        assertEquals("5%", pctLabel(0.05))
        assertEquals("105%", pctLabel(1.05))
        assertEquals("12.8%", pctLabel(0.128))
        assertEquals("55%", pctLabel(0.55))
    }

    @Test
    fun `kratke seme sa kosom crtom`() {
        assertEquals("30 / 27 / 24 / 21 / 18", Notation.scheme(listOf(30, 27, 24, 21, 18)))
        assertEquals("46 / 36 / 32 / 30", Notation.scheme(listOf(46, 36, 32, 30)))
        assertEquals("8 / 7 / 6 / 6", Notation.scheme(listOf(8, 7, 6, 6)))
    }

    @Test
    fun `pune piramide 1…14…1 i vrh 2x`() {
        assertEquals("1…14…1", Notation.scheme(up(14) + up(14).dropLast(1).reversed()))
        assertEquals("1…15…1 (vrh 2×)", Notation.scheme(up(15) + up(15).reversed()))
    }

    @Test
    fun `lestvice i silazne piramide`() {
        assertEquals("1…17", Notation.scheme(up(17)))
        assertEquals("15…1", Notation.scheme((1..15).map { 16 - it }))
        assertEquals("2…34 (po 2)", Notation.scheme((1..17).map { 2 * it }))
    }

    @Test
    fun `talas sazima uzastopne iste brojeve`() {
        val wave = List(5) { 12 } + List(4) { 18 } + List(3) { 24 } + List(2) { 30 } + listOf(36)
        assertEquals("5 × 12 · 4 × 18 · 3 × 24 · 2 × 30 · 1 × 36", Notation.scheme(wave))
    }

    @Test
    fun `iste serije kao N x reps`() {
        assertEquals("3 × 31", Notation.scheme(listOf(31, 31, 31)))
        assertEquals("7", Notation.scheme(listOf(7)))
        assertEquals("", Notation.scheme(emptyList()))
    }

    @Test
    fun `ravne serije, po nozi i vreme`() {
        assertEquals("5 × 27", Notation.itemDose(block(), item()))
        val leg = item(exercise = ExerciseCode.BUGARSKI_CUCANJ, reps = 8, perLeg = true)
        assertEquals("5 × 8/n", Notation.itemDose(block(), leg))
        val timed = item(reps = null, durationSec = 60, base = null, pct = null)
        assertEquals("4 × 60s", Notation.itemDose(block(sets = 4), timed))
    }

    @Test
    fun `x MAX`() {
        val az = item(exercise = ExerciseCode.APSOLUTNI_ZGIB, reps = 11, pct = 1.0, note = "MAX")
        assertEquals("2 × MAX (11)", Notation.itemDose(block(sets = 2), az))
    }

    @Test
    fun `superset i EMOM - krugovi su u zaglavlju`() {
        assertEquals("18", Notation.itemDose(block(kind = BlockKind.SUPERSET, sets = 6), item(reps = 18)))
        val emom = block(kind = BlockKind.EMOM, sets = 12, restKind = RestKind.EMOM)
        assertEquals("9", Notation.itemDose(emom, item(reps = 9)))
    }

    @Test
    fun `JR ponavlja semu, myo dodaje rep`() {
        val jr = block(kind = BlockKind.JR, sets = 4)
        assertEquals("4 × (1…6)", Notation.itemDose(jr, item(reps = null, scheme = up(6))))
        val myo =
            block(
                kind = BlockKind.MYO,
                sets = 4,
                meta =
                    metaOf(MetaKeys.MYO_TAIL to JsonArray(listOf(3, 2).map(::JsonPrimitive))),
            )
        assertEquals(
            "17 / 15 / 13 / 11 +3+2",
            Notation.itemDose(myo, item(reps = null, scheme = listOf(17, 15, 13, 11))),
        )
        val top = block(kind = BlockKind.TOP_BACKOFF, sets = 4)
        assertEquals("46 / 36 / 32 / 30", Notation.itemDose(top, item(reps = null, scheme = listOf(46, 36, 32, 30))))
    }

    @Test
    fun `vrste pauze`() {
        assertEquals("300s", Notation.rest(block()))
        val range = block(restSec = 120, meta = metaOf("restMaxSec" to JsonPrimitive(150)))
        assertEquals("120–150s", Notation.rest(range))
        assertEquals("Do 90s", Notation.rest(block(restKind = RestKind.DO, restSec = 90)))
        assertEquals("min", Notation.rest(block(restKind = RestKind.MINIMALNA, restSec = null)))
        val emom =
            block(kind = BlockKind.EMOM, restKind = RestKind.EMOM, restSec = null, emomIntervalSec = 40, sets = 15)
        assertEquals("EMOM 40s × 15", Notation.rest(emom))
        val wave = block(kind = BlockKind.TALAS, restKind = RestKind.PO_PONAVLJANJU, restSec = null, restPerRepSec = 5)
        assertEquals("5s po pon.", Notation.rest(wave))
        assertNull(Notation.rest(block(restKind = RestKind.NEMA, restSec = null)))
    }

    @Test
    fun `EMOM krugovi i HIIT rad odmor`() {
        val rotate =
            block(
                kind = BlockKind.EMOM,
                restKind = RestKind.EMOM,
                emomIntervalSec = 60,
                sets = 2,
                meta = metaOf("rotate" to JsonPrimitive(true)),
            )
        assertEquals("EMOM 60s, 2 kruga", Notation.rest(rotate))
        val hiit = block(kind = BlockKind.HIIT, restSec = 30, meta = metaOf("workSec" to JsonPrimitive(30)))
        assertEquals("30s rad / 30s odmor", Notation.rest(hiit))
        assertEquals("Active rest (45s)", Notation.rest(block(restKind = RestKind.ACTIVE_REST, restSec = 45)))
    }

    @Test
    fun `osnovna formula`() {
        assertEquals(listOf("⌈60% × Z 45⌉ = 27"), Formula.lines(block(), item()))
    }

    @Test
    fun `plafon i MAX`() {
        val capped = item(pct = 0.75, plannedPct = 0.8, reps = 34)
        assertEquals(listOf("⌈75% × Z 45⌉ = 34", "Plan 80%, plafon 75%"), Formula.lines(block(), capped))
        val az =
            item(
                exercise = ExerciseCode.APSOLUTNI_ZGIB,
                base = TestCode.AZ,
                baseValue = 11,
                pct = 1.0,
                plannedPct = 1.0,
                reps = 11,
                note = "MAX",
            )
        assertEquals(listOf("MAX = AZ 11"), Formula.lines(block(sets = 2), az))
    }

    @Test
    fun `top i back-off po seriji (setFormulas)`() {
        val formulas =
            mapOf(
                "0" to
                    listOf(
                        setFormula(TestCode.Ps, 70, 0.9),
                        setFormula(TestCode.P, 60, 0.8),
                        setFormula(TestCode.P, 60, 0.7),
                        setFormula(TestCode.P, 60, 0.65),
                    ),
            )
        val b = block(kind = BlockKind.TOP_BACKOFF, sets = 4, meta = metaOf(MetaKeys.SET_FORMULAS to json(formulas)))
        val it0 =
            item(
                exercise = ExerciseCode.PROPADANJE,
                base = TestCode.Ps,
                baseValue = 70,
                pct = 0.9,
                reps = null,
                scheme = listOf(63, 48, 42, 39),
            )
        assertEquals(
            listOf(
                "1. serija: ⌈90% × Ps 70⌉ = 63",
                "2. serija: ⌈80% × P 60⌉ = 48",
                "3. serija: ⌈70% × P 60⌉ = 42",
                "4. serija: ⌈65% × P 60⌉ = 39",
            ),
            Formula.lines(b, it0),
        )
    }

    @Test
    fun `talas spaja iste serije`() {
        val formulas =
            mapOf(
                "1" to
                    listOf(
                        setFormula(TestCode.P, 60, 0.2),
                        setFormula(TestCode.P, 60, 0.2),
                        setFormula(TestCode.P, 60, 0.3),
                    ),
            )
        val b = block(kind = BlockKind.TALAS, meta = metaOf(MetaKeys.SET_FORMULAS to json(formulas)))
        val it1 =
            item(position = 1, base = TestCode.P, baseValue = 60, pct = 0.2, reps = null, scheme = listOf(12, 12, 18))
        assertEquals(
            listOf("Serije 1–2: ⌈20% × P 60⌉ = 12", "3. serija: ⌈30% × P 60⌉ = 18"),
            Formula.lines(b, it1),
        )
    }

    @Test
    fun `vrh piramide sa +1 i JR zbir`() {
        val peak = PeakMeta(value = 15, source = PeakSource.PCT, plus = 1)
        val pyr = block(kind = BlockKind.PIRAMIDA_SILAZNA, meta = metaOf(MetaKeys.PEAK to json(peak)))
        val it0 =
            item(
                base = TestCode.N,
                baseValue = 35,
                pct = 0.4,
                plannedPct = 0.4,
                reps = null,
                scheme = listOf(15, 14, 13),
            )
        assertEquals(listOf("Vrh: ⌈40% × N 35⌉ + 1 = 15"), Formula.lines(pyr, it0))
        val sum = PeakMeta(value = 6, source = PeakSource.SUM_PCT, target = 24.0)
        val jr = block(kind = BlockKind.JR, sets = 4, meta = metaOf(MetaKeys.PEAK to json(sum)))
        val jrItem = item(base = TestCode.P, baseValue = 40, pct = 0.6, reps = null, scheme = up(6))
        assertEquals(listOf("Zbir 1…6 ≤ ⌈60% × P 40⌉ = 24"), Formula.lines(jr, jrItem))
    }

    @Test
    fun `silazne odozdo i fiksne stavke`() {
        val desc = DescendingMeta(pTop = 0.5, pBottom = 0.3, stepPct = 0.05, stepReps = 2)
        val b = block(kind = BlockKind.SILAZNE, meta = metaOf(MetaKeys.DESCENDING to json(desc)))
        val it0 =
            item(
                base = TestCode.P,
                baseValue = 40,
                pct = 0.3,
                plannedPct = 0.3,
                reps = null,
                scheme = listOf(20, 18, 16, 14, 12),
            )
        assertEquals("Odozdo: ⌈30% × P 40⌉ = 12, svaka serija +2", Formula.lines(b, it0)[0])
        val fixed = item(base = null, baseValue = null, pct = null, reps = 12)
        assertEquals(listOf("Fiksno (ne računa se iz maxa)"), Formula.lines(block(kind = BlockKind.ABS), fixed))
        val none = item(base = null, baseValue = null, pct = null, reps = null)
        assertEquals(listOf("Bez formule"), Formula.lines(block(), none))
    }

    @Test
    fun `vezbe i testovi na srpskom`() {
        assertEquals("Bugarski čučanj", Labels.exercise(ExerciseCode.BUGARSKI_CUCANJ))
        assertEquals("Zgib sa zastajanjem", Labels.test(TestCode.Zs))
        assertEquals("Beep sklek", Labels.test(TestCode.BEEP_S))
        assertEquals("beep Z", Labels.base(TestCode.BEEP_Z))
    }

    @Test
    fun `izvedeni max je oznacen`() {
        assertEquals("izveden: ⌈110% × Z⌉", Formula.maxSourceText(TestCode.Zs, MaxInfo(50, MaxSource.IZVEDENO)))
        assertEquals("izveden (nije testiran)", Formula.maxSourceText(TestCode.B, MaxInfo(50, MaxSource.IZVEDENO)))
        assertEquals("rezultat + 2 (lakat)", Formula.maxSourceText(TestCode.Z, MaxInfo(47, MaxSource.RIR_KORIGOVANO)))
        assertEquals("iz retesta", Formula.maxSourceText(TestCode.Z, MaxInfo(47, MaxSource.PRENET)))
    }

    @Test
    fun `zamena uklanja kod iz napomene`() {
        val replaced =
            item(
                substitutedFrom = ExerciseCode.PROPADANJE,
                note = "propadanje umesto propadanja: P1 zadržaj na pola puta",
            )
        assertEquals("Umesto propadanja: P1 zadržaj na pola puta", Notation.substitutionText(replaced))
        assertEquals(
            "Umesto: Chin-up (podhvat)",
            Notation.substitutionText(item(substitutedFrom = ExerciseCode.CHIN_UP)),
        )
        assertNull(Notation.substitutionText(item()))
        assertNull(Notation.itemNote(replaced))
        assertEquals("lagano", Notation.itemNote(item(note = "lagano")))
        assertNull(Notation.itemNote(item(note = "MAX")))
    }

    @Test
    fun `napomene dana i oznake bloka`() {
        val notes = "Pred-teški slot: vuča najviše 75%. Izostavljeno zbog rasporeda: Silazne piramide (dan 4)"
        assertEquals(
            listOf("Pred-teški slot: vuča najviše 75%", "Izostavljeno zbog rasporeda: Silazne piramide (dan 4)"),
            Notation.dayNotes(notes),
        )
        assertEquals(emptyList<String>(), Notation.dayNotes(null))
        assertEquals("Ravne serije", Notation.blockTitle(block()))
        assertEquals("Superset ×6", Notation.blockTitle(block(label = "Superset ×6")))
        val elbow =
            block(
                meta =
                    metaOf(
                        "emomIntervalRaisedFrom" to JsonPrimitive(45),
                        "elbowVolume" to json(mapOf("factor" to 0.5)),
                    ),
            )
        assertEquals(listOf("Lakat: interval podignut sa 45s", "Lakat: volumen 50%"), Notation.blockHints(elbow))
    }

    @Test
    fun `sazetak dana - vezbe redom bez ponavljanja i ABS natpis`() {
        val blocks =
            listOf(
                block(listOf(item(exercise = ExerciseCode.APSOLUTNI_ZGIB))),
                block(listOf(item(), item(position = 1, exercise = ExerciseCode.PROPADANJE))),
                block(listOf(item()), kind = BlockKind.EMOM),
                block(emptyList(), kind = BlockKind.ABS, label = "ABS 1"),
                block(emptyList(), kind = BlockKind.TEKST),
            )
        assertEquals("Apsolutni zgib · Zgib · Propadanje · ABS 1", Notation.daySummary(blocks))
    }

    @Test
    fun `srpski mnozina`() {
        assertEquals("krug", plural(1, "krug", "kruga", "krugova"))
        assertEquals("kruga", plural(2, "krug", "kruga", "krugova"))
        assertEquals("krugova", plural(5, "krug", "kruga", "krugova"))
        assertEquals("krugova", plural(11, "krug", "kruga", "krugova"))
        assertEquals("krug", plural(21, "krug", "kruga", "krugova"))
        assertEquals("kruga", plural(22, "krug", "kruga", "krugova"))
        assertEquals("krugova", plural(12, "krug", "kruga", "krugova"))
    }
}
