package dev.trening.engine.elbow

import dev.trening.engine.bases.maxTable
import dev.trening.engine.blocks.expandBlock
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DayRole
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FixedPeak
import dev.trening.engine.model.HoldCode
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.PctPeak
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.SumPctPeak
import dev.trening.engine.model.TemplateDay
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ToFailure
import dev.trening.engine.model.VolumePeak
import dev.trening.engine.testing.Parity
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/** Zamene (Sistem 13.5, 13.6), zabrane (13.2) i pauze na vuci: parity `elbow.json` + svojstva iz `elbow.test.ts`. */
class ElbowSubstitutionsTest {
    @TestFactory
    @Parity
    fun substituteItemVectors() =
        ElbowVectors.run("substituteItem") { i ->
            val item = EngineJson.decodeFromJsonElement(ItemSpec.serializer(), i.getValue("item"))
            val out = substituteItem(item, ElbowTestSupport.substitutionContext(i.getValue("ctx")))
            EngineJson.encodeToJsonElement(ItemSpec.serializer(), out)
        }

    @TestFactory
    @Parity
    fun substituteBlockVectors() =
        ElbowVectors.run("substituteBlock") { i ->
            val out =
                substituteBlock(
                    ElbowTestSupport.spec(i.getValue("spec")),
                    ElbowTestSupport.substitutionContext(i.getValue("ctx")),
                )
            EngineJson.encodeToJsonElement(BlockSpec.serializer(), out)
        }

    @TestFactory
    @Parity
    fun prohibitBlockVectors() =
        ElbowVectors.run("prohibitBlock") { i ->
            val phase = ElbowTestSupport.elbow(i.getValue("phase"))
            val out =
                prohibitBlock(
                    ElbowTestSupport.spec(i.getValue("spec")),
                    elbowParams(phase),
                    i
                        .getValue("elbowWeek")
                        .jsonPrimitive.content
                        .toInt(),
                )
            if (out == null) JsonNull else EngineJson.encodeToJsonElement(BlockSpec.serializer(), out)
        }

    @TestFactory
    @Parity
    fun noMinimalPullRestVectors() =
        ElbowVectors.run("noMinimalPullRest") { i ->
            val template =
                i["template"]
                    ?.takeIf {
                        it !is JsonNull
                    }?.let { EngineJson.decodeFromJsonElement(TemplateId.serializer(), it) }
            val out = noMinimalPullRest(ElbowTestSupport.spec(i.getValue("spec")), template)
            EngineJson.encodeToJsonElement(BlockSpec.serializer(), out)
        }

    @Test
    @Parity
    fun `GRIP_SUBSTITUTIONS`() {
        val expected =
            ElbowVectors.root
                .getValue("tables")
                .jsonObject
                .getValue("GRIP_SUBSTITUTIONS")
                .jsonObject
        assertEquals(
            expected.mapValues { it.value.jsonPrimitive.content },
            GRIP_SUBSTITUTIONS.entries.associate {
                it.key.code to
                    it.value.code
            },
        )
    }

    // --- svojstva (elbow.test.ts)

    private val maxes: MaxTable =
        maxTable(
            mapOf(
                TestCode.Z to 20,
                TestCode.N to 16,
                TestCode.A to 30,
                TestCode.S to 50,
                TestCode.P to 30,
                TestCode.P_GUMA to 20,
                TestCode.B to 20,
                TestCode.BUR to 20,
            ),
        )

    private fun ctx(
        elbow: ElbowPhase,
        dips: DipsPhase,
        dipsWeek: Int = 0,
        m: MaxTable? = maxes,
    ) = SubstitutionContext(elbow, dips, dipsWeek, m)

    private fun item(
        e: ExerciseCode,
        pct: Double? = 0.4,
        base: TestCode? = null,
        note: String? = null,
    ) = ItemSpec(e, pct = pct, base = base, note = note)

    private fun ravne(
        sets: Int,
        item: ItemSpec,
        rest: RestSpec = RestSpec.Auto,
    ) = BlockSpec.Ravne(sets = sets, item = item, rest = rest)

    @Test
    fun `hvatovi u L0-L2 se menjaju, od L3 ostaju`() {
        val pairs =
            listOf(
                ExerciseCode.CHIN_UP to ExerciseCode.NEUTRALNI_ZGIB,
                ExerciseCode.SIROKI_NEUTRALNI_ZGIB to ExerciseCode.NEUTRALNI_ZGIB,
                ExerciseCode.AUSTRALIJSKI_CHIN_UP to ExerciseCode.AUSTRALIJSKI_ZGIB,
            )
        for ((from, to) in pairs) {
            val out = substituteItem(item(from), ctx(ElbowPhase.L2, DipsPhase.P0))
            assertEquals(to, out.exercise)
            assertEquals(from, out.substitutedFrom)
            assertEquals(0.4, out.pct)
            assertTrue(out.note.orEmpty().startsWith("umesto "))
            assertEquals(from, substituteItem(item(from), ctx(ElbowPhase.L3, DipsPhase.P0)).exercise)
        }
    }

    @Test
    fun `skullcrusher postaje incline sklek u L0-L2, u L3 ide tok P, vraca se u P4`() {
        val sk = item(ExerciseCode.SKULLCRUSHER, 0.3)
        val incline = substituteItem(sk, ctx(ElbowPhase.L1, DipsPhase.P4))
        assertEquals(
            listOf(ExerciseCode.INCLINE_SKLEK, TestCode.S, 0.8),
            listOf(incline.exercise, incline.base, incline.pctFactor),
        )
        assertEquals(ExerciseCode.USKI_SKLEK, substituteItem(sk, ctx(ElbowPhase.L3, DipsPhase.P1)).exercise)
        assertEquals(ExerciseCode.SKULLCRUSHER, substituteItem(sk, ctx(ElbowPhase.L3, DipsPhase.P4)).exercise)
    }

    @Test
    fun `burpi postaje polu-burpi bez skleka u L0-L1`() {
        for (e in listOf(ExerciseCode.BURPI, ExerciseCode.BURPI_SA_SKLEKOM, ExerciseCode.POLU_BURPI)) {
            assertEquals(
                ExerciseCode.POLU_BURPI_BEZ_SKLEKA,
                substituteItem(item(e, 0.2), ctx(ElbowPhase.L1, DipsPhase.P0)).exercise,
            )
            assertEquals(e, substituteItem(item(e, 0.2), ctx(ElbowPhase.L2, DipsPhase.P0)).exercise)
        }
    }

    @Test
    fun `zgib sa max manjim od 8 dobija napomenu sa gumom, osim ako je guma vec upisana`() {
        val weak = maxTable(mapOf(TestCode.Z to 6, TestCode.S to 30))
        val zgib = item(ExerciseCode.ZGIB, 0.5)
        assertTrue(substituteItem(zgib, ctx(ElbowPhase.L0, DipsPhase.P0, m = weak)).note.orEmpty().contains("sa gumom"))
        assertNull(substituteItem(zgib, ctx(ElbowPhase.L3, DipsPhase.P0, m = weak)).note)
        val banded = maxTable(mapOf(TestCode.Z to 6, TestCode.S to 30), mapOf(TestCode.Z to "crvena"))
        assertNull(substituteItem(zgib, ctx(ElbowPhase.L0, DipsPhase.P0, m = banded)).note)
        // postojeca napomena ostaje iza nove
        val noted =
            substituteItem(item(ExerciseCode.ZGIB, 0.5, note = "nota"), ctx(ElbowPhase.L0, DipsPhase.P0, m = weak))
        assertEquals("sa gumom (max Z 6 < 8); nota", noted.note)
    }

    @Test
    fun `napomena umesto propadanja`() {
        assertEquals(
            "umesto propadanja: P1 zadržaj na pola puta (propadanje)",
            substitutionNote(ExerciseCode.PROPADANJE, "P1", ExerciseCode.ZADRZAJ_POLA_PUTA_PROPADANJE),
        )
        assertEquals(
            "umesto propadanja: P1 zadržaj na pola puta (propadanje) (x)",
            substitutionNote(ExerciseCode.PROPADANJE, "P1", ExerciseCode.ZADRZAJ_POLA_PUTA_PROPADANJE, "x"),
        )
    }

    private val straight = ravne(5, item(ExerciseCode.PROPADANJE, 0.6), RestSpec.Fiksna(300))
    private val superset =
        BlockSpec.Superset(
            sets = 5,
            items = listOf(item(ExerciseCode.ZGIB), item(ExerciseCode.PROPADANJE)),
            rest = RestSpec.Fiksna(180),
        )

    @Test
    fun `P0-P2 samostalne serije propadanja postaju pred-vezba faze`() {
        val cases =
            listOf(
                Triple(DipsPhase.P0, ExerciseCode.ZADRZAJ_GORE_PROPADANJE, 60),
                Triple(DipsPhase.P1, ExerciseCode.ZADRZAJ_POLA_PUTA_PROPADANJE, 90),
                Triple(DipsPhase.P2, ExerciseCode.NEGATIV_PROPADANJE, 120),
            )
        for ((p, ex, rest) in cases) {
            val b = expandBlock(substituteBlock(straight, ctx(ElbowPhase.L2, p)), maxes)
            assertEquals(
                listOf<Any?>("ravne", 5, rest, ex, ExerciseCode.PROPADANJE),
                listOf(b.kind.code, b.sets, b.restSec, b.items[0].exerciseCode, b.items[0].substitutedFrom),
            )
            assertTrue(
                b.items[0]
                    .note
                    .orEmpty()
                    .startsWith("umesto propadanja: ${p.code} "),
            )
        }
        val p0 = expandBlock(substituteBlock(straight, ctx(ElbowPhase.L2, DipsPhase.P0)), maxes).items[0]
        assertEquals(20, p0.durationSec)
        val p2 = expandBlock(substituteBlock(straight, ctx(ElbowPhase.L2, DipsPhase.P2)), maxes).items[0]
        assertEquals(3, p2.reps)
    }

    @Test
    fun `doziranje raste po nedelji u fazi`() {
        fun at(
            p: DipsPhase,
            w: Int,
        ) = expandBlock(substituteBlock(straight, ctx(ElbowPhase.L2, p, w)), maxes).items[0]
        assertEquals(listOf(20, 30, 30), listOf(0, 1, 5).map { at(DipsPhase.P0, it).durationSec })
        assertEquals(listOf(3, 4, 5), (0..2).map { at(DipsPhase.P2, it).reps })
    }

    @Test
    fun `top + back-off, silazne i myo propadanja su samostalni i cuvaju broj serija`() {
        val top =
            BlockSpec.TopBackoff(
                top = item(ExerciseCode.PROPADANJE, 0.9, TestCode.Ps),
                backoff = listOf(0.8, 0.7),
                rest = RestSpec.Auto,
            )
        val desc =
            BlockSpec.Silazne(
                from = 0.5,
                to = 0.3,
                item = ItemSpec(ExerciseCode.PROPADANJE),
                rest = RestSpec.Minimalna,
            )
        val myo = BlockSpec.Myo(pcts = listOf(0.6, 0.5), tail = listOf(3), item = ItemSpec(ExerciseCode.BENCH_DIPS))
        assertEquals(3, expandBlock(substituteBlock(top, ctx(ElbowPhase.L0, DipsPhase.P0)), maxes).sets)
        assertEquals(5, expandBlock(substituteBlock(desc, ctx(ElbowPhase.L0, DipsPhase.P1)), maxes).sets)
        assertEquals(2, expandBlock(substituteBlock(myo, ctx(ElbowPhase.L0, DipsPhase.P2)), maxes).sets)
        // Silazne sa zadatim brojem serija, pauza iz bloka kad tabela nema svoju (P3 bez standalone doze je formula).
        val fixed = desc.copy(sets = 4)
        assertEquals(4, expandBlock(substituteBlock(fixed, ctx(ElbowPhase.L0, DipsPhase.P0)), maxes).sets)
        val rest = substituteBlock(myo, ctx(ElbowPhase.L0, DipsPhase.P2)) as BlockSpec.Ravne
        assertEquals(RestSpec.Fiksna(120), rest.rest)
    }

    @Test
    fun `kombinacije po fazama - P0 uski incline, P1 i P2 uski sklek, P3 guma, P4 propadanje`() {
        fun second(p: DipsPhase): ItemSpec =
            (substituteBlock(superset, ctx(ElbowPhase.L2, p)) as BlockSpec.Superset).items[1]
        assertEquals(
            listOf(ExerciseCode.USKI_INCLINE_SKLEK, TestCode.S, 0.8),
            second(DipsPhase.P0).let {
                listOf(it.exercise, it.base, it.pctFactor)
            },
        )
        assertEquals(ExerciseCode.USKI_SKLEK, second(DipsPhase.P1).exercise)
        assertEquals(ExerciseCode.USKI_SKLEK, second(DipsPhase.P2).exercise)
        assertEquals(
            listOf(ExerciseCode.PROPADANJE_GUMA, TestCode.P_GUMA, null),
            second(DipsPhase.P3).let {
                listOf(it.exercise, it.base, it.pctFactor)
            },
        )
        val p4 = second(DipsPhase.P4)
        assertEquals(listOf(ExerciseCode.PROPADANJE, null), listOf(p4.exercise, p4.substitutedFrom))
        assertTrue(second(DipsPhase.P3).note.orEmpty().contains("tempo 30X0"))
    }

    @Test
    fun `P4 bench dips i na sipci ostaju propadanje dok P4 nije stabilan 2 nedelje`() {
        for (e in listOf(ExerciseCode.BENCH_DIPS, ExerciseCode.PROPADANJE_NA_SIPCI)) {
            val early = substituteItem(item(e, 0.3), ctx(ElbowPhase.L3, DipsPhase.P4, 1))
            assertEquals(
                listOf(ExerciseCode.PROPADANJE, TestCode.P, e),
                listOf(early.exercise, early.base, early.substitutedFrom),
            )
            assertEquals(e, substituteItem(item(e, 0.3), ctx(ElbowPhase.L3, DipsPhase.P4, 2)).exercise)
        }
        // Baza Ps se cuva.
        val withPs = maxTable(mapOf(TestCode.P to 30, TestCode.Ps to 40, TestCode.S to 50))
        val ps =
            substituteItem(item(ExerciseCode.BENCH_DIPS, 0.3, TestCode.Ps), ctx(ElbowPhase.L3, DipsPhase.P4, 0, withPs))
        assertEquals(TestCode.Ps, ps.base)
    }

    @Test
    fun `bez maxa P ili P_guma zamena je od S x 0,8`() {
        val noP = maxTable(mapOf(TestCode.Z to 20, TestCode.S to 50))
        val p3 = substituteItem(item(ExerciseCode.PROPADANJE), ctx(ElbowPhase.L3, DipsPhase.P3, 0, noP))
        assertEquals(listOf(ExerciseCode.USKI_SKLEK, TestCode.S), listOf(p3.exercise, p3.base))
        assertTrue(
            substituteItem(
                item(ExerciseCode.PROPADANJE),
                ctx(ElbowPhase.L4, DipsPhase.P4, 0, noP),
            ).note.orEmpty().contains("nema maxa P"),
        )
        assertTrue(
            substituteItem(
                item(ExerciseCode.BENCH_DIPS),
                ctx(ElbowPhase.L4, DipsPhase.P4, 0, noP),
            ).note.orEmpty().contains("nema maxa P"),
        )
        assertEquals(
            ExerciseCode.BENCH_DIPS,
            substituteItem(item(ExerciseCode.BENCH_DIPS), ctx(ElbowPhase.L4, DipsPhase.P4, 5, noP)).exercise,
        )
        // Bez tabele maxeva pretpostavlja se da baze postoje.
        assertEquals(
            ExerciseCode.PROPADANJE_GUMA,
            substituteItem(item(ExerciseCode.PROPADANJE), ctx(ElbowPhase.L3, DipsPhase.P3, 0, null)).exercise,
        )
    }

    @Test
    fun `vrh piramide, lestvice i JR prati zamenu prve stavke`() {
        val ladder =
            BlockSpec.Lestvica(
                target = PctPeak(0.35, TestCode.P),
                items = listOf(ItemSpec(ExerciseCode.PROPADANJE), ItemSpec(ExerciseCode.BURPI)),
                rest = RestSpec.Minimalna,
            )
        assertEquals(
            PctPeak(0.28, TestCode.S),
            (substituteBlock(ladder, ctx(ElbowPhase.L2, DipsPhase.P0)) as BlockSpec.Lestvica).target,
        )
        val jr =
            BlockSpec.Jr(
                sets = 3,
                peak = SumPctPeak(0.6),
                item = ItemSpec(ExerciseCode.PROPADANJE),
                rest = RestSpec.ActiveRest(),
            )
        assertEquals(
            SumPctPeak(0.48, TestCode.S),
            (substituteBlock(jr, ctx(ElbowPhase.L2, DipsPhase.P1)) as BlockSpec.Jr).peak,
        )
        val ladderBlock =
            BlockSpec.Ladder(
                sets = 3,
                peak = PctPeak(0.3),
                item = ItemSpec(ExerciseCode.PROPADANJE),
                rest = RestSpec.ActiveRest(),
            )
        assertEquals(
            PctPeak(0.24, TestCode.S),
            (substituteBlock(ladderBlock, ctx(ElbowPhase.L2, DipsPhase.P1)) as BlockSpec.Ladder).peak,
        )
        val vol =
            BlockSpec.PiramidaSilazna(
                peak = VolumePeak(3.5),
                items = listOf(ItemSpec(ExerciseCode.PROPADANJE)),
                rest = RestSpec.Minimalna,
            )
        val v = substituteBlock(vol, ctx(ElbowPhase.L2, DipsPhase.P0)) as BlockSpec.PiramidaSilazna
        assertEquals(VolumePeak(2.8, TestCode.S), v.peak)
        // vrh nije od prve stavke: ostaje
        val other =
            BlockSpec.PiramidaPuna(
                peak = PctPeak(0.3, TestCode.A),
                items = listOf(ItemSpec(ExerciseCode.AUSTRALIJSKI_CHIN_UP), ItemSpec(ExerciseCode.BENCH_DIPS)),
                rest = RestSpec.Minimalna,
            )
        assertEquals(
            PctPeak(0.3, TestCode.A),
            (substituteBlock(other, ctx(ElbowPhase.L1, DipsPhase.P0)) as BlockSpec.PiramidaPuna).peak,
        )
        val fixed =
            BlockSpec.PiramidaPuna(
                peak = FixedPeak(5),
                items = listOf(ItemSpec(ExerciseCode.PROPADANJE)),
                rest = RestSpec.Minimalna,
            )
        assertEquals(
            FixedPeak(5),
            (substituteBlock(fixed, ctx(ElbowPhase.L1, DipsPhase.P0)) as BlockSpec.PiramidaPuna).peak,
        )
        // lestvica do otkaza i prazna lista stavki
        val toFailure =
            BlockSpec.Lestvica(
                target = ToFailure(true),
                items = listOf(ItemSpec(ExerciseCode.PROPADANJE)),
                rest = RestSpec.Minimalna,
            )
        assertEquals(
            ToFailure(true),
            (substituteBlock(toFailure, ctx(ElbowPhase.L2, DipsPhase.P0)) as BlockSpec.Lestvica).target,
        )
        val empty = BlockSpec.PiramidaPuna(peak = PctPeak(0.3), items = emptyList(), rest = RestSpec.Minimalna)
        assertEquals(
            PctPeak(0.3),
            (substituteBlock(empty, ctx(ElbowPhase.L2, DipsPhase.P0)) as BlockSpec.PiramidaPuna).peak,
        )
        assertTrue(expandBlock(v, maxTable(mapOf(TestCode.S to 50))).items.isNotEmpty())
    }

    @Test
    fun `top + back-off u P4 prati bazu zamene, talas, active rest, tekst i dan`() {
        val top =
            BlockSpec.TopBackoff(
                top = item(ExerciseCode.BENCH_DIPS, 0.5),
                backoff = listOf(0.4),
                rest = RestSpec.Auto,
            )
        val t = substituteBlock(top, ctx(ElbowPhase.L3, DipsPhase.P4, 0)) as BlockSpec.TopBackoff
        assertEquals(listOf(ExerciseCode.PROPADANJE, TestCode.P), listOf(t.top.exercise, t.backoffBase))
        val same = BlockSpec.TopBackoff(top = item(ExerciseCode.ZGIB, 0.5), backoff = listOf(0.4), rest = RestSpec.Auto)
        assertSame(same, substituteBlock(same, ctx(ElbowPhase.L3, DipsPhase.P0)))
        val wave =
            BlockSpec.Talas(
                groups = listOf(2, 1),
                pcts = listOf(0.2, 0.3),
                items = listOf(ItemSpec(ExerciseCode.PROPADANJE_NA_SIPCI), ItemSpec(ExerciseCode.ZGIB)),
                rest =
                    dev.trening.engine.model
                        .TalasRest(perRepSec = 5),
            )
        val w = expandBlock(substituteBlock(wave, ctx(ElbowPhase.L0, DipsPhase.P0)), maxes)
        assertEquals(listOf(8, 8, 12), w.items[0].repsScheme)
        val ar = BlockSpec.ActiveRest(text = "x", exercise = ExerciseCode.CHIN_UP, scheme = listOf(5, 4))
        assertEquals(
            ExerciseCode.NEUTRALNI_ZGIB,
            (substituteBlock(ar, ctx(ElbowPhase.L0, DipsPhase.P0)) as BlockSpec.ActiveRest).exercise,
        )
        val arSame = BlockSpec.ActiveRest(text = "x", exercise = ExerciseCode.ZGIB)
        assertSame(arSame, substituteBlock(arSame, ctx(ElbowPhase.L0, DipsPhase.P0)))
        val tekst = BlockSpec.Tekst(text = "x")
        assertSame(tekst, substituteBlock(tekst, ctx(ElbowPhase.L0, DipsPhase.P0)))
        val day = TemplateDay(DayRole.UPPER, 1, false, 1, "t", listOf(superset))
        val out = substituteDay(day, ctx(ElbowPhase.L0, DipsPhase.P0))
        assertEquals(ExerciseCode.USKI_INCLINE_SKLEK, (out.blocks[0] as BlockSpec.Superset).items[1].exercise)
    }

    // --- zabrane (13.2)

    private val l = ELBOW_PHASE_TABLE.mapKeys { it.key }

    private fun params(p: ElbowPhase) = checkNotNull(l[p])

    @Test
    fun `AZ otpada do L4 i u L4 dok faza ne prodje`() {
        val az = ravne(2, ItemSpec(ExerciseCode.APSOLUTNI_ZGIB, pct = 0.5))
        assertNull(prohibitBlock(az, params(ElbowPhase.L3), 9))
        assertNull(prohibitBlock(az, params(ElbowPhase.L4), 1))
        assertSame(az, prohibitBlock(az, params(ElbowPhase.L4), 2))
    }

    @Test
    fun `MAX postaje 70 posto, myo ravne serije bez top serije, myo ostaje u L3`() {
        val max = ravne(3, ItemSpec(ExerciseCode.ZGIB, max = true))
        assertEquals(0.7, ((prohibitBlock(max, params(ElbowPhase.L3), 0) as BlockSpec.Ravne).item).pct)
        val myo =
            BlockSpec.Myo(
                pcts = listOf(0.9, 0.8, 0.7),
                tail = listOf(3, 2),
                item = ItemSpec(ExerciseCode.ZGIB, base = TestCode.Zs),
            )
        val y = prohibitBlock(myo, params(ElbowPhase.L1), 0)
        assertEquals(0.6, (y as BlockSpec.TopBackoff).top.pct)
        assertSame(myo, prohibitBlock(myo, params(ElbowPhase.L3), 0))
    }

    @Test
    fun `top serije su zabranjene u L0-L2, u L3 samo od 90 posto, BH postaje TH u L0-L1`() {
        fun top(pct: Double) =
            BlockSpec.TopBackoff(
                top = ItemSpec(ExerciseCode.ZGIB, base = TestCode.Zs, pct = pct),
                backoff = listOf(0.8, 0.7),
                backoffBase = TestCode.Zs,
                rest = RestSpec.Auto,
            )
        val a = prohibitBlock(top(0.85), params(ElbowPhase.L2), 0) as BlockSpec.TopBackoff
        assertEquals(
            listOf<Any?>(0.8, TestCode.Zs, JsonPrimitive(true)),
            listOf(a.top.pct, a.top.base, a.meta?.get("elbowNoTop")),
        )
        assertEquals(top(0.85), prohibitBlock(top(0.85), params(ElbowPhase.L3), 0))
        assertEquals(0.8, (prohibitBlock(top(0.9), params(ElbowPhase.L3), 0) as BlockSpec.TopBackoff).top.pct)
        val maxTop =
            BlockSpec.TopBackoff(
                top = ItemSpec(ExerciseCode.ZGIB, max = true),
                backoff = listOf(0.8),
                rest = RestSpec.Auto,
            )
        // MAX top se prvo spusta na 70% (L3 zabranjuje MAX), pa ostaje ispod praga od 90%.
        assertEquals(0.7, (prohibitBlock(maxTop, params(ElbowPhase.L3), 0) as BlockSpec.TopBackoff).top.pct)
        val lone =
            BlockSpec.TopBackoff(
                top = ItemSpec(ExerciseCode.ZGIB, pct = 0.9),
                backoff = emptyList(),
                rest = RestSpec.Auto,
            )
        assertEquals(lone, prohibitBlock(lone, params(ElbowPhase.L0), 0))
        val bh =
            BlockSpec.ThBh(
                sets = 2,
                hold = HoldCode.BH,
                holdSec = 5,
                from = 0.5,
                to = 0.3,
                item = ItemSpec(ExerciseCode.ZGIB),
                rest = RestSpec.Auto,
            )
        val th = prohibitBlock(bh, params(ElbowPhase.L1), 0) as BlockSpec.ThBh
        assertEquals(HoldCode.TH, th.hold)
        assertEquals(JsonPrimitive("BH"), th.meta?.get("elbowHoldFrom"))
        assertEquals(HoldCode.BH, (prohibitBlock(bh, params(ElbowPhase.L2), 0) as BlockSpec.ThBh).hold)
    }

    @Test
    fun `L0-L1 minimalna pauza na vuci postaje Do 60s, bez vuce i talas ostaju`() {
        val pyr =
            BlockSpec.PiramidaPuna(
                peak = FixedPeak(5),
                items = listOf(ItemSpec(ExerciseCode.ZGIB), ItemSpec(ExerciseCode.SKLEK)),
                rest = RestSpec.Auto,
            )
        val r = noMinimalPullRest(pyr) as BlockSpec.PiramidaPuna
        assertEquals(RestSpec.Do(60), r.rest)
        assertEquals(JsonPrimitive("minimalna"), r.meta?.get("restFrom"))
        val push = pyr.copy(items = listOf(ItemSpec(ExerciseCode.SKLEK)))
        assertSame(push, noMinimalPullRest(push))
        val fixed = ravne(2, item(ExerciseCode.ZGIB), RestSpec.Fiksna(90))
        assertSame(fixed, noMinimalPullRest(fixed))
        val emom = BlockSpec.Emom(intervalSec = 60, rounds = 2, items = listOf(ItemSpec(ExerciseCode.ZGIB, pct = 0.2)))
        assertSame(emom, noMinimalPullRest(emom))
        // Blok bez zadate pauze (opcioni `rest`) ostaje isti.
        val circuit = BlockSpec.Kruzni(rounds = 3, items = listOf(ItemSpec(ExerciseCode.ZGIB, pct = 0.3)))
        assertSame(circuit, noMinimalPullRest(circuit))
        assertNotNull(
            noMinimalPullRest(
                BlockSpec.Kruzni(
                    rounds = 3,
                    items = listOf(ItemSpec(ExerciseCode.ZGIB, pct = 0.3)),
                    rest = RestSpec.Minimalna,
                ),
            ).meta,
        )
    }
}
