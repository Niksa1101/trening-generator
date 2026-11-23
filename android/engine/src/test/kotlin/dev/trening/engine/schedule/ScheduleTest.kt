package dev.trening.engine.schedule

import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DayRole
import dev.trening.engine.model.DraftItem
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FixedPeak
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.PartialModifiers
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.PctQuery
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleDay.CET
import dev.trening.engine.model.ScheduleDay.NED
import dev.trening.engine.model.ScheduleDay.PET
import dev.trening.engine.model.ScheduleDay.PON
import dev.trening.engine.model.ScheduleDay.SRE
import dev.trening.engine.model.ScheduleDay.SUB
import dev.trening.engine.model.ScheduleDay.UTO
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.SubstituteQuery
import dev.trening.engine.model.TalasRest
import dev.trening.engine.model.TemplateDay
import dev.trening.engine.model.TemplateWeek
import dev.trening.engine.model.TempoCode
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ToFailure
import dev.trening.engine.model.VolumeQuery
import dev.trening.engine.model.blockKind
import dev.trening.engine.testing.Fixtures
import dev.trening.engine.testing.Golden
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/**
 * Port `schedule.test.ts`. Sabloni (T012-T014) jos nisu portovani, pa se nedelje citaju iz `parity/templates (json)`;
 * `expandBlock` (T020) nije tu, pa se pravila ispituju nad specifikacijama blokova i hook-om `capPct`.
 */
@Golden
class ScheduleTest {
    private val slotUp = ScheduleSlot.UPPER
    private val slotLegs = ScheduleSlot.NOGE
    private val slotRest = ScheduleSlot.ODMOR

    private fun sched(vararg slots: ScheduleSlot): Schedule = ScheduleDay.entries.zip(slots.toList()).toMap()

    private val default = sched(slotUp, slotLegs, slotRest, slotUp, slotLegs, slotUp, slotRest)
    private val fourUpper = sched(slotUp, slotLegs, slotUp, slotRest, slotUp, slotLegs, slotUp)
    private val twoUpperOneLeg = sched(slotUp, slotRest, slotLegs, slotRest, slotUp, slotRest, slotRest)

    private fun weeksOf(
        template: String,
        key: String = "weeks",
    ): List<TemplateWeek> = decode(Fixtures.jsonObject("parity/templates/$template.json").getValue(key))

    private fun deloadOf(template: String): List<TemplateWeek> =
        decode(
            Fixtures
                .jsonObject(
                    "parity/templates/deload.json",
                ).getValue("byTemplate")
                .jsonObject
                .getValue(template)
                .jsonObject
                .getValue("weeks"),
        )

    private fun decode(e: JsonElement): List<TemplateWeek> =
        EngineJson.decodeFromJsonElement(ListSerializer(TemplateWeek.serializer()), e)

    private fun week(
        template: String,
        index: Int,
    ): TemplateWeek = weeksOf(template).first { it.index == index }

    private fun MappedWeek.day(weekday: ScheduleDay): MappedDay = days.first { it.weekday == weekday }

    private fun MappedDay.tday(): TemplateDay = checkNotNull(templateDay) { "$weekday je odmor" }

    private val MappedWeek.trainingDays: List<MappedDay> get() = days.filter { it.templateDay != null }

    private fun invalid(
        schedule: Schedule,
        elbowMode: Boolean = false,
    ): EngineException = assertThrows<EngineException> { validateSchedule(schedule, elbowMode) }

    // -------------------------------------------------------------------------------------------
    // validateSchedule
    // -------------------------------------------------------------------------------------------

    @Test
    fun `validateSchedule prihvata podrazumevani raspored i 4 upper`() {
        validateSchedule(default)
        validateSchedule(fourUpper)
        validateSchedule(default, elbowMode = true)
    }

    @Test
    fun `validateSchedule odbija pogresan broj upper i noge dana, sa istim kodom i porukom`() {
        val oneUpper = default + (CET to slotRest) + (SUB to slotRest)
        val fiveUpper = default + (SRE to slotUp) + (NED to slotUp)
        val zeroLegs = default + (UTO to slotRest) + (PET to slotRest)
        val threeLegs = default + (SRE to slotLegs)
        for (
        (schedule, message) in
        listOf(
            oneUpper to "Raspored mora imati 2–4 upper dana (ima 1)",
            fiveUpper to "Raspored mora imati 2–4 upper dana (ima 5)",
            zeroLegs to "Raspored mora imati 1–2 dana nogu (ima 0)",
            threeLegs to "Raspored mora imati 1–2 dana nogu (ima 3)",
        )
        ) {
            val e = invalid(schedule)
            assertEquals("invalid_schedule", e.code)
            assertEquals(message, e.message)
        }
    }

    @Test
    fun `validateSchedule odbija dan koji nedostaje`() {
        val e = invalid(default - NED)
        assertEquals("invalid_schedule", e.code)
        assertEquals("Raspored: nepoznata vrednost za ned", e.message)
    }

    @Test
    fun `lakat rezim, dva upper dana zaredom nisu dozvoljena (i ned - pon)`() {
        val e = invalid(fourUpper, elbowMode = true)
        assertTrue(e.message.orEmpty().contains("zaredom"))
        assertEquals("Lakat režim: dva upper dana zaredom (ned, pon)", e.message)
        validateSchedule(fourUpper)
        // pon-uto uzastopno, ne preko nedelje
        assertEquals(
            "Lakat režim: dva upper dana zaredom (pon, uto)",
            invalid(sched(slotUp, slotUp, slotLegs, slotLegs, slotUp, slotRest, slotRest), elbowMode = true).message,
        )
    }

    // -------------------------------------------------------------------------------------------
    // slotOrder
    // -------------------------------------------------------------------------------------------

    @Test
    fun `slot 1 je prvi upper posle odmora, subota je pred-teski slot`() {
        val o = slotOrder(default)
        assertEquals(PON, o.anchor)
        assertEquals(listOf(PON, CET, SUB), o.upper)
        assertEquals(listOf(UTO, PET), o.legs)
        assertEquals(SUB, o.preHeavy)
    }

    @Test
    fun `pocetak nedelje bira izmedju kandidata posle odmora`() {
        assertEquals(CET, slotOrder(default, SRE).anchor)
        assertEquals(listOf(CET, SUB, PON), slotOrder(default, SRE).upper)
    }

    @Test
    fun `bez pred-teskog slota kad je izmedju vise od jednog dana`() {
        val o = slotOrder(twoUpperOneLeg)
        assertEquals(PON, o.anchor)
        assertNull(o.preHeavy)
    }

    @Test
    fun `rezervna pravila slota 1 i izuzetak bez upper dana`() {
        val noRestBefore = sched(slotLegs, slotUp, slotUp, slotLegs, slotUp, slotRest, slotLegs)
        assertEquals(UTO, slotOrder(noRestBefore).anchor)
        assertNull(slotOrder(noRestBefore).preHeavy) // pet -> uto: 4 dana
        val allUpper = ScheduleDay.entries.associateWith { slotUp }
        assertEquals(SRE, slotOrder(allUpper, SRE).anchor)
        assertEquals(UTO, slotOrder(allUpper, SRE).preHeavy)
        val none = default + (PON to slotRest) + (CET to slotRest) + (SUB to slotRest)
        val e = assertThrows<EngineException> { slotOrder(none) }
        assertEquals("invalid_schedule", e.code)
    }

    // -------------------------------------------------------------------------------------------
    // mapWeek: Letnji 6 -> 5 dana (Sistem 13.7)
    // -------------------------------------------------------------------------------------------

    @Test
    fun `neparna nedelja ima D6 na slotu 3, D4 izostavljen, parna obrnuto`() {
        val w2 = week("letnji", 2)
        val odd = mapWeek(w2, default, 1)
        val even = mapWeek(w2, default, 2)
        assertEquals(1, odd.day(PON).tday().day)
        assertEquals(3, odd.day(CET).tday().day)
        assertEquals(6, odd.day(SUB).tday().day)
        assertEquals(4, even.day(SUB).tday().day)
        assertEquals(listOf(4), odd.omitted.map { it.templateDay })
        assertEquals(listOf(6), even.omitted.map { it.templateDay })
        val o = odd.omitted.single()
        assertEquals(3, o.slot)
        assertEquals(SUB, o.weekday)
        assertEquals("izostavljeno zbog rasporeda", o.reason)
        assertTrue(Regex("Izostavljeno zbog rasporeda: .*\\(dan 4\\)").containsMatchIn(odd.day(SUB).notes.orEmpty()))
    }

    @Test
    fun `noge idu redom, 5 dana treninga`() {
        val m = mapWeek(week("letnji", 2), default, 1)
        assertEquals(2, m.day(UTO).tday().day)
        assertEquals(5, m.day(PET).tday().day)
        assertEquals(5, m.trainingDays.size)
        assertEquals(RestReason.ODMOR, m.day(SRE).restReason)
        assertEquals(7, m.days.size)
        assertEquals(ScheduleDay.entries, m.days.map { it.weekday })
    }

    @Test
    fun `izostavljeni dan se ne pojavljuje nigde drugde te nedelje`() {
        for (tw in weeksOf("letnji")) {
            for (wi in 1..4) {
                val m = mapWeek(tw, default, wi)
                val used = m.trainingDays.map { it.tday().day }
                assertEquals(used.size, used.toSet().size)
                for (o in m.omitted) assertFalse(o.templateDay in used)
                assertEquals(tw.days.size, used.size + m.omitted.size)
            }
        }
    }

    @Test
    fun `4 upper slota nema izostavljenih`() {
        val m = mapWeek(week("letnji", 2), fourUpper, 1)
        assertTrue(m.omitted.isEmpty())
        assertEquals(6, m.trainingDays.size)
        assertEquals(listOf(1, 3, 6, 4), m.order.upper.map { m.day(it).tday().day })
    }

    @Test
    fun `2 upper i 1 noge, poslednji slot rotira preostale (round robin)`() {
        val picks =
            (1..4).map { wi ->
                val m = mapWeek(week("letnji", 2), twoUpperOneLeg, wi)
                m.day(PET).tday().day to m.day(SRE).tday().day
            }
        assertEquals(listOf(3 to 2, 6 to 5, 4 to 2, 3 to 5), picks)
    }

    @Test
    fun `nedelja manja od 1 se i dalje rotira (floorMod)`() {
        val w2 = week("letnji", 2)
        assertEquals(
            mapWeek(w2, twoUpperOneLeg, 3).day(PET).tday().day,
            mapWeek(w2, twoUpperOneLeg, 0).day(PET).tday().day,
        )
    }

    @Test
    fun `visak slotova je odmor`() {
        val m = mapWeek(week("beast", 2), fourUpper, 1)
        val slot4 = m.day(m.order.upper[3])
        assertNull(slot4.templateDay)
        assertEquals(RestReason.VISAK_SLOTOVA, slot4.restReason)
        assertEquals(4, slot4.slot)
        assertEquals(5, m.trainingDays.size)

        val deload = mapWeek(deloadOf("letnji").first(), default, 7)
        assertEquals(2, deload.day(UTO).tday().day)
        val spare = deload.day(PET)
        assertNull(spare.templateDay)
        assertEquals(RestReason.VISAK_SLOTOVA, spare.restReason)
        assertEquals(ScheduleSlot.NOGE, spare.scheduleSlot)
    }

    // -------------------------------------------------------------------------------------------
    // Najtezi hvat samo na slotu 1
    // -------------------------------------------------------------------------------------------

    private fun ravne(item: ItemSpec) = BlockSpec.Ravne(sets = 3, item = item, rest = RestSpec.Auto)

    @Test
    fun `Beast ned 2-3, AZ x MAX na slotu 3 postaje 2 x 70 posto, plafon vuce 75`() {
        for (idx in listOf(2, 3)) {
            val m = mapWeek(week("beast", idx), default, idx - 1)
            val sat = m.day(SUB)
            assertEquals(5, sat.tday().day)
            assertEquals(SlotCaps(heavyCap = true, preHeavy = true), sat.caps)
            assertFalse(sat.tday().blocks.any(::isNearFailureBlock))
            val az = sat.tday().blocks[0] as BlockSpec.Ravne
            assertEquals(2, az.sets)
            assertEquals("2 × 70% (umesto MAX)", az.label)
            assertEquals(ExerciseCode.APSOLUTNI_ZGIB, az.item.exercise)
            assertEquals(0.7, az.item.pct)
            assertNull(az.item.max)
            assertFalse(sat.tday().heavyGrip)
            assertTrue(
                m
                    .day(PON)
                    .tday()
                    .blocks
                    .any(::isNearFailureBlock),
            ) // slot 1 zadrzava lestvicu do otkaza
        }
    }

    @Test
    fun `Beast ned 4+, Dan 6 (AZ 40 posto) na slotu 3 ostaje submaksimalan, bez MAX`() {
        val m = mapWeek(week("beast", 4), default, 4)
        val sat = m.day(SUB)
        assertEquals(6, sat.tday().day)
        // `expandDay` (T020) nije tu: na nivou specifikacije AZ je prva stavka bloka sablona sa 40% (TS: pct i plannedPct 0.4).
        val first = sat.tday().blocks[0] as BlockSpec.Superset
        assertEquals(ExerciseCode.APSOLUTNI_ZGIB, first.items[0].exercise)
        assertEquals(0.4, first.items[0].pct)
        assertNull(first.items[0].max)
        assertFalse(sat.tday().blocks.any(::isNearFailureBlock))
    }

    @Test
    fun `Zimski dan 4 (myo) na slotu 2 postaje ravne 70-60-50 posto, nije pred-teski`() {
        val m = mapWeek(week("zimski", 4), default, 3)
        val thu = m.day(CET)
        assertEquals(4, thu.tday().day)
        assertEquals(SlotCaps(heavyCap = true, preHeavy = false), thu.caps)
        val first = thu.tday().blocks[0] as BlockSpec.TopBackoff
        assertEquals("Ravne serije 70/60/50% (umesto myo)", first.label)
        assertEquals(listOf(0.6, 0.5), first.backoff)
        assertEquals(0.7, first.top.pct)
        assertEquals("myo", (first.meta?.get("deHeavy") as JsonPrimitive).content)
    }

    @Test
    fun `Zimski dan 1 (top 90 posto Zs) ostaje na slotu 1 netaknut`() {
        val m = mapWeek(week("zimski", 6), default, 5)
        val mon = m.day(PON)
        assertEquals(1, mon.tday().day)
        assertEquals(SlotCaps(heavyCap = false, preHeavy = false), mon.caps)
        assertTrue(mon.tday().blocks.any(::isNearFailureBlock))
    }

    @Test
    fun `Zimski MAXXING, slot 2 je Dan 4 sa penalty serijama spustenim na ravne 70 posto Zs`() {
        for ((idx, wi, sat) in listOf(Triple(6, 5, 6), Triple(7, 6, 3))) {
            val m = mapWeek(week("zimski", idx), default, wi)
            val mon = m.day(PON)
            assertEquals(1, mon.tday().day)
            assertEquals(
                listOf("top_backoff", "emom", "th_bh", "emom", "th_bh", "emom"),
                mon.tday().blocks.map { it.blockKind.code },
            )
            val thu = m.day(CET)
            assertEquals(4, thu.tday().day)
            assertTrue(Regex("Najteži hvat spušten").containsMatchIn(thu.notes.orEmpty()))
            val pen = thu.tday().blocks[0] as BlockSpec.Ravne
            assertEquals(4, pen.sets)
            assertEquals("Ravne serije 70% (umesto penalty serija)", pen.label)
            assertEquals("penalty", (pen.meta?.get("deHeavy") as JsonPrimitive).content)
            assertEquals(0.7, pen.item.pct)
            assertEquals(ExerciseCode.ZGIB, pen.item.exercise)
            assertEquals(sat, m.day(SUB).tday().day)
            assertEquals(listOf(if (sat == 6) 3 else 6), m.omitted.map { it.templateDay })
        }
    }

    @Test
    fun `TH-BH nije najtezi hvat, penalty jeste`() {
        val d1 = week("zimski", 6).days.first { it.day == 1 }
        val d4 = week("zimski", 6).days.first { it.day == 4 }
        assertEquals(listOf(false, false), d1.blocks.filterIsInstance<BlockSpec.ThBh>().map(::isNearFailureBlock))
        assertTrue(isNearFailureBlock(d4.blocks[0]))
        val thBh = d1.blocks[2]
        assertSame(thBh, deHeavyBlock(thBh))
    }

    @Test
    fun `nijedan sablon nema najtezi hvat van slota 1 (svi sabloni, nedelje i rasporedi)`() {
        val all =
            listOf("letnji", "beast", "zimski").flatMap { weeksOf(it) } +
                listOf("letnji", "beast", "zimski").flatMap { deloadOf(it) }
        for (tw in all) {
            for (sch in listOf(default, fourUpper, twoUpperOneLeg)) {
                for (wi in 1..2) {
                    val m = mapWeek(tw, sch, wi)
                    for (d in m.trainingDays) {
                        if (d.role == DayRole.UPPER && d.slot != 1) {
                            assertFalse(d.tday().blocks.any(::isNearFailureBlock), "${tw.index} ${d.weekday}")
                            assertTrue(d.caps.heavyCap)
                        }
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------------------------
    // deHeavyBlock i plafoni
    // -------------------------------------------------------------------------------------------

    private val zgib = ItemSpec(exercise = ExerciseCode.ZGIB)
    private val az = ItemSpec(exercise = ExerciseCode.APSOLUTNI_ZGIB)

    @Test
    fun `lestvica do otkaza sa 2 vezbe postaje superset 2 x 70 posto`() {
        val spec = BlockSpec.Lestvica(target = ToFailure(true), items = listOf(az, zgib), rest = RestSpec.Do(150))
        assertTrue(isNearFailureBlock(spec))
        val out = deHeavyBlock(spec) as BlockSpec.Superset
        assertEquals(2, out.sets)
        assertEquals(listOf(0.7, 0.7), out.items.map { it.pct })
        assertEquals("do_otkaza", (out.meta?.get("deHeavy") as JsonPrimitive).content)
    }

    @Test
    fun `lestvica do otkaza sa 1 vezbom postaje ravne 2 x 70 posto`() {
        val out =
            deHeavyBlock(
                BlockSpec.Lestvica(target = ToFailure(true), items = listOf(az), rest = RestSpec.Do(150)),
            ) as BlockSpec.Ravne
        assertEquals(2, out.sets)
        assertEquals(0.7, out.item.pct)
        assertEquals("2 × 70% (umesto lestvice do otkaza)", out.label)
    }

    @Test
    fun `MAX u drugim blokovima postaje 70 posto, serije ostaju`() {
        val item = ItemSpec(exercise = ExerciseCode.ZGIB, max = true)
        val cases: List<BlockSpec> =
            listOf(
                BlockSpec.Tempo(tempo = TempoCode.entries.first(), sets = 3, item = item, rest = RestSpec.Auto),
                BlockSpec.TopBackoff(top = item, backoff = listOf(0.6), rest = RestSpec.Auto),
                BlockSpec.Superset(
                    sets = 4,
                    items = listOf(item, ItemSpec(exercise = ExerciseCode.SKLEK, pct = 0.4)),
                    rest = RestSpec.Auto,
                ),
                BlockSpec.Kompleks(sets = 2, items = listOf(item), rest = RestSpec.Auto),
                BlockSpec.Emom(intervalSec = 60, rounds = 3, items = listOf(item)),
                BlockSpec.Kruzni(rounds = 2, items = listOf(item)),
                BlockSpec.Talas(groups = listOf(2), pcts = listOf(0.5), items = listOf(item), rest = TalasRest(30)),
            )
        for (c in cases) {
            val out = deHeavyBlock(c)
            assertFalse(isNearFailureBlock(out), c.toString())
            assertEquals("max", (out.meta?.get("deHeavy") as JsonPrimitive).content)
        }
        val plain = ravne(ItemSpec(exercise = ExerciseCode.ZGIB, pct = 0.5))
        assertSame(plain, deHeavyBlock(plain))
        // Ravne zadrzava svoj natpis, serije se spustaju na 2.
        val labelled =
            deHeavyBlock(
                BlockSpec.Ravne(sets = 3, item = item, rest = RestSpec.Auto, label = "Moj natpis"),
            ) as BlockSpec.Ravne
        assertEquals("Moj natpis", labelled.label)
        assertEquals(2, labelled.sets)
    }

    @Test
    fun `myo bez baze ostaje na podrazumevanoj bazi`() {
        val out =
            deHeavyBlock(
                BlockSpec.Myo(pcts = listOf(0.8, 0.7), tail = listOf(3), item = zgib),
            ) as BlockSpec.TopBackoff
        assertEquals(0.7, out.top.pct)
        assertEquals(listOf(0.6, 0.5), out.backoff)
        assertNull(out.backoffBase)
        assertNull(out.top.base)
        assertEquals(RestSpec.Auto, out.rest)
    }

    @Test
    fun `myo sa bazom prenosi bazu i pauzu`() {
        val rest = RestSpec.Fiksna(120)
        val spec =
            BlockSpec.Myo(
                pcts = listOf(0.8),
                tail = listOf(3),
                item = ItemSpec(exercise = ExerciseCode.ZGIB, base = TestCode.Zs),
                rest = rest,
            )
        val out = deHeavyBlock(spec) as BlockSpec.TopBackoff
        assertEquals(TestCode.Zs, out.top.base)
        assertEquals(TestCode.Zs, out.backoffBase)
        assertEquals(rest, out.rest)
    }

    @Test
    fun `penalty broji serije iz raspona kad nema sets, a MAX stavka postaje 70 posto`() {
        val spec =
            BlockSpec.Penalty(
                from = 1.0,
                to = 0.8,
                item = ItemSpec(exercise = ExerciseCode.ZGIB, base = TestCode.Zs, max = true),
                penalty = ItemSpec(exercise = ExerciseCode.ZGIB, base = TestCode.Zs, pct = 0.5),
                rest = RestSpec.Fiksna(120),
            )
        val out = deHeavyBlock(spec) as BlockSpec.Ravne
        assertEquals(5, out.sets) // 1.0 -> 0.8 u koraku 0.05
        assertEquals(0.7, out.item.pct)
        assertNull(out.item.max)
    }

    @Test
    fun `najtezi hvat prepoznaje top 80 posto Ps i AZ preko 75 posto, back-off nasledjuje bazu`() {
        fun top(
            pct: Double,
            vararg backoff: Double,
            backoffBase: TestCode? = null,
        ) = BlockSpec.TopBackoff(
            top = ItemSpec(exercise = ExerciseCode.PROPADANJE, base = TestCode.Ps, pct = pct),
            backoff = backoff.toList(),
            backoffBase = backoffBase,
            rest = RestSpec.Auto,
        )
        assertTrue(isNearFailureBlock(top(0.9, 0.8)))
        assertFalse(isNearFailureBlock(top(0.7, 0.6)))
        // top je ispod praga, ali back-off od 0.85 na bazi Ps je preko praga
        assertTrue(isNearFailureBlock(top(0.7, 0.85)))
        // ista back-off serija na bazi Z (nije pauzirana) ne racuna se
        assertFalse(isNearFailureBlock(top(0.7, 0.85, backoffBase = TestCode.Z)))
        assertTrue(isNearFailureBlock(ravne(ItemSpec(exercise = ExerciseCode.APSOLUTNI_ZGIB, pct = 0.8))))
        assertFalse(isNearFailureBlock(ravne(ItemSpec(exercise = ExerciseCode.APSOLUTNI_ZGIB, pct = 0.7))))
        assertFalse(isNearFailureBlock(ravne(ItemSpec(exercise = ExerciseCode.ZGIB))))
        assertFalse(isNearFailureBlock(BlockSpec.Tekst(text = "x")))
    }

    private fun q(
        exercise: ExerciseCode = ExerciseCode.ZGIB,
        pattern: Pattern? = Pattern.VUCA,
        base: TestCode? = TestCode.Z,
        pct: Double = 0.9,
    ) = PctQuery(BlockKind.RAVNE, exercise, pattern, base, pct)

    @Test
    fun `slotModifiers daje plafone po slotu`() {
        assertSame(PartialModifiers.NONE, slotModifiers(SlotCaps(heavyCap = false, preHeavy = false)))
        val pre = checkNotNull(slotModifiers(SlotCaps(heavyCap = true, preHeavy = true)).capPct)
        val other = checkNotNull(slotModifiers(SlotCaps(heavyCap = true, preHeavy = false)).capPct)
        val onlyPre = checkNotNull(slotModifiers(SlotCaps(heavyCap = false, preHeavy = true)).capPct)
        assertEquals(0.75, pre(q()))
        assertEquals(0.9, other(q()))
        assertEquals(0.75, other(q(base = TestCode.Zs, pct = 0.85)))
        assertEquals(
            0.75,
            other(q(exercise = ExerciseCode.PROPADANJE, pattern = Pattern.POTISAK, base = TestCode.Ps, pct = 0.8)),
        )
        assertEquals(0.75, other(q(exercise = ExerciseCode.APSOLUTNI_ZGIB, base = TestCode.AZ)))
        assertEquals(0.9, pre(q(exercise = ExerciseCode.SKLEK, pattern = Pattern.POTISAK, base = TestCode.S)))
        assertEquals(0.5, other(q(base = TestCode.Zs, pct = 0.5))) // ispod 80%: plafon ne dira
        assertEquals(0.9, onlyPre(q(exercise = ExerciseCode.SKLEK, pattern = Pattern.POTISAK)))
        assertEquals(0.9, onlyPre(q(base = null, pattern = null, pct = 0.9, exercise = ExerciseCode.SKLEK)))
    }

    @Test
    fun `composeModifiers uzima manji plafon i ulancava hook-ove`() {
        val vq = VolumeQuery(BlockKind.RAVNE, emptyList(), emptyList())
        val sq = SubstituteQuery(BlockKind.RAVNE)
        val item = DraftItem(ExerciseCode.ZGIB, null, null, null, false, null, null, false, 1.0, null, null)
        val a =
            PartialModifiers(
                capPct = { 0.6 },
                sets = { n, _ -> n - 1 },
                peak = { n, _ -> n + 1 },
                restFactor = { 1.5 },
                substitute = { i, _ -> i.copy(note = "a") },
            )
        val b =
            PartialModifiers(
                capPct = { 0.7 },
                sets = { n, _ -> n * 2 },
                peak = { n, _ -> n * 2 },
                restFactor = { 2.0 },
                substitute = { i, _ -> i.copy(note = "${i.note}b") },
            )
        val c = composeModifiers(a, b)
        assertEquals(0.6, checkNotNull(c.capPct)(q(pct = 1.0)))
        assertEquals(8, checkNotNull(c.sets)(5, vq))
        assertEquals(12.0, checkNotNull(c.peak)(5.0, vq))
        assertEquals(3.0, checkNotNull(c.restFactor)(vq))
        assertEquals("ab", checkNotNull(c.substitute)(item, sq).note)
        // Jedna strana: koristi se ta koja postoji (b ima prednost kao `{...a, ...b}`).
        assertSame(b.capPct, composeModifiers(PartialModifiers.NONE, b).capPct)
        assertSame(a.capPct, composeModifiers(a, PartialModifiers.NONE).capPct)
        assertSame(a.sets, composeModifiers(a, PartialModifiers.NONE).sets)
        assertSame(b.peak, composeModifiers(PartialModifiers.NONE, b).peak)
        assertSame(a.restFactor, composeModifiers(a, PartialModifiers.NONE).restFactor)
        assertSame(b.substitute, composeModifiers(PartialModifiers.NONE, b).substitute)
        val none = composeModifiers(PartialModifiers.NONE, PartialModifiers.NONE)
        assertNull(none.capPct)
        assertNull(none.sets)
        assertNull(none.peak)
        assertNull(none.restFactor)
        assertNull(none.substitute)
    }

    // -------------------------------------------------------------------------------------------
    // Lakat: slot 3 samo EMOM >= 60s
    // -------------------------------------------------------------------------------------------

    private val elbow = MapWeekOptions(elbowSlot3EmomOnly = true)

    @Test
    fun `lakat, Letnji slot 3 je uvek EMOM dan D6, D4 izostavljen i u parnoj nedelji`() {
        val m = mapWeek(week("letnji", 3), default, 2, elbow)
        val sat = m.day(SUB)
        assertEquals(6, sat.tday().day)
        assertEquals(60, sat.minEmomIntervalSec)
        assertEquals(listOf(4), m.omitted.map { it.templateDay })
        assertTrue(
            sat.tday().blocks.all {
                it is BlockSpec.Emom || it is BlockSpec.Abs || it is BlockSpec.Hiit ||
                    it is BlockSpec.Tekst
            },
        )
    }

    @Test
    fun `lakat, Beast ned 2 bez EMOM-a, ravne i superset postaju EMOM 60s, ostalo otpada`() {
        val m = mapWeek(week("beast", 2), default, 1, elbow)
        val sat = m.day(SUB).tday()
        assertTrue(sat.blocks.all { it is BlockSpec.Emom })
        val first = sat.blocks[0] as BlockSpec.Emom
        assertEquals(60, first.intervalSec)
        assertEquals(2, first.rounds)
        assertEquals("ravne", (first.meta?.get("emomFrom") as JsonPrimitive).content)
        assertFalse(sat.heavyGrip)
    }

    @Test
    fun `lakat, slot 3 bez ijednog EMOM bloka postaje odmor (izostavljeno)`() {
        val piramida =
            BlockSpec.PiramidaPuna(
                peak = FixedPeak(5),
                items = listOf(ItemSpec(exercise = ExerciseCode.SKLEK)),
                rest = RestSpec.Minimalna,
            )

        fun d(
            role: DayRole,
            priority: Int,
            day: Int,
            title: String,
            blocks: List<BlockSpec> = emptyList(),
        ) = TemplateDay(role, priority, false, day, title, blocks)
        val tw =
            TemplateWeek(
                index = 9,
                phase = "test",
                days =
                    listOf(
                        d(DayRole.UPPER, 1, 1, "A"),
                        d(DayRole.UPPER, 2, 2, "B"),
                        d(DayRole.UPPER, 3, 3, "C", listOf(piramida)),
                        d(DayRole.NOGE, 1, 4, "N"),
                    ),
            )
        val m = mapWeek(tw, default, 1, elbow)
        val sat = m.day(SUB)
        assertNull(sat.templateDay)
        assertEquals(RestReason.LAKAT_SLOT3, sat.restReason)
        assertEquals(3, sat.slot)
        assertEquals(listOf(3), m.omitted.map { it.templateDay })
        assertEquals(listOf(3), sat.omitted.map { it.templateDay })
        assertTrue(Regex("Izostavljeno zbog rasporeda: C").containsMatchIn(sat.notes.orEmpty()))
        assertNull(sat.role)
    }

    @Test
    fun `lakat, bez opcije ili sa 2 upper slota nema efekta`() {
        val m = mapWeek(week("letnji", 3), twoUpperOneLeg, 1, elbow)
        assertTrue(m.days.all { it.minEmomIntervalSec == null })
        val plain = mapWeek(week("letnji", 3), default, 2)
        assertTrue(plain.days.all { it.minEmomIntervalSec == null })
    }

    @Test
    fun `lakat, slot 3 sa 4 upper slota ne bira EMOM dan, ali ga pretvara u EMOM`() {
        val m = mapWeek(week("letnji", 2), fourUpper, 1, elbow)
        val slot3 = m.day(m.order.upper[2])
        assertEquals(60, slot3.minEmomIntervalSec)
        assertEquals(6, slot3.tday().day)
    }

    @Test
    fun `emomOnlyDay cuva EMOM, ABS, HIIT i tekst, pretvara ravne, superset i kompleks`() {
        val item = ItemSpec(exercise = ExerciseCode.SKLEK, pct = 0.5)
        val tekst = BlockSpec.Tekst(text = "t")
        val day =
            TemplateDay(
                DayRole.UPPER,
                1,
                true,
                1,
                "D",
                listOf(
                    ravne(item).copy(meta = JsonObject(mapOf("x" to JsonPrimitive(1)))),
                    BlockSpec.Superset(sets = 4, items = listOf(item, item), rest = RestSpec.Auto),
                    BlockSpec.Kompleks(sets = 2, items = listOf(item), rest = RestSpec.Auto),
                    BlockSpec.Silazne(from = 0.6, to = 0.4, item = item, rest = RestSpec.Auto),
                    tekst,
                ),
            )
        val out = emomOnlyDay(day)
        assertFalse(out.heavyGrip)
        assertEquals(4, out.blocks.size)
        val kinds = out.blocks.take(3).map { (it as BlockSpec.Emom).meta?.get("emomFrom").toString() }
        assertEquals(listOf("\"ravne\"", "\"superset\"", "\"kompleks\""), kinds)
        assertEquals(listOf(3, 4, 2), out.blocks.take(3).map { (it as BlockSpec.Emom).rounds })
        assertEquals(1, ((out.blocks[0] as BlockSpec.Emom).meta?.get("x") as JsonPrimitive).content.toInt())
        assertSame(tekst, out.blocks[3])
    }

    private fun emomBlock(
        interval: Int?,
        label: String?,
        kind: BlockKind = BlockKind.EMOM,
    ) = GeneratedBlock(
        position = 0,
        kind = kind,
        label = label,
        sets = 12,
        restKind = RestKind.EMOM,
        emomIntervalSec = interval,
        items = emptyList(),
    )

    @Test
    fun `enforceMinEmom podize interval i uskladi natpis`() {
        val b = emomBlock(30, "EMOM 30s × 12")
        val raised = enforceMinEmom(b, 60)
        assertEquals(60, raised.emomIntervalSec)
        assertEquals("EMOM 60s × 12", raised.label)
        assertEquals(JsonPrimitive(30), raised.meta["emomIntervalRaisedFrom"])
        assertSame(raised, enforceMinEmom(raised, 60))
    }

    @Test
    fun `enforceMinEmom ne dira rucni natpis, ne-EMOM blok ni blok bez intervala`() {
        val custom = enforceMinEmom(emomBlock(30, "Moj EMOM"), 60)
        assertEquals("Moj EMOM", custom.label)
        assertEquals(60, custom.emomIntervalSec)
        val noLabel = enforceMinEmom(emomBlock(30, null), 60)
        assertNull(noLabel.label)
        val notEmom = emomBlock(null, null, BlockKind.RAVNE)
        assertSame(notEmom, enforceMinEmom(notEmom, 60))
        val noInterval = emomBlock(null, "EMOM 30s × 12")
        assertSame(noInterval, enforceMinEmom(noInterval, 60))
        val atMin = emomBlock(60, "EMOM 60s × 12")
        assertSame(atMin, enforceMinEmom(atMin, 60))
        // sets == null u natpisu postaje 0
        val zero = enforceMinEmom(emomBlock(30, "EMOM 30s × 12").copy(sets = null), 45)
        assertEquals("EMOM 45s × 0", zero.label)
    }

    @Test
    fun `mapWeek odbija neispravan raspored`() {
        val e = assertThrows<EngineException> { mapWeek(week("letnji", 2), default - SRE, 1) }
        assertEquals("invalid_schedule", e.code)
        assertNotNull(e.message)
    }
}
